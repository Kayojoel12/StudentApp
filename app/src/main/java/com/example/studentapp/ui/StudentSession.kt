package com.example.studentapp.ui

import android.app.Activity
import com.example.studentapp.data.StudentDatabase
import com.example.studentapp.data.StudentRepository

/** Informations affichées sur l'étudiant connecté. */
data class StudentInfo(
    val email: String,
    val fullName: String,
    val degree: String,
    val level: String,
    val matricule: String,
    val absencesCount: Int
) {
    val firstName: String get() = fullName.substringBefore(' ')
    val initials: String get() = UiKit.initials(fullName)
}

object StudentSession {

    /**
     * Construit le profil à partir de l'e-mail transmis à la connexion,
     * complété par la base locale Room quand l'étudiant y existe.
     */
    suspend fun load(activity: Activity): StudentInfo {
        val email = activity.intent?.getStringExtra("USER_EMAIL")?.trim().orEmpty()
        val repository = StudentRepository(StudentDatabase.getInstance(activity).studentDao())
        val entity = runCatching {
            if (email.isNotEmpty()) repository.getStudentByEmail(email) else null
        }.getOrNull()

        // Un nom égal au début de l'e-mail (ancienne version) n'est pas un vrai nom
        val name = entity?.fullName
            ?.takeIf { it.isNotBlank() && !it.equals(email.substringBefore('@'), ignoreCase = true) }
            ?: UiKit.nameFromEmail(email)
        val degree = entity?.degree ?: "Licence Génie Logiciel"
        val level = when {
            "master" in degree.lowercase() -> "M1"
            else -> "L2"
        }
        val matricule = "STU" + (2024000 + ((email.hashCode() and 0x7fffffff) % 1000))

        return StudentInfo(
            email = email.ifEmpty { "—" },
            fullName = name,
            degree = degree,
            level = level,
            matricule = matricule,
            absencesCount = entity?.absencesCount ?: 2
        )
    }
}
