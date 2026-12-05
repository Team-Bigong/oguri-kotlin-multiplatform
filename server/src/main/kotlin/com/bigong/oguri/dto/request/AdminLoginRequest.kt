package com.bigong.oguri.dto.request

data class AdminLoginRequest(
    val username: String,
    val password: String,
    val rememberMe: Boolean = false,
)
