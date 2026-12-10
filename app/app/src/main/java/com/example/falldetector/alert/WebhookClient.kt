package com.example.falldetector.alert

import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

sealed interface DeliveryResult {
    data object Delivered : DeliveryResult
    data class RetryableFailure(val reason: String) : DeliveryResult
    data class PermanentFailure(val reason: String) : DeliveryResult
}

fun interface EventPoster {
    fun post(eventId: String, json: String): DeliveryResult
}

/** Blocking JSON POST to the webhook. Call from a background thread. */
class WebhookClient(
    private val config: WebhookConfig,
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 15_000,
    private val userAgent: String = "FallDetector-Android",
    /** Receives one line per attempt (status + response snippet; never the URL or auth). */
    private val log: (String) -> Unit = {},
) : EventPoster {

    override fun post(eventId: String, json: String): DeliveryResult {
        if (!config.isConfigured) return DeliveryResult.PermanentFailure("webhook not configured")

        val connection = try {
            URL(config.url).openConnection() as HttpURLConnection
        } catch (e: Exception) {
            return DeliveryResult.PermanentFailure("invalid webhook url")
        }

        return try {
            val body = json.toByteArray(Charsets.UTF_8)
            connection.apply {
                requestMethod = "POST"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                doOutput = true
                useCaches = false
                instanceFollowRedirects = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", userAgent)
                // Same id on every retry so the receiver can drop duplicates.
                setRequestProperty("Idempotency-Key", eventId)
                setRequestProperty("X-Event-Id", eventId)
                config.authHeaders().forEach { (name, value) -> setRequestProperty(name, value) }
                setFixedLengthStreamingMode(body.size)
            }
            connection.outputStream.use { it.write(body) }

            val code = connection.responseCode
            val response = runCatching {
                (if (code >= 400) connection.errorStream else connection.inputStream)
                    ?.use { it.readBytes() }
                    ?.toString(Charsets.UTF_8)
            }.getOrNull().orEmpty()
            log("event $eventId -> HTTP $code ${response.take(MAX_LOGGED_RESPONSE)}")
            classify(code, response)
        } catch (e: SocketTimeoutException) {
            DeliveryResult.RetryableFailure("timeout")
        } catch (e: IOException) {
            DeliveryResult.RetryableFailure("network error (${e.javaClass.simpleName})")
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val MAX_LOGGED_RESPONSE = 500
        private val SUCCESS_FALSE = Regex("\"success\"\\s*:\\s*false")
        private val ERROR_TEXT = Regex("\"error\"\\s*:\\s*\"([^\"]{0,200})\"")

        /** Some hooks answer 2xx with {"success":false,...}; that is a rejection, not a delivery. */
        fun classify(code: Int, response: String = ""): DeliveryResult = when {
            code in 200..299 && SUCCESS_FALSE.containsMatchIn(response) -> DeliveryResult.PermanentFailure(
                "rejected by webhook: " + (ERROR_TEXT.find(response)?.groupValues?.get(1) ?: "success=false"),
            )
            code in 200..299 -> DeliveryResult.Delivered
            code == 408 || code == 429 || code >= 500 -> DeliveryResult.RetryableFailure("HTTP $code")
            else -> DeliveryResult.PermanentFailure(
                "HTTP $code" + (ERROR_TEXT.find(response)?.groupValues?.get(1)?.let { ": $it" } ?: ""),
            )
        }
    }
}
