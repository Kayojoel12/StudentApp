
package com.example.studentapp.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "students",
    indices = [
        Index(value = ["email"], unique = true)
    ]
)
data class StudentEntity(

    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,

    val fullName: String,

    val email: String,

    // Mot de passe haché avec PBKDF2
    val password: String,

    val degree: String = "Licence Génie Logiciel",

    val absencesCount: Int = 0,

    val supabaseId: String? = null,

    val isSynced: Boolean = false,

    // false = ancien mot de passe en clair
    // true = mot de passe haché
    val passwordHashed: Boolean = false
)
