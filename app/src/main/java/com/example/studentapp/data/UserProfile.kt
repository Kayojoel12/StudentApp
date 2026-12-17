package com.example.studentapp.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class UserProfile(
    val id: String,
    val role: String,
    @SerialName("is_active")
    val is_active: Boolean,
    @SerialName("display_name")
    val displayName: String? = null
)