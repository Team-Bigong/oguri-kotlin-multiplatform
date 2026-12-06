package com.bigong.oguri.data.repository

import com.bigong.oguri.data.remote.AuthSessionChangedException
import com.bigong.oguri.data.remote.MyPageRemoteDataSource
import com.bigong.oguri.data.remote.model.request.DeleteMyPageSavedPlaceRequest
import com.bigong.oguri.data.remote.model.request.DeleteMyPageSelectedPeriodRequest
import com.bigong.oguri.data.remote.model.request.UpdateMemberDayOffRequest
import com.bigong.oguri.data.remote.model.request.UpdateMyPageProfileRequest
import com.bigong.oguri.data.remote.model.response.MyPageResponse
import com.bigong.oguri.data.remote.model.response.MyPageSelectedPeriodResponse
import com.bigong.oguri.data.remote.model.response.PlaceResponse
import com.bigong.oguri.domain.model.MyPageInfo
import com.bigong.oguri.domain.model.MyPageLeaveDays
import com.bigong.oguri.domain.model.MyPageProfile
import com.bigong.oguri.domain.model.MyPageProfileUpdate
import com.bigong.oguri.domain.model.MyPageProfileUpdateResult
import com.bigong.oguri.domain.model.MyPageSelectedPeriod
import com.bigong.oguri.domain.model.Place
import com.bigong.oguri.domain.model.PreferredLeaveDaysChange
import com.bigong.oguri.domain.repository.MyPageRepository
import dev.zacsweers.metro.Inject
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.datetime.LocalDate

@Inject
class DefaultMyPageRepository(
    private val myPageRemoteDataSource: MyPageRemoteDataSource,
) : MyPageRepository {
    private val preferredLeaveDaysChangeFlow =
        MutableSharedFlow<PreferredLeaveDaysChange>(
            replay = 1,
            extraBufferCapacity = 8,
        )

    override suspend fun getMyPageInfo(): MyPageInfo = myPageRemoteDataSource.getMyPageResponse().toDomain()

    override fun observePreferredLeaveDaysChanges(): Flow<PreferredLeaveDaysChange> = preferredLeaveDaysChangeFlow.asSharedFlow()

    override suspend fun updateProfile(update: MyPageProfileUpdate): MyPageProfileUpdateResult {
        val request =
            UpdateMyPageProfileRequest(
                nickname = update.nickname,
                dayOff =
                    update.leaveDays?.let { leaveDays ->
                        UpdateMemberDayOffRequest(
                            preferredDayOff = leaveDays.preferred,
                            remainingDayOff = leaveDays.remaining,
                        )
                    },
            )
        val response =
            try {
                myPageRemoteDataSource.updateProfile(request)
            } catch (_: AuthSessionChangedException) {
                return MyPageProfileUpdateResult.LoginRequired
            } catch (exception: ClientRequestException) {
                return when (exception.response.status) {
                    HttpStatusCode.Conflict -> MyPageProfileUpdateResult.NicknameInUse
                    HttpStatusCode.BadRequest -> MyPageProfileUpdateResult.InvalidInput
                    HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden -> MyPageProfileUpdateResult.LoginRequired
                    else -> throw exception
                }
            }

        if (update.leaveDays != null) {
            preferredLeaveDaysChangeFlow.tryEmit(PreferredLeaveDaysChange(preferredLeaveDays = response.preferredDayOff))
        }
        return MyPageProfileUpdateResult.Saved(
            MyPageProfile(
                nickname = response.nickname,
                leaveDays = MyPageLeaveDays(remaining = response.remainingDayOff, preferred = response.preferredDayOff),
            ),
        )
    }

    override suspend fun deleteSelectedPeriod(periodId: Long): MyPageInfo =
        myPageRemoteDataSource
            .deleteSelectedPeriod(
                request = DeleteMyPageSelectedPeriodRequest(periodId = periodId),
            ).toDomain()

    override suspend fun deleteSavedPlace(placeId: Long): MyPageInfo =
        myPageRemoteDataSource
            .deleteSavedPlace(
                request = DeleteMyPageSavedPlaceRequest(placeId = placeId),
            ).toDomain()

    override suspend fun withdraw() {
        myPageRemoteDataSource.withdraw()
    }
}

private fun MyPageResponse.toDomain(): MyPageInfo =
    MyPageInfo(
        nickname = nickname,
        remainingLeaveDays = remainingLeaveDays,
        preferredLeaveDays = preferredLeaveDays,
        selectedPeriods = selectedPeriods.map { selectedPeriodResponse -> selectedPeriodResponse.toDomain() },
        savedPlaces = savedPlaces.map { placeResponse -> placeResponse.toDomain() },
    )

private fun MyPageSelectedPeriodResponse.toDomain(): MyPageSelectedPeriod =
    MyPageSelectedPeriod(
        id = id,
        startDate = LocalDate.parse(startDate),
        endDate = LocalDate.parse(endDate),
        totalTripCount = totalTripCount,
        dayOffCount = dayOffCount,
    )

private fun PlaceResponse.toDomain(): Place =
    Place(
        id = id,
        country = country,
        city = city,
        summary = summary,
        thumbnailUrl = thumbnailUrl,
        isSaved = saved,
    )
