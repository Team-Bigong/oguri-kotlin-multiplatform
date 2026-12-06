package com.bigong.oguri.service

import com.bigong.oguri.analytics.AnalyticsCollector
import com.bigong.oguri.config.AnalyticsActionContext
import com.bigong.oguri.config.AuthContext
import com.bigong.oguri.domain.Member
import com.bigong.oguri.dto.request.ProfileDayOffUpdate
import com.bigong.oguri.dto.response.KakaoUserInfoResponse
import com.bigong.oguri.dto.response.LoginResponse
import com.bigong.oguri.dto.response.MemberDayOffResponse
import com.bigong.oguri.dto.response.MemberMeResponse
import com.bigong.oguri.dto.response.MemberProfileResponse
import com.bigong.oguri.dto.response.SavedPeriodDto
import com.bigong.oguri.dto.response.SavedPlaceDto
import com.bigong.oguri.dto.response.TokenRefreshResponse
import com.bigong.oguri.profile.NicknamePolicy
import com.bigong.oguri.repository.AdjectiveRepository
import com.bigong.oguri.repository.DestinationRepository
import com.bigong.oguri.repository.MemberRepository
import com.bigong.oguri.repository.NounRepository
import com.bigong.oguri.repository.SavedDestinationRepository
import com.bigong.oguri.repository.SavedRecommendationRepository
import com.bigong.oguri.util.AppleIdentityTokenVerifier
import com.bigong.oguri.util.GoogleIdentityTokenVerifier
import com.bigong.oguri.util.JwtTokenProvider
import org.hibernate.exception.ConstraintViolationException
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.client.RestTemplate
import org.springframework.web.server.ResponseStatusException
import java.util.Locale
import kotlin.random.Random

/**
 * 멤버 정보 및 인증, 마이페이지 데이터를 담당하는 서비스
 */
@Service
class MemberService(
    private val memberRepository: MemberRepository,
    private val travelCollaborationService: TravelCollaborationService,
    private val adjectiveRepository: AdjectiveRepository,
    private val nounRepository: NounRepository,
    private val jwtTokenProvider: JwtTokenProvider,
    private val appleIdentityTokenVerifier: AppleIdentityTokenVerifier,
    private val googleIdentityTokenVerifier: GoogleIdentityTokenVerifier,
    private val authRestTemplate: RestTemplate,
    private val savedRecommendationRepository: SavedRecommendationRepository,
    private val savedDestinationRepository: SavedDestinationRepository,
    private val destinationRepository: DestinationRepository,
    private val transactionTemplate: TransactionTemplate,
    private val analytics: AnalyticsCollector,
) {
    /**
     * 카카오 로그인 및 가입
     */
    fun loginWithKakao(accessToken: String, context: AnalyticsActionContext = AnalyticsActionContext()): LoginResponse {
        val startedAt = System.currentTimeMillis()
        val kakaoUserInfo = getKakaoUserInfo(accessToken)
        val kakaoId = "KAKAO_${kakaoUserInfo.id}"
        val response = createLoginResponse(kakaoId, context)
        logger.info("Kakao login completed. memberId={}, elapsedMs={}", kakaoId, System.currentTimeMillis() - startedAt)
        return response
    }

    /**
     * Apple 로그인 및 가입
     */
    fun loginWithApple(identityToken: String, context: AnalyticsActionContext = AnalyticsActionContext()): LoginResponse {
        val startedAt = System.currentTimeMillis()
        val appleSubject = appleIdentityTokenVerifier.extractAppleSubject(identityToken)
        val appleMemberId = "APPLE_$appleSubject"
        val response = createLoginResponse(appleMemberId, context)
        logger.info("Apple login completed. memberId={}, elapsedMs={}", appleMemberId, System.currentTimeMillis() - startedAt)
        return response
    }

    /**
     * Google 로그인 및 가입
     */
    fun loginWithGoogle(identityToken: String, context: AnalyticsActionContext = AnalyticsActionContext()): LoginResponse {
        val startedAt = System.currentTimeMillis()
        val googleSubject = googleIdentityTokenVerifier.extractGoogleSubject(identityToken)
        val googleMemberId = "GOOGLE_$googleSubject"
        val response = createLoginResponse(googleMemberId, context)
        logger.info("Google login completed. memberId={}, elapsedMs={}", googleMemberId, System.currentTimeMillis() - startedAt)
        return response
    }

    /**
     * 로컬 테스트용 가짜 로그인
     */
    fun loginWithMock(mockId: String): LoginResponse {
        val memberId = "MOCK_$mockId"
        return createLoginResponse(memberId)
    }

    /**
     * 내 정보 및 저장된 데이터 전체 조회
     */
    @Transactional
    fun getMyInfo(memberId: String): MemberMeResponse {
        val member =
            memberRepository.findById(memberId).orElseGet {
                memberRepository.save(Member(id = memberId).apply { setNicknameOnce(generateUniqueNickname()) })
            }

        val savedPeriods =
            savedRecommendationRepository.findAllByMemberId(memberId).map {
                SavedPeriodDto(
                    startDate = it.startDate,
                    endDate = it.endDate,
                    dayOffCount = it.dayOffCount,
                    totalTripCount = it.totalTripCount,
                )
            }

        val savedDestIds = savedDestinationRepository.findAllByMemberId(memberId).map { it.destinationId }
        val savedPlaces =
            if (savedDestIds.isNotEmpty()) {
                destinationRepository
                    .findAllWithCountryAndImages()
                    .filter { savedDestIds.contains(it.id) }
                    .map { dest ->
                        SavedPlaceDto(
                            id = dest.id.toLong(),
                            country = dest.country?.name ?: "Unknown",
                            city = dest.name,
                            thumbnailUrl = dest.images.find { it.isThumbnail }?.displayUrl() ?: "",
                        )
                    }
            } else {
                emptyList()
            }

        return MemberMeResponse(
            id = member.id,
            nickname = member.nickname ?: "",
            onboardingCompleted = member.onboardingCompleted,
            preferredDayOff = member.preferredDayOff,
            remainingDayOff = member.remainingDayOff,
            savedPeriods = savedPeriods,
            savedPlaces = savedPlaces,
        )
    }

    /**
     * 토큰 재발급
     */
    @Transactional
    fun refreshAccessToken(refreshToken: String): TokenRefreshResponse {
        if (refreshToken.isBlank()) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "리프레시 토큰이 비어 있습니다.")
        }
        if (!jwtTokenProvider.validateToken(refreshToken)) {
            throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "유효하지 않거나 만료된 리프레시 토큰입니다.")
        }

        val memberId =
            runCatching {
                jwtTokenProvider.getMemberId(refreshToken)
            }.getOrElse {
                throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "유효하지 않은 리프레시 토큰입니다.")
            }

        val member =
            memberRepository.findById(memberId).orElseThrow {
                ResponseStatusException(HttpStatus.UNAUTHORIZED, "유효하지 않은 리프레시 토큰입니다.")
            }
        if (member.refreshToken != refreshToken) {
            throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "리프레시 토큰이 일치하지 않습니다.")
        }

        val newAccess = jwtTokenProvider.createAccessToken(member.id)
        val newRefresh = jwtTokenProvider.createRefreshToken(member.id)
        member.updateRefreshToken(newRefresh)
        memberRepository.save(member)

        return TokenRefreshResponse(accessToken = newAccess, refreshToken = newRefresh)
    }

    private fun getKakaoUserInfo(accessToken: String): KakaoUserInfoResponse {
        val url = "https://kapi.kakao.com/v2/user/me"
        val headers =
            HttpHeaders().apply {
                set("Authorization", "Bearer $accessToken")
                set("Content-type", "application/x-www-form-urlencoded;charset=utf-8")
            }
        val startedAt = System.currentTimeMillis()
        val kakaoResponse =
            authRestTemplate.exchange(url, HttpMethod.GET, HttpEntity<Any>(headers), KakaoUserInfoResponse::class.java).body
                ?: throw RuntimeException("카카오 통신 실패")
        logger.info("Kakao user info fetched. elapsedMs={}", System.currentTimeMillis() - startedAt)
        return kakaoResponse
    }

    private fun createLoginResponse(memberId: String, context: AnalyticsActionContext = AnalyticsActionContext()): LoginResponse =
        transactionTemplate.execute {
            val member = findOrCreateMember(memberId, context)
            issueLoginTokens(member)
        } ?: throw IllegalStateException("로그인 트랜잭션 처리에 실패했습니다.")

    private fun findOrCreateMember(memberId: String, context: AnalyticsActionContext): Member =
        memberRepository.findById(memberId).orElseGet {
            val newMember = Member(id = memberId)
            newMember.setNicknameOnce(generateUniqueNickname())
            memberRepository.save(newMember).also {
                analytics.confirm("member_registered", memberId, context.sessionId, context.platform)
            }
        }

    private fun issueLoginTokens(member: Member): LoginResponse {
        val serviceAccessToken = jwtTokenProvider.createAccessToken(member.id)
        val serviceRefreshToken = jwtTokenProvider.createRefreshToken(member.id)
        member.updateRefreshToken(serviceRefreshToken)
        memberRepository.save(member)
        return LoginResponse(
            accessToken = serviceAccessToken,
            refreshToken = serviceRefreshToken,
            nickname = member.nickname ?: "",
            onboardingCompleted = member.onboardingCompleted,
        )
    }

    @Transactional
    fun updateMyProfile(
        memberId: String,
        nickname: String?,
        dayOff: ProfileDayOffUpdate?,
    ): MemberProfileResponse {
        if (memberId == AuthContext.GUEST_MEMBER_ID) {
            throw ResponseStatusException(HttpStatus.UNAUTHORIZED)
        }
        if (nickname == null && dayOff == null) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "수정할 프로필 항목이 필요합니다.")
        }

        val normalizedNickname = nickname?.let(NicknamePolicy::normalize)
        if (normalizedNickname != null && NicknamePolicy.validate(normalizedNickname) != null) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "닉네임 입력 조건을 확인해 주세요.")
        }
        val remaining = dayOff?.remainingDayOff
        val preferred = dayOff?.preferredDayOff
        if (dayOff != null) {
            if (preferred == null || remaining == null) {
                throw ResponseStatusException(HttpStatus.BAD_REQUEST, "남은 연차와 선호 연차를 함께 입력해 주세요.")
            }
            validateDayOffRules(preferred, remaining)
        }

        val member =
            memberRepository.findForUpdate(memberId)
                ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED)
        normalizedNickname?.let(member::updateNickname)
        if (preferred != null && remaining != null && (preferred != member.preferredDayOff || remaining != member.remainingDayOff)) {
            member.updateDayOffInfo(preferred, remaining)
        }

        try {
            memberRepository.flush()
        } catch (exception: DataIntegrityViolationException) {
            val violation = exception.cause as? ConstraintViolationException
            if (violation?.constraintName in NICKNAME_UNIQUE_CONSTRAINTS) {
                throw ResponseStatusException(HttpStatus.CONFLICT, "이미 사용 중인 닉네임입니다.", exception)
            }
            throw exception
        }

        return MemberProfileResponse(
            nickname = member.nickname.orEmpty(),
            preferredDayOff = member.preferredDayOff,
            remainingDayOff = member.remainingDayOff,
        )
    }

    @Transactional
    fun updateDayOffInfo(
        memberId: String,
        preferred: Int,
        remaining: Int,
    ) {
        validateDayOffRules(preferred, remaining)
        val member =
            memberRepository.findForUpdate(memberId)
                ?: memberRepository.save(Member(id = memberId).apply { setNicknameOnce(generateUniqueNickname()) })
        member.updateDayOffInfo(preferred, remaining)
        memberRepository.save(member)
    }

    @Transactional
    fun completeOnboarding(
        memberId: String,
        preferred: Int,
        remaining: Int,
        context: AnalyticsActionContext = AnalyticsActionContext(),
    ) {
        validateDayOffRules(preferred, remaining)
        val member =
            memberRepository.findForUpdate(memberId)
                ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다.")
        val firstCompletion = !member.onboardingCompleted
        member.completeOnboarding(preferred, remaining)
        memberRepository.save(member)
        if (firstCompletion) analytics.confirm("onboarding_completed", memberId, context.sessionId, context.platform)
    }

    @Transactional
    fun withdraw(memberId: String) {
        travelCollaborationService.prepareAccountRemoval(memberId, administrative = false)
        if (!memberRepository.existsById(memberId)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다.")
        }
        savedRecommendationRepository.deleteAllByMemberId(memberId)
        savedDestinationRepository.deleteAllByMemberId(memberId)
        memberRepository.deleteById(memberId)
    }

    @Transactional(readOnly = true)
    fun getDayOffInfo(memberId: String): MemberDayOffResponse {
        val member = memberRepository.findById(memberId).orElseGet { Member(id = memberId) }
        return MemberDayOffResponse(member.preferredDayOff, member.remainingDayOff)
    }

    @Transactional(readOnly = true)
    fun getPreferredDayOff(memberId: String): Int = memberRepository.findById(memberId).map { it.preferredDayOff }.orElse(3)

    @Transactional(readOnly = true)
    fun getRemainingDayOff(memberId: String): Int = memberRepository.findById(memberId).map { it.remainingDayOff }.orElse(3)

    private fun validateDayOffRules(
        preferredDayOff: Int,
        remainingDayOff: Int,
    ) {
        if (remainingDayOff < MINIMUM_DAY_OFF) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "남은 연차는 0일 이상이어야 합니다.")
        }
        if (remainingDayOff > MAXIMUM_REMAINING_DAY_OFF) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "남은 연차는 최대 40일까지 입력할 수 있습니다.")
        }
        if (preferredDayOff < MINIMUM_DAY_OFF) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "선호 연차는 0일 이상이어야 합니다.")
        }
        if (preferredDayOff > remainingDayOff) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "선호 연차는 남은 연차를 초과할 수 없습니다.")
        }
    }

    /**
     * 유니크한 랜덤 닉네임 생성 로직 (형식: 형용사 명사_숫자5자리)
     */
    private fun generateUniqueNickname(): String {
        val adjectives = adjectiveRepository.findAll()
        val nouns = nounRepository.findAll()

        var nickname: String
        do {
            val prefix = if (adjectives.isEmpty() || nouns.isEmpty()) {
                "여행자"
            } else {
                "${adjectives.random().word} ${nouns.random().word}"
            }
            val number = String.format(Locale.ROOT, "%05d", Random.nextInt(100000))
            nickname = NicknamePolicy.normalize("${prefix}_$number")
        } while (memberRepository.existsByNormalizedNickname(nickname))

        return nickname
    }

    private companion object {
        private val NICKNAME_UNIQUE_CONSTRAINTS: Set<String> =
            setOf("members_normalized_nickname", "members_nickname_key")
        private const val MINIMUM_DAY_OFF: Int = 0
        private const val MAXIMUM_REMAINING_DAY_OFF: Int = 40
        private val logger = LoggerFactory.getLogger(MemberService::class.java)
    }
}
