package com.bigong.oguri.feature.mypage.ui.model

import com.bigong.oguri.domain.model.MyPageLeaveDays
import com.bigong.oguri.domain.model.MyPageProfile
import com.bigong.oguri.domain.model.MyPageProfileUpdate
import com.bigong.oguri.domain.model.OnboardingLeaveDaysValidationError
import com.bigong.oguri.domain.usecase.ValidateOnboardingLeaveDaysUseCase
import com.bigong.oguri.profile.NicknamePolicy

data class MyPageProfileEditorState(
    val original: MyPageProfile,
    val nickname: String = original.nickname,
    val remainingLeaveDays: String = original.leaveDays.remaining.toString(),
    val preferredLeaveDays: String = original.leaveDays.preferred.toString(),
    val isSubmitting: Boolean = false,
    val saveError: SaveError? = null,
) {
    enum class SaveError {
        NICKNAME_IN_USE,
        INVALID_INPUT,
        RETRY,
    }

    private val normalizedNickname: String = NicknamePolicy.normalize(nickname)
    private val nicknameChanged: Boolean = nickname != original.nickname && normalizedNickname != original.nickname
    val nicknameViolation: NicknamePolicy.Violation? =
        if (nicknameChanged) NicknamePolicy.validate(normalizedNickname) else null

    private val remainingDays: Int? = remainingLeaveDays.toIntOrNull()
    private val preferredDays: Int? = preferredLeaveDays.toIntOrNull()
    private val leaveDaysChanged: Boolean = remainingDays != original.leaveDays.remaining || preferredDays != original.leaveDays.preferred
    private val leaveDaysValidation = validateLeaveDays(remainingDays, preferredDays)
    val remainingDaysError: OnboardingLeaveDaysValidationError? = leaveDaysValidation.remainingDayOffError.takeIf { leaveDaysChanged }
    val preferredDaysError: OnboardingLeaveDaysValidationError? = leaveDaysValidation.preferredDayOffError.takeIf { leaveDaysChanged }

    fun updateToSave(): MyPageProfileUpdate? {
        if (isSubmitting ||
            nicknameViolation != null ||
            saveError == SaveError.NICKNAME_IN_USE ||
            saveError == SaveError.INVALID_INPUT
        ) {
            return null
        }
        val leaveDays =
            if (leaveDaysChanged) {
                if (remainingDays == null || preferredDays == null || remainingDaysError != null || preferredDaysError != null) return null
                MyPageLeaveDays(remaining = remainingDays, preferred = preferredDays)
            } else {
                null
            }
        if (!nicknameChanged && leaveDays == null) return null
        return MyPageProfileUpdate(nickname = normalizedNickname.takeIf { nicknameChanged }, leaveDays = leaveDays)
    }
}

private val validateLeaveDays = ValidateOnboardingLeaveDaysUseCase()
