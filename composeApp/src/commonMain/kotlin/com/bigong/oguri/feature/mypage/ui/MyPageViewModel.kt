package com.bigong.oguri.feature.mypage.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bigong.oguri.core.util.extension.isUnauthorized
import com.bigong.oguri.domain.model.MyPageLeaveDays
import com.bigong.oguri.domain.model.MyPageProfile
import com.bigong.oguri.domain.model.MyPageProfileUpdateResult
import com.bigong.oguri.domain.usecase.DeleteMyPageSavedPlaceUseCase
import com.bigong.oguri.domain.usecase.DeleteMyPageSelectedPeriodUseCase
import com.bigong.oguri.domain.usecase.GetMyPageInfoUseCase
import com.bigong.oguri.domain.usecase.LogoutUseCase
import com.bigong.oguri.domain.usecase.UpdateMyPageProfileUseCase
import com.bigong.oguri.domain.usecase.WithdrawUseCase
import com.bigong.oguri.feature.mypage.ui.model.MyPageProfileEditorState
import com.bigong.oguri.feature.mypage.ui.model.MyPageSideEffect
import com.bigong.oguri.feature.mypage.ui.model.MyPageUiState
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Inject
class MyPageViewModel(
    private val getMyPageInfoUseCase: GetMyPageInfoUseCase,
    private val updateMyPageProfileUseCase: UpdateMyPageProfileUseCase,
    private val deleteMyPageSelectedPeriodUseCase: DeleteMyPageSelectedPeriodUseCase,
    private val deleteMyPageSavedPlaceUseCase: DeleteMyPageSavedPlaceUseCase,
    private val logoutUseCase: LogoutUseCase,
    private val withdrawUseCase: WithdrawUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(MyPageUiState())
    val uiState = _uiState.asStateFlow()
    private val _sideEffect = MutableSharedFlow<MyPageSideEffect>(extraBufferCapacity = 1)
    val sideEffect = _sideEffect.asSharedFlow()

    private var profileLoadJob: Job? = null

    init {
        loadMyPageInfo()
    }

    fun loadMyPageInfo() {
        fetchMyPageInfo(showLoading = uiState.value.myPageInfo == null)
    }

    fun refreshMyPageInfo() {
        fetchMyPageInfo(showLoading = false)
    }

    private fun fetchMyPageInfo(showLoading: Boolean) {
        if (uiState.value.profileEditor?.isSubmitting == true) return
        profileLoadJob?.cancel()
        profileLoadJob =
            viewModelScope.launch {
                if (showLoading) {
                    _uiState.update { currentUiState ->
                        currentUiState.copy(isLoading = true, isError = false)
                    }
                } else {
                    _uiState.update { currentUiState ->
                        currentUiState.copy(isError = false)
                    }
                }

                runCatching {
                    getMyPageInfoUseCase()
                }.onSuccess { myPageInfo ->
                    _uiState.update { currentUiState ->
                        currentUiState.copy(
                            isLoading = false,
                            isError = false,
                            isGuestMode = false,
                            myPageInfo = myPageInfo,
                        )
                    }
                }.onFailure { throwable ->
                    if (throwable is CancellationException) throw throwable
                    if (throwable.isUnauthorized()) {
                        _uiState.update { currentUiState ->
                            currentUiState.copy(
                                isLoading = false,
                                isError = false,
                                isGuestMode = true,
                                myPageInfo = null,
                                profileEditor = null,
                            )
                        }
                        return@onFailure
                    }
                    _uiState.update { currentUiState ->
                        if (currentUiState.myPageInfo != null) {
                            currentUiState.copy(
                                isLoading = false,
                                isError = false,
                                isGuestMode = false,
                            )
                        } else {
                            currentUiState.copy(
                                isLoading = false,
                                isError = true,
                                isGuestMode = false,
                                myPageInfo = null,
                            )
                        }
                    }
                }
            }
    }

    fun openProfileEditor() {
        val info = uiState.value.myPageInfo ?: return
        val profile =
            MyPageProfile(
                nickname = info.nickname,
                leaveDays = MyPageLeaveDays(remaining = info.remainingLeaveDays, preferred = info.preferredLeaveDays),
            )
        _uiState.update { state ->
            if (state.profileEditor == null) state.copy(profileEditor = MyPageProfileEditorState(profile)) else state
        }
    }

    fun closeProfileEditor() {
        _uiState.update { state ->
            if (state.profileEditor?.isSubmitting == true) state else state.copy(profileEditor = null)
        }
    }

    fun editNickname(nickname: String) {
        editProfile { editor -> editor.copy(nickname = nickname, saveError = null) }
    }

    fun editRemainingLeaveDays(input: String) {
        editProfile { editor ->
            editor.copy(remainingLeaveDays = input.filter(Char::isDigit).take(2), saveError = editor.nicknameSaveError())
        }
    }

    fun editPreferredLeaveDays(input: String) {
        editProfile { editor ->
            editor.copy(preferredLeaveDays = input.filter(Char::isDigit).take(2), saveError = editor.nicknameSaveError())
        }
    }

    private fun editProfile(change: (MyPageProfileEditorState) -> MyPageProfileEditorState) {
        _uiState.update { state ->
            val editor = state.profileEditor ?: return@update state
            if (editor.isSubmitting) state else state.copy(profileEditor = change(editor))
        }
    }

    private fun MyPageProfileEditorState.nicknameSaveError(): MyPageProfileEditorState.SaveError? =
        saveError.takeIf { it == MyPageProfileEditorState.SaveError.NICKNAME_IN_USE }

    fun saveProfile() {
        val editor = uiState.value.profileEditor ?: return
        val update = editor.updateToSave() ?: return
        profileLoadJob?.cancel()
        _uiState.update { state -> state.copy(profileEditor = editor.copy(isSubmitting = true, saveError = null)) }

        viewModelScope.launch {
            val result =
                try {
                    updateMyPageProfileUseCase(update)
                } catch (exception: CancellationException) {
                    throw exception
                } catch (_: Exception) {
                    showProfileSaveError(MyPageProfileEditorState.SaveError.RETRY)
                    return@launch
                }
            when (result) {
                is MyPageProfileUpdateResult.Saved -> {
                    _uiState.update { state ->
                        state.copy(
                            profileEditor = null,
                            myPageInfo =
                                state.myPageInfo?.copy(
                                    nickname = result.profile.nickname,
                                    remainingLeaveDays = result.profile.leaveDays.remaining,
                                    preferredLeaveDays = result.profile.leaveDays.preferred,
                                ),
                        )
                    }
                    val effect =
                        when {
                            update.nickname != null && update.leaveDays != null -> MyPageSideEffect.ProfileUpdated
                            update.nickname != null -> MyPageSideEffect.NicknameUpdated
                            else -> MyPageSideEffect.LeaveDaysUpdated
                        }
                    _sideEffect.tryEmit(effect)
                }

                MyPageProfileUpdateResult.NicknameInUse ->
                    showProfileSaveError(MyPageProfileEditorState.SaveError.NICKNAME_IN_USE)

                MyPageProfileUpdateResult.InvalidInput ->
                    showProfileSaveError(MyPageProfileEditorState.SaveError.INVALID_INPUT)

                MyPageProfileUpdateResult.LoginRequired -> {
                    _uiState.update { state -> state.copy(profileEditor = null, myPageInfo = null, isGuestMode = true) }
                    _sideEffect.tryEmit(MyPageSideEffect.LoginRequired)
                }
            }
        }
    }

    private fun showProfileSaveError(error: MyPageProfileEditorState.SaveError) {
        _uiState.update { state -> state.copy(profileEditor = state.profileEditor?.copy(isSubmitting = false, saveError = error)) }
    }

    fun showDeleteScheduleDialog(periodId: Long) {
        _uiState.update { currentUiState ->
            currentUiState.copy(pendingDeleteScheduleId = periodId)
        }
    }

    fun dismissDeleteScheduleDialog() {
        _uiState.update { currentUiState ->
            currentUiState.copy(pendingDeleteScheduleId = null)
        }
    }

    fun confirmDeleteSchedule() {
        val pendingDeleteScheduleId = uiState.value.pendingDeleteScheduleId ?: return

        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.Default) {
                    deleteMyPageSelectedPeriodUseCase(periodId = pendingDeleteScheduleId)
                }
            }.onSuccess { myPageInfo ->
                _uiState.update { currentUiState ->
                    currentUiState.copy(
                        myPageInfo = currentUiState.myPageInfo?.copy(selectedPeriods = myPageInfo.selectedPeriods),
                        pendingDeleteScheduleId = null,
                    )
                }
                _sideEffect.tryEmit(MyPageSideEffect.SelectedPeriodDeleted)
            }
        }
    }

    fun showDeleteSavedPlaceDialog(placeId: Long) {
        _uiState.update { currentUiState ->
            currentUiState.copy(pendingDeletePlaceId = placeId)
        }
    }

    fun dismissDeleteSavedPlaceDialog() {
        _uiState.update { currentUiState ->
            currentUiState.copy(pendingDeletePlaceId = null)
        }
    }

    fun confirmDeleteSavedPlace() {
        val pendingDeletePlaceId = uiState.value.pendingDeletePlaceId ?: return

        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.Default) {
                    deleteMyPageSavedPlaceUseCase(placeId = pendingDeletePlaceId)
                }
            }.onSuccess { myPageInfo ->
                _uiState.update { currentUiState ->
                    currentUiState.copy(
                        myPageInfo = currentUiState.myPageInfo?.copy(savedPlaces = myPageInfo.savedPlaces),
                        pendingDeletePlaceId = null,
                    )
                }
                _sideEffect.tryEmit(MyPageSideEffect.SavedPlaceDeleted)
            }
        }
    }

    fun showLogoutDialog() {
        _uiState.update { currentUiState ->
            currentUiState.copy(isLogoutDialogVisible = true)
        }
    }

    fun hideLogoutDialog() {
        _uiState.update { currentUiState ->
            currentUiState.copy(isLogoutDialogVisible = false)
        }
    }

    fun confirmLogout() {
        logoutUseCase()
        _uiState.update { currentUiState ->
            currentUiState.copy(isLogoutDialogVisible = false)
        }
        _sideEffect.tryEmit(MyPageSideEffect.LoggedOut)
    }

    fun showWithdrawDialog() {
        _uiState.update { currentUiState ->
            currentUiState.copy(
                isWithdrawDialogVisible = true,
                withdrawInputText = "",
                isWithdrawConfirmEnabled = false,
                isWithdrawSubmitting = false,
            )
        }
    }

    fun hideWithdrawDialog() {
        if (uiState.value.isWithdrawSubmitting) {
            return
        }
        _uiState.update { currentUiState ->
            currentUiState.copy(
                isWithdrawDialogVisible = false,
                withdrawInputText = "",
                isWithdrawConfirmEnabled = false,
                isWithdrawSubmitting = false,
            )
        }
    }

    fun updateWithdrawInput(
        inputText: String,
        targetText: String,
    ) {
        _uiState.update { currentUiState ->
            currentUiState.copy(
                withdrawInputText = inputText,
                isWithdrawConfirmEnabled = inputText == targetText,
            )
        }
    }

    fun confirmWithdraw() {
        if (!uiState.value.isWithdrawConfirmEnabled || uiState.value.isWithdrawSubmitting) {
            return
        }
        viewModelScope.launch {
            _uiState.update { currentUiState ->
                currentUiState.copy(isWithdrawSubmitting = true)
            }
            runCatching {
                withContext(Dispatchers.Default) {
                    withdrawUseCase()
                }
            }.onSuccess {
                logoutUseCase()
                _uiState.update { currentUiState ->
                    currentUiState.copy(
                        isWithdrawDialogVisible = false,
                        withdrawInputText = "",
                        isWithdrawConfirmEnabled = false,
                        isWithdrawSubmitting = false,
                    )
                }
                _sideEffect.tryEmit(MyPageSideEffect.WithdrawCompleted)
            }.onFailure { throwable ->
                _uiState.update { currentUiState ->
                    currentUiState.copy(isWithdrawSubmitting = false)
                }
                if (throwable.isUnauthorized()) {
                    _sideEffect.tryEmit(MyPageSideEffect.LoginRequired)
                } else {
                    _sideEffect.tryEmit(MyPageSideEffect.WithdrawFailed)
                }
            }
        }
    }
}
