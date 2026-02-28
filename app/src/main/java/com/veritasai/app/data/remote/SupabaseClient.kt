package com.veritasai.app.data.remote

import com.veritasai.app.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.postgrest.Postgrest
import io.ktor.client.plugins.HttpTimeout
import io.github.jan.supabase.compose.auth.ComposeAuth
import io.github.jan.supabase.compose.auth.googleNativeLogin
import io.github.jan.supabase.compose.auth.appleNativeLogin

/**
 * Singleton Supabase client initialized with keys from BuildConfig.
 * Keys are loaded from local.properties (gitignored) at build time.
 */
object SupabaseClientProvider {

    val client: SupabaseClient by lazy {
        createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            supabaseKey = BuildConfig.SUPABASE_ANON_KEY
        ) {
            // Authentication module
            install(Auth)
            // Database module
            install(Postgrest)
            // Native OAuth for Compose
            install(ComposeAuth) {
                googleNativeLogin(serverClientId = "PUT_YOUR_GOOGLE_WEB_CLIENT_ID_HERE")
            }
        }
    }
}
