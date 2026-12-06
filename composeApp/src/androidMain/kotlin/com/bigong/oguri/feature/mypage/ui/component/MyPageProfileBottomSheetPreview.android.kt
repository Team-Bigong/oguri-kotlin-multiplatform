package com.bigong.oguri.feature.mypage.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.bigong.oguri.core.designsystem.OguriTheme
import com.bigong.oguri.domain.model.MyPageLeaveDays
import com.bigong.oguri.domain.model.MyPageProfile
import com.bigong.oguri.feature.mypage.ui.model.MyPageProfileEditorState

@Preview(showBackground = true)
@Composable
private fun MyPageProfileBottomSheetPreview() {
    OguriTheme {
        MyPageProfileBottomSheet(
            editor =
                MyPageProfileEditorState(
                    original = MyPageProfile(nickname = "오구리 여행", leaveDays = MyPageLeaveDays(remaining = 21, preferred = 3)),
                    nickname = "오구리_여행",
                ),
            onNicknameChange = {},
            onRemainingLeaveDaysChange = {},
            onPreferredLeaveDaysChange = {},
            onDismissRequest = {},
            onSubmit = {},
        )
    }
}
