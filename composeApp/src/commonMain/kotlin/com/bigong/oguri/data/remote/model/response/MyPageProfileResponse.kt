package com.bigong.oguri.data.remote.model.response

import kotlinx.serialization.Serializable

@Serializable
data class MyPageProfileResponse(
    val nickname: String,
    val remainingDayOff: Int,
    val preferredDayOff: Int,
)
