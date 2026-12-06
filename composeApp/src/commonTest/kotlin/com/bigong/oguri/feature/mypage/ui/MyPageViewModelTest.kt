package com.bigong.oguri.feature.mypage.ui

import com.bigong.oguri.domain.model.AutoLoginState
import com.bigong.oguri.domain.model.MyPageInfo
import com.bigong.oguri.domain.model.MyPageLeaveDays
import com.bigong.oguri.domain.model.MyPageProfile
import com.bigong.oguri.domain.model.MyPageProfileUpdate
import com.bigong.oguri.domain.model.MyPageProfileUpdateResult
import com.bigong.oguri.domain.model.PreferredLeaveDaysChange
import com.bigong.oguri.domain.repository.AuthRepository
import com.bigong.oguri.domain.repository.MyPageRepository
import com.bigong.oguri.domain.usecase.DeleteMyPageSavedPlaceUseCase
import com.bigong.oguri.domain.usecase.DeleteMyPageSelectedPeriodUseCase
import com.bigong.oguri.domain.usecase.GetMyPageInfoUseCase
import com.bigong.oguri.domain.usecase.LogoutUseCase
import com.bigong.oguri.domain.usecase.UpdateMyPageProfileUseCase
import com.bigong.oguri.domain.usecase.WithdrawUseCase
import com.bigong.oguri.feature.mypage.ui.model.MyPageProfileEditorState
import com.bigong.oguri.profile.NicknamePolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MyPageViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun savesOnlyOnceAndKeepsTheCommittedProfileWhenAnOlderLoadReturns() =
        runTest {
            val repository = ProfileRepository()
            val viewModel = viewModel(repository)
            runCurrent()

            val staleLoad = CompletableDeferred<MyPageInfo>()
            repository.load = { staleLoad.await() }
            viewModel.refreshMyPageInfo()
            runCurrent()

            val save = CompletableDeferred<MyPageProfileUpdateResult>()
            repository.save = { save.await() }
            viewModel.openProfileEditor()
            viewModel.editNickname("  새_닉네임  ")
            viewModel.editRemainingLeaveDays("20")
            viewModel.saveProfile()
            viewModel.saveProfile()
            viewModel.closeProfileEditor()
            runCurrent()

            assertTrue(assertNotNull(viewModel.uiState.value.profileEditor).isSubmitting)
            assertEquals(listOf(MyPageProfileUpdate("새_닉네임", MyPageLeaveDays(20, 3))), repository.updates)
            save.complete(MyPageProfileUpdateResult.Saved(MyPageProfile("새_닉네임", MyPageLeaveDays(20, 3))))
            staleLoad.complete(repository.original)
            runCurrent()

            val state = viewModel.uiState.value
            assertNull(state.profileEditor)
            assertEquals("새_닉네임", state.myPageInfo?.nickname)
            assertEquals(20, state.myPageInfo?.remainingLeaveDays)
        }

    @Test
    fun keepsDraftAfterDuplicateAndClearsTheWarningWhenNicknameChanges() =
        runTest {
            val repository = ProfileRepository()
            val viewModel = viewModel(repository)
            runCurrent()
            repository.save = { MyPageProfileUpdateResult.NicknameInUse }

            viewModel.openProfileEditor()
            viewModel.editNickname("중복_닉네임")
            viewModel.saveProfile()
            runCurrent()

            val editor = assertNotNull(viewModel.uiState.value.profileEditor)
            assertEquals("중복_닉네임", editor.nickname)
            assertEquals(MyPageProfileEditorState.SaveError.NICKNAME_IN_USE, editor.saveError)
            assertFalse(editor.isSubmitting)
            assertEquals(repository.original, viewModel.uiState.value.myPageInfo)

            viewModel.editRemainingLeaveDays("17")
            assertNull(
                viewModel.uiState.value.profileEditor
                    ?.updateToSave(),
            )
            viewModel.editNickname("한")
            assertEquals(
                NicknamePolicy.Violation.LENGTH,
                viewModel.uiState.value.profileEditor
                    ?.nicknameViolation,
            )
            viewModel.editNickname("다른_닉네임")
            assertEquals(
                MyPageProfileUpdate("다른_닉네임", MyPageLeaveDays(17, 3)),
                viewModel.uiState.value.profileEditor
                    ?.updateToSave(),
            )
        }

    @Test
    fun permitsNicknameOnlyForAnAccountWithLegacyLeaveDays() {
        val editor =
            MyPageProfileEditorState(
                original = MyPageProfile(nickname = "기존_사용자", leaveDays = MyPageLeaveDays(0, 0)),
                nickname = "새_사용자",
            )

        assertEquals(MyPageProfileUpdate(nickname = "새_사용자", leaveDays = null), editor.updateToSave())
    }

    private fun viewModel(repository: MyPageRepository): MyPageViewModel =
        MyPageViewModel(
            getMyPageInfoUseCase = GetMyPageInfoUseCase(repository),
            updateMyPageProfileUseCase = UpdateMyPageProfileUseCase(repository),
            deleteMyPageSelectedPeriodUseCase = DeleteMyPageSelectedPeriodUseCase(repository),
            deleteMyPageSavedPlaceUseCase = DeleteMyPageSavedPlaceUseCase(repository),
            logoutUseCase = LogoutUseCase(UnusedAuthRepository),
            withdrawUseCase = WithdrawUseCase(repository),
        )

    private object UnusedAuthRepository : AuthRepository {
        override suspend fun loginWithKakaoAccessToken(kakaoAccessToken: String): Boolean = error("Unexpected login")

        override suspend fun loginWithGoogleIdentityToken(identityToken: String): Boolean = error("Unexpected login")

        override suspend fun loginWithAppleIdentityToken(identityToken: String): Boolean = error("Unexpected login")

        override suspend fun getAutoLoginState(): AutoLoginState = error("Unexpected login check")

        override suspend fun completeOnboarding(
            preferredDayOff: Int,
            remainingDayOff: Int,
        ): Unit = error("Unexpected onboarding")

        override fun clearTokens(): Unit = error("Unexpected logout")
    }

    private class ProfileRepository : MyPageRepository {
        val original = MyPageInfo("기존_사용자", 15, 3, emptyList(), emptyList())
        val updates = mutableListOf<MyPageProfileUpdate>()
        var load: suspend () -> MyPageInfo = { original }
        var save: suspend () -> MyPageProfileUpdateResult = { error("Configure the save result for this test") }

        override suspend fun getMyPageInfo(): MyPageInfo = load()

        override fun observePreferredLeaveDaysChanges(): Flow<PreferredLeaveDaysChange> = emptyFlow()

        override suspend fun updateProfile(update: MyPageProfileUpdate): MyPageProfileUpdateResult {
            updates += update
            return save()
        }

        override suspend fun deleteSelectedPeriod(periodId: Long): MyPageInfo = error("Unexpected deletion")

        override suspend fun deleteSavedPlace(placeId: Long): MyPageInfo = error("Unexpected deletion")

        override suspend fun withdraw(): Unit = error("Unexpected withdrawal")
    }
}
