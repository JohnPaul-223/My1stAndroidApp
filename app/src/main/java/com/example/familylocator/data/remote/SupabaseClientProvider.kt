package com.example.familylocator.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime

object SupabaseClientProvider {
    // Base Supabase URL (Root domain without trailing /rest/v1/)
    var SUPABASE_URL = "https://uxwdforvqjobthvzphbk.supabase.co"
    var SUPABASE_KEY = "sb_publishable_EHC06GZtxURtjRTRjt3-cA_vJdPrHAM"

    val client: SupabaseClient by lazy {
        val cleanUrl = SUPABASE_URL.trimEnd('/').removeSuffix("/rest/v1")
        createSupabaseClient(
            supabaseUrl = cleanUrl,
            supabaseKey = SUPABASE_KEY
        ) {
            install(Postgrest)
            install(Realtime)
            install(Auth)
        }
    }

    fun isConfigured(): Boolean {
        return SUPABASE_URL.contains(".supabase.co") && SUPABASE_KEY.isNotBlank()
    }
}
