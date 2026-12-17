package com.example.studentapp

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.functions.Functions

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
}