
package com.example.studentapp.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "timetable")
data class TimetableEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val dayOfWeek: String,
    val timeSlot: String,
    val courseTitle: String,
    val classroom: String = ""
)
