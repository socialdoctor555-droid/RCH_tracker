package org.rch.register.data.sync

import org.rch.register.BuildConfig

/**
 * Compile-time Supabase endpoint configuration injected via GitHub Actions Secrets
 * (SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY) on the online-sync branch.
 */
data class SyncConfig(
    val baseUrl: String,
    val publishableKey: String,
    val enabled: Boolean = BuildConfig.SYNC_ENABLED,
) {
    val normalizedBaseUrl: String = baseUrl.trim().trimEnd('/')
    val normalizedKey: String = publishableKey.trim()

    val isConfigured: Boolean
        get() = enabled &&
            normalizedBaseUrl.startsWith("https://") &&
            normalizedKey.isNotEmpty()

    val authBaseUrl: String get() = "$normalizedBaseUrl/auth/v1"
    val restBaseUrl: String get() = "$normalizedBaseUrl/rest/v1"
    val storageBaseUrl: String get() = "$normalizedBaseUrl/storage/v1"

    companion object {
        const val PHOTO_BUCKET = "id-photos"

        fun fromBuildConfig(): SyncConfig = SyncConfig(
            baseUrl = BuildConfig.SUPABASE_URL,
            publishableKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY,
            enabled = BuildConfig.SYNC_ENABLED,
        )
    }
}
