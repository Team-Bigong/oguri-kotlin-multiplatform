package com.bigong.oguri.domain.model

data class MyPageProfile(
    val nickname: String,
    val leaveDays: MyPageLeaveDays,
)

data class MyPageLeaveDays(
    val remaining: Int,
    val preferred: Int,
)

data class MyPageProfileUpdate(
    val nickname: String?,
    val leaveDays: MyPageLeaveDays?,
)

sealed interface MyPageProfileUpdateResult {
    data class Saved(
        val profile: MyPageProfile,
    ) : MyPageProfileUpdateResult

    data object NicknameInUse : MyPageProfileUpdateResult

    data object InvalidInput : MyPageProfileUpdateResult

    data object LoginRequired : MyPageProfileUpdateResult
}
