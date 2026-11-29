package com.bigong.oguri.domain.model

data class Experience(
    val title: String,
    val summary: String,
    val thumbnailUrl: String,
    val advertisementUrl: String,
    val id: Long? = null,
)
