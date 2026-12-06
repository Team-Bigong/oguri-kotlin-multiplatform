package com.bigong.oguri.dto.response

data class MemberProfileResponse(
    val nickname: String,
    val preferredDayOff: Int,
    val remainingDayOff: Int,
)
