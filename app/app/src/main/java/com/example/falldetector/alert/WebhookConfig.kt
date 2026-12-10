package com.example.falldetector.alert

import com.example.falldetector.BuildConfig
import java.net.URI

enum class AuthType { NONE, BEARER, HEADER }

/**
 * AbabilX webhook settings. Values come from build config (local.properties); blank or
 * placeholder values mean "not configured" and no alert is sent.
 */
class WebhookConfig(
    val url: String,
    val authType: AuthType?,
    private val authToken: String,
    private val authHeaderName: String,
) {

    val isConfigured: Boolean
        get() = isValidUrl(url) && when (authType) {
            null -> false
            AuthType.NONE -> true
            AuthType.BEARER -> isRealValue(authToken)
            AuthType.HEADER -> isRealValue(authToken) && isValidHeaderName(authHeaderName)
        }

    fun authHeaders(): Map<String, String> = when (authType) {
        AuthType.BEARER -> mapOf("Authorization" to "Bearer $authToken")
        AuthType.HEADER -> mapOf(authHeaderName to authToken)
        AuthType.NONE, null -> emptyMap()
    }

    /** Never print the URL or token: the URL itself may carry a secret. */
    override fun toString(): String = "WebhookConfig(configured=$isConfigured, authType=$authType)"

    companion object {

        fun fromBuildConfig() = WebhookConfig(
            url = BuildConfig.ABABILX_WEBHOOK_URL,
            authType = parseAuthType(BuildConfig.ABABILX_AUTH_TYPE),
            authToken = BuildConfig.ABABILX_AUTH_TOKEN,
            authHeaderName = BuildConfig.ABABILX_AUTH_HEADER_NAME,
        )

        fun parseAuthType(raw: String): AuthType? = when (raw.trim().lowercase()) {
            "", "none" -> AuthType.NONE
            "bearer" -> AuthType.BEARER
            "header", "api_key", "apikey" -> AuthType.HEADER
            else -> null
        }

        internal fun isValidUrl(raw: String): Boolean {
            if (!isRealValue(raw)) return false
            val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return false
            val host = uri.host
            if (host.isNullOrBlank()) return false
            // https only; plain http is accepted for loopback (local test servers) and nothing else.
            return uri.scheme.equals("https", ignoreCase = true) ||
                (uri.scheme.equals("http", ignoreCase = true) && host in LOOPBACK_HOSTS)
        }

        private val LOOPBACK_HOSTS = setOf("127.0.0.1", "localhost", "[::1]")

        private fun isRealValue(value: String): Boolean {
            val v = value.trim()
            if (v.isEmpty()) return false
            val upper = v.uppercase()
            return '<' !in v && '>' !in v && PLACEHOLDER_MARKERS.none { it in upper }
        }

        private fun isValidHeaderName(name: String): Boolean =
            name.isNotBlank() && name.all { it.isLetterOrDigit() || it == '-' || it == '_' }

        private val PLACEHOLDER_MARKERS = listOf("REPLACE_ME", "YOUR_", "PLACEHOLDER", "CHANGEME", "EXAMPLE.COM")
    }
}
