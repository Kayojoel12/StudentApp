package com.example.studentapp

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.functions.Functions
import kotlinx.coroutines.withTimeoutOrNull

object SupabaseClient {

    // Définies dans local.properties (SUPABASE_URL / SUPABASE_KEY), voir README
    private val SUPABASE_URL = BuildConfig.SUPABASE_URL

    private val SUPABASE_KEY = BuildConfig.SUPABASE_KEY

    val client = createSupabaseClient(
        supabaseUrl = SUPABASE_URL,
        supabaseKey = SUPABASE_KEY
    ) {
        // 10 s par défaut : trop court pour un premier appel sur réseau mobile lent
        requestTimeout = kotlin.time.Duration.parse("30s")
        install(Auth)
        install(Postgrest)
        install(Storage)
        install(Functions)
    }

    /**
     * Ferme la session, même sans réseau : l'appel au serveur est limité à 3 s,
     * puis la session gardée sur le téléphone est effacée dans tous les cas.
     */
    suspend fun signOut() {
        runCatching { withTimeoutOrNull(3_000) { client.auth.signOut() } }
        runCatching { client.auth.clearSession() }
    }
}