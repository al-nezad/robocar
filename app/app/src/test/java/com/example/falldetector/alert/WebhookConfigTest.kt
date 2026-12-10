package com.example.falldetector.alert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebhookConfigTest {

    private val url = "https://hooks.test.invalid/chat/abc/def"

    private fun config(
        url: String = this.url,
        authType: String = "none",
        token: String = "",
        header: String = "Authorization",
    ) = WebhookConfig(url, WebhookConfig.parseAuthType(authType), token, header)

    @Test
    fun httpsUrlWithoutAuth_isConfigured() {
        assertTrue(config().isConfigured)
        assertEquals(emptyMap<String, String>(), config().authHeaders())
    }

    @Test
    fun blankOrPlaceholderUrl_isNotConfigured() {
        assertFalse(config(url = "").isConfigured)
        assertFalse(config(url = "   ").isConfigured)
        assertFalse(config(url = "<ABABILX_WEBHOOK_URL>").isConfigured)
        assertFalse(config(url = "https://YOUR_WEBHOOK_HERE").isConfigured)
        assertFalse(config(url = "https://example.com/hook").isConfigured)
    }

    @Test
    fun nonHttpsUrl_isNotConfigured() {
        assertFalse(config(url = "http://hooks.test.invalid/x").isConfigured)
        assertFalse(config(url = "ftp://hooks.test.invalid/x").isConfigured)
        assertFalse(config(url = "not a url").isConfigured)
    }

    @Test
    fun httpLoopback_isAllowedForLocalTesting() {
        assertTrue(config(url = "http://127.0.0.1:8080/hook").isConfigured)
        assertTrue(config(url = "http://localhost:8080/hook").isConfigured)
    }

    @Test
    fun bearerAuth_requiresRealToken() {
        assertFalse(config(authType = "bearer", token = "").isConfigured)
        assertFalse(config(authType = "bearer", token = "REPLACE_ME").isConfigured)
        val c = config(authType = "bearer", token = "s3cret")
        assertTrue(c.isConfigured)
        assertEquals(mapOf("Authorization" to "Bearer s3cret"), c.authHeaders())
    }

    @Test
    fun headerAuth_usesCustomHeaderName() {
        val c = config(authType = "header", token = "k3y", header = "X-Api-Key")
        assertTrue(c.isConfigured)
        assertEquals(mapOf("X-Api-Key" to "k3y"), c.authHeaders())
        assertFalse(config(authType = "header", token = "k3y", header = "bad header").isConfigured)
    }

    @Test
    fun unknownAuthType_isNotConfigured() {
        assertNull(WebhookConfig.parseAuthType("oauth"))
        assertFalse(config(authType = "oauth").isConfigured)
    }

    @Test
    fun toString_doesNotLeakSecrets() {
        val text = config(authType = "bearer", token = "s3cret").toString()
        assertFalse("s3cret" in text)
        assertFalse(url in text)
    }
}
