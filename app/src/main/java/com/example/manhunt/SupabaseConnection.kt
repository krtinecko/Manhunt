package com.example.manhunt

import java.io.IOException
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object SupabaseConnection {
    private val settingsUrl = URI("https://splncbwnkspdnlxwlokd.supabase.co/auth/v1/settings").toURL()

    val isConfigured: Boolean
        get() = BuildConfig.SUPABASE_PUBLISHABLE_KEY.isNotEmpty()

    suspend fun isReachable(): Boolean = withContext(Dispatchers.IO) {
        val connection = settingsUrl.openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            connection.setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            connection.responseCode == HttpsURLConnection.HTTP_OK
        } catch (_: IOException) {
            false
        } finally {
            connection.disconnect()
        }
    }
}
