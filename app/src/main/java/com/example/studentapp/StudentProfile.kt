
package com.example.studentapp

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class StudentProfile(
    val id: String,
    @SerialName("display_name")
    val displayName: String = "",
    val role: String = "student",
    val phone: String? = null,
    val department: String? = null,
    @SerialName("is_active")
    val isActive: Boolean = true
)
