package com.example.falldetector.alert

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Exercises the real HTTP code path against a local loopback server (http is allowed only for loopback). */
class WebhookClientTest {

    private var server: ServerSocket? = null

    private data class Received(val method: String, val headers: Map<String, String>, val body: String)

    private val received = CopyOnWriteArrayList<Received>()

    /** Minimal one-request-per-connection HTTP/1.1 server (android.jar has no com.sun.net.httpserver). */
    private fun startServer(status: Int, delayMs: Long = 0, reply: String = "{\"ok\":true}"): String {
        val socket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        server = socket
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val conn = try { socket.accept() } catch (e: IOException) { break }
                conn.use { handle(it, status, delayMs, reply) }
            }
        }
        return "http://127.0.0.1:${socket.localPort}/hook"
    }

    private fun handle(conn: Socket, status: Int, delayMs: Long, replyText: String) {
        val input = BufferedInputStream(conn.getInputStream())
        val requestLine = readLine(input)
        val headers = generateSequence { readLine(input).takeIf { it.isNotEmpty() } }
            .associate { line -> line.substringBefore(':').trim().lowercase() to line.substringAfter(':').trim() }
        val length = headers["content-length"]?.toInt() ?: 0
        val body = ByteArray(length).also { buf ->
            var read = 0
            while (read < length) read += input.read(buf, read, length - read).also { if (it < 0) return }
        }
        received += Received(requestLine.substringBefore(' '), headers, body.toString(Charsets.UTF_8))
        if (delayMs > 0) Thread.sleep(delayMs)
        val reply = replyText.toByteArray()
        val out = conn.getOutputStream()
        out.write(
            ("HTTP/1.1 $status Test\r\nContent-Type: application/json\r\n" +
                "Content-Length: ${reply.size}\r\nConnection: close\r\n\r\n").toByteArray(),
        )
        out.write(reply)
        out.flush()
    }

    private fun readLine(input: BufferedInputStream): String {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0 || c == '\n'.code) break
            if (c != '\r'.code) sb.append(c.toChar())
        }
        return sb.toString()
    }

    @After
    fun tearDown() {
        server?.close()
    }

    private fun client(url: String, auth: AuthType = AuthType.NONE, token: String = "", readTimeoutMs: Int = 2_000) =
        WebhookClient(
            config = WebhookConfig(url, auth, token, "Authorization"),
            connectTimeoutMs = 2_000,
            readTimeoutMs = readTimeoutMs,
        )

    @Test
    fun success_postsJsonWithIdempotencyHeaders() {
        val url = startServer(200)
        val result = client(url).post("evt-1", """{"event_id":"evt-1"}""")

        assertEquals(DeliveryResult.Delivered, result)
        val req = received.single()
        assertEquals("POST", req.method)
        assertEquals("""{"event_id":"evt-1"}""", req.body)
        assertTrue(req.headers["content-type"]!!.startsWith("application/json"))
        assertEquals("evt-1", req.headers["idempotency-key"])
        assertEquals("evt-1", req.headers["x-event-id"])
        assertTrue("authorization" !in req.headers)
    }

    @Test
    fun bearerAuth_isSent() {
        val url = startServer(204)
        assertEquals(DeliveryResult.Delivered, client(url, AuthType.BEARER, "t0k").post("e", "{}"))
        assertEquals("Bearer t0k", received.single().headers["authorization"])
    }

    @Test
    fun okStatusWithSuccessFalse_isRejected() {
        val url = startServer(200, reply = """{"success":false,"error":"channel archived"}""")
        assertEquals(
            DeliveryResult.PermanentFailure("rejected by webhook: channel archived"),
            client(url).post("e", "{}"),
        )
    }

    @Test
    fun clientError_includesWebhookErrorText() {
        val url = startServer(400, reply = """{"error":"content or file is required","success":false}""")
        assertEquals(
            DeliveryResult.PermanentFailure("HTTP 400: content or file is required"),
            client(url).post("e", "{}"),
        )
    }

    @Test
    fun responseIsLogged() {
        val url = startServer(201, reply = """{"data":{"id":"m1"},"success":true}""")
        val lines = mutableListOf<String>()
        val c = WebhookClient(WebhookConfig(url, AuthType.NONE, "", "Authorization"), log = { lines += it })
        assertEquals(DeliveryResult.Delivered, c.post("evt-9", "{}"))
        assertEquals("""event evt-9 -> HTTP 201 {"data":{"id":"m1"},"success":true}""", lines.single())
    }

    @Test
    fun serverError_isRetryable() {
        val url = startServer(503)
        assertEquals(DeliveryResult.RetryableFailure("HTTP 503"), client(url).post("e", "{}"))
    }

    @Test
    fun rateLimit_isRetryable() {
        val url = startServer(429)
        assertEquals(DeliveryResult.RetryableFailure("HTTP 429"), client(url).post("e", "{}"))
    }

    @Test
    fun clientError_isPermanent() {
        val url = startServer(401)
        assertEquals(DeliveryResult.PermanentFailure("HTTP 401"), client(url).post("e", "{}"))
    }

    @Test
    fun slowServer_timesOutAsRetryable() {
        val url = startServer(200, delayMs = 1_500)
        assertEquals(DeliveryResult.RetryableFailure("timeout"), client(url, readTimeoutMs = 300).post("e", "{}"))
    }

    @Test
    fun connectionRefused_isRetryable() {
        val port = ServerSocket(0).use { it.localPort } // closed again: nothing listens there
        val result = client("http://127.0.0.1:$port/hook").post("e", "{}")
        assertTrue(result is DeliveryResult.RetryableFailure)
    }

    @Test
    fun notConfigured_isPermanentWithoutNetwork() {
        val c = WebhookClient(WebhookConfig("", AuthType.NONE, "", "Authorization"))
        assertEquals(DeliveryResult.PermanentFailure("webhook not configured"), c.post("e", "{}"))
    }

    @Test
    fun classify_mapsStatusCodes() {
        assertEquals(DeliveryResult.Delivered, WebhookClient.classify(201))
        assertTrue(WebhookClient.classify(408) is DeliveryResult.RetryableFailure)
        assertTrue(WebhookClient.classify(500) is DeliveryResult.RetryableFailure)
        assertTrue(WebhookClient.classify(302) is DeliveryResult.PermanentFailure)
        assertTrue(WebhookClient.classify(404) is DeliveryResult.PermanentFailure)
    }
}
