package com.example.studentapp.data

import android.util.Log
import com.example.studentapp.SupabaseClient
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class NewStudentProfile(
    val id: String,
    @SerialName("display_name") val displayName: String,
    val role: String = "student",
    @SerialName("is_active") val isActive: Boolean = true
)

@Serializable
private data class MinimalStudentProfile(
    val id: String,
    val role: String = "student",
    @SerialName("is_active") val isActive: Boolean = true
)

/**
 * Garantit qu'un étudiant possède sa ligne dans la table `profiles`.
 *
 * Normalement un déclencheur Supabase la crée à l'inscription ; si ce
 * déclencheur n'existe pas, l'app la crée elle-même (rôle « student »
 * uniquement). Sans cette ligne, la connexion échoue avec
 * « Profil utilisateur introuvable ».
 */
object ProfileSync {

    suspend fun fetch(userId: String): UserProfile? = runCatching {
        SupabaseClient.client.from("profiles")
            .select { filter { eq("id", userId) } }
            .decodeSingleOrNull<UserProfile>()
    }.onFailure { Log.e("PROFILE_SYNC", "Lecture du profil impossible", it) }
        .getOrNull()

    suspend fun ensureStudentProfile(userId: String, displayName: String): UserProfile? {
        fetch(userId)?.let { return it }

        // 1er essai : avec le nom affiché
        val inserted = runCatching {
            SupabaseClient.client.from("profiles")
                .upsert(NewStudentProfile(userId, displayName)) { ignoreDuplicates = true }
        }.onFailure { Log.w("PROFILE_SYNC", "Création avec nom impossible", it) }.isSuccess

        // 2e essai : colonnes minimales (si display_name n'existe pas)
        if (!inserted) {
            runCatching {
                SupabaseClient.client.from("profiles")
                    .upsert(MinimalStudentProfile(userId)) { ignoreDuplicates = true }
            }.onFailure { Log.e("PROFILE_SYNC", "Création du profil impossible", it) }
        }

        return fetch(userId)
    }
}
