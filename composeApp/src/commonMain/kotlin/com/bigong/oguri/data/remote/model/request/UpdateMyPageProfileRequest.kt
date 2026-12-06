package com.bigong.oguri.data.remote.model.request

import kotlinx.serialization.Serializable

@Serializable
data class UpdateMyPageProfileRequest(
    val nickname: String? = null,
    val dayOff: UpdateMemberDayOffRequest? = null,
)
