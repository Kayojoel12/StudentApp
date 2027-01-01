package com.example.studentapp.data

import android.content.Context
import android.util.Log
import com.example.studentapp.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class AttendanceRow(
    @SerialName("subject_id") val subjectId: String,
    @SerialName("attendance_date") val date: String,
    val status: String
)

@Serializable
private data class SubjectName(val id: String, val name: String)

/** [upToDate] = false : le serveur n'a pas répondu, [items] vient du téléphone. */
data class Absences(val items: List<AbsenceEntity>, val upToDate: Boolean)

private const val LATE = "late"

val AbsenceEntity.isLate: Boolean get() = reason == LATE

/**
 * Absences et retards saisis par les professeurs (table `attendance`),
 * gardés dans Room pour rester visibles hors connexion.
 */
object AbsenceSync {

    suspend fun load(context: Context, email: String): Absences {
        val dao = StudentDatabase.getInstance(context).studentDao()
        val upToDate = try {
            dao.replaceAbsences(email, fetch(email))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ABSENCES", "Serveur injoignable, lecture locale", e)
            false
        }
        return Absences(dao.getAbsencesForStudent(email), upToDate)
    }

    private suspend fun fetch(email: String): List<AbsenceEntity> {
        val client = SupabaseClient.client
        val userId = client.auth.currentUserOrNull()?.id ?: error("Aucune session en ligne")

        val rows = client.from("attendance").select {
            filter {
                eq("student_id", userId)
                neq("status", "present")
            }
        }.decodeList<AttendanceRow>()
        if (rows.isEmpty()) return emptyList()

        val names = client.from("subjects").select()
            .decodeList<SubjectName>().associate { it.id to it.name }

        return rows.map {
            AbsenceEntity(
                studentEmail = email,
                courseTitle = names[it.subjectId] ?: "Matière supprimée",
                date = it.date.take(10),
                reason = it.status
            )
        }
    }
}
