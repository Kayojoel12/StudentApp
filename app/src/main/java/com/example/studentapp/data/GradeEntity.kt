package com.example.studentapp.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(
    tableName = "grades"
)
data class GradeEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val studentEmail: String,
    val semester: Int,
    val subject: String,
    val score: Double
)