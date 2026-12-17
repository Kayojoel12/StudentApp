
package com.example.studentapp.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "absences")
data class AbsenceEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val studentEmail: String,
    val courseTitle: String,
    val date: String,
    val reason: String = "",
    val isJustified: Boolean = false
)
