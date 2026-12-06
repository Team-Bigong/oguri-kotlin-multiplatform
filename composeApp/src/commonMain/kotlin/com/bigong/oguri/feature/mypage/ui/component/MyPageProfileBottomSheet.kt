package com.bigong.oguri.feature.mypage.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bigong.oguri.core.designsystem.Mint70
import com.bigong.oguri.core.designsystem.Neutral0
import com.bigong.oguri.core.designsystem.Neutral30
import com.bigong.oguri.core.designsystem.Neutral5
import com.bigong.oguri.core.designsystem.Neutral50
import com.bigong.oguri.core.designsystem.Neutral90
import com.bigong.oguri.core.designsystem.OguriTheme
import com.bigong.oguri.core.designsystem.Orange70
import com.bigong.oguri.core.ui.component.LabeledTextField
import com.bigong.oguri.core.util.extension.dismissKeyboardOnOutsideTouch
import com.bigong.oguri.core.util.extension.noRippleClickable
import com.bigong.oguri.domain.model.OnboardingLeaveDaysValidationError
import com.bigong.oguri.feature.mypage.ui.model.MyPageProfileEditorState
import com.bigong.oguri.profile.NicknamePolicy
import oguri.composeapp.generated.resources.Res
import oguri.composeapp.generated.resources.btn_exit
import oguri.composeapp.generated.resources.calendar_leave_days_sheet_done
import oguri.composeapp.generated.resources.mypage_leave_days_field_preferred
import oguri.composeapp.generated.resources.mypage_leave_days_field_remaining
import oguri.composeapp.generated.resources.mypage_leave_days_unit
import oguri.composeapp.generated.resources.mypage_profile_close
import oguri.composeapp.generated.resources.mypage_profile_field_nickname
import oguri.composeapp.generated.resources.mypage_profile_nickname_characters
import oguri.composeapp.generated.resources.mypage_profile_nickname_in_use
import oguri.composeapp.generated.resources.mypage_profile_nickname_length
import oguri.composeapp.generated.resources.mypage_profile_nickname_missing_letter_or_digit
import oguri.composeapp.generated.resources.mypage_profile_save_invalid_input
import oguri.composeapp.generated.resources.mypage_profile_save_retry
import oguri.composeapp.generated.resources.mypage_profile_saving
import oguri.composeapp.generated.resources.mypage_profile_sheet_title
import oguri.composeapp.generated.resources.onboarding_day_off_error_max_remaining
import oguri.composeapp.generated.resources.onboarding_day_off_error_positive
import oguri.composeapp.generated.resources.onboarding_day_off_error_preferred_exceeds_remaining
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyPageProfileBottomSheet(
    editor: MyPageProfileEditorState,
    onNicknameChange: (String) -> Unit,
    onRemainingLeaveDaysChange: (String) -> Unit,
    onPreferredLeaveDaysChange: (String) -> Unit,
    onDismissRequest: () -> Unit,
    onSubmit: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val isSubmitting by rememberUpdatedState(editor.isSubmitting)
    val sheetState =
        rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { value -> value != SheetValue.Hidden || !isSubmitting },
        )
    val isSubmitEnabled = editor.updateToSave() != null
    val unit = stringResource(Res.string.mypage_leave_days_unit)
    val leaveDaysKeyboard = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done)

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        sheetGesturesEnabled = !editor.isSubmitting,
        shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
        containerColor = Neutral5,
        dragHandle = {
            Box(
                modifier =
                    Modifier
                        .padding(top = 12.dp)
                        .size(width = 68.dp, height = 4.dp)
                        .background(color = Neutral50, shape = RoundedCornerShape(percent = 50)),
            )
        },
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .dismissKeyboardOnOutsideTouch()
                    .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(Res.string.mypage_profile_sheet_title),
                    style = OguriTheme.typography.cardTitle,
                    color = Neutral90,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconButton(onClick = onDismissRequest, enabled = !editor.isSubmitting) {
                    Image(
                        painter = painterResource(Res.drawable.btn_exit),
                        contentDescription = stringResource(Res.string.mypage_profile_close),
                        colorFilter = ColorFilter.tint(Neutral50),
                        modifier = Modifier.size(36.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            LabeledTextField(
                labelText = stringResource(Res.string.mypage_profile_field_nickname),
                value = editor.nickname,
                onValueChange = onNicknameChange,
                placeholderText = "",
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                warningText = editor.nicknameWarning(),
                enabled = !editor.isSubmitting,
            )

            Spacer(modifier = Modifier.height(18.dp))

            LabeledTextField(
                labelText = stringResource(Res.string.mypage_leave_days_field_remaining),
                value = editor.remainingLeaveDays,
                onValueChange = onRemainingLeaveDaysChange,
                placeholderText = "0",
                unitText = unit,
                keyboardOptions = leaveDaysKeyboard,
                warningText = editor.remainingDaysError?.toWarningText(),
                enabled = !editor.isSubmitting,
            )

            Spacer(modifier = Modifier.height(18.dp))

            LabeledTextField(
                labelText = stringResource(Res.string.mypage_leave_days_field_preferred),
                value = editor.preferredLeaveDays,
                onValueChange = onPreferredLeaveDaysChange,
                placeholderText = "0",
                unitText = unit,
                keyboardOptions = leaveDaysKeyboard,
                warningText = editor.preferredDaysError?.toWarningText(),
                enabled = !editor.isSubmitting,
            )

            val saveError =
                when (editor.saveError) {
                    MyPageProfileEditorState.SaveError.INVALID_INPUT -> stringResource(Res.string.mypage_profile_save_invalid_input)
                    MyPageProfileEditorState.SaveError.RETRY -> stringResource(Res.string.mypage_profile_save_retry)
                    MyPageProfileEditorState.SaveError.NICKNAME_IN_USE, null -> null
                }
            if (saveError != null) {
                Text(
                    text = saveError,
                    style = OguriTheme.typography.bodyMedium,
                    color = Orange70,
                    modifier = Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .background(color = if (isSubmitEnabled) Mint70 else Neutral30, shape = RoundedCornerShape(8.dp))
                        .semantics { role = Role.Button }
                        .noRippleClickable(
                            onClick = {
                                focusManager.clearFocus()
                                onSubmit()
                            },
                            enabled = isSubmitEnabled,
                        ).padding(vertical = 12.dp, horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text =
                        stringResource(
                            if (editor.isSubmitting) Res.string.mypage_profile_saving else Res.string.calendar_leave_days_sheet_done,
                        ),
                    style = OguriTheme.typography.cardTitle,
                    color = if (isSubmitEnabled && OguriTheme.isDarkTheme) Neutral0 else Neutral90,
                )
            }
        }
    }
}

@Composable
private fun MyPageProfileEditorState.nicknameWarning(): String? =
    when (nicknameViolation) {
        NicknamePolicy.Violation.LENGTH ->
            stringResource(
                Res.string.mypage_profile_nickname_length,
                NicknamePolicy.MIN_LENGTH,
                NicknamePolicy.MAX_LENGTH,
            )
        NicknamePolicy.Violation.CHARACTERS -> stringResource(Res.string.mypage_profile_nickname_characters)
        NicknamePolicy.Violation.MISSING_LETTER_OR_DIGIT -> stringResource(Res.string.mypage_profile_nickname_missing_letter_or_digit)
        null ->
            if (saveError == MyPageProfileEditorState.SaveError.NICKNAME_IN_USE) {
                stringResource(Res.string.mypage_profile_nickname_in_use)
            } else {
                null
            }
    }

@Composable
private fun OnboardingLeaveDaysValidationError.toWarningText(): String =
    when (this) {
        OnboardingLeaveDaysValidationError.DAY_OFF_MUST_BE_POSITIVE ->
            stringResource(Res.string.onboarding_day_off_error_positive)
        OnboardingLeaveDaysValidationError.REMAINING_DAY_OFF_EXCEEDS_MAX ->
            stringResource(Res.string.onboarding_day_off_error_max_remaining)
        OnboardingLeaveDaysValidationError.PREFERRED_DAY_OFF_EXCEEDS_REMAINING ->
            stringResource(Res.string.onboarding_day_off_error_preferred_exceeds_remaining)
    }
