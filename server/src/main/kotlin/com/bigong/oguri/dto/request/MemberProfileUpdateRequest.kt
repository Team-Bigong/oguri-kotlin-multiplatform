package com.bigong.oguri.dto.request

data class MemberProfileUpdateRequest(
    val nickname: String? = null,
    val dayOff: ProfileDayOffUpdate? = null,
)

data class ProfileDayOffUpdate(
    val preferredDayOff: Int?,
    val remainingDayOff: Int?,
)
