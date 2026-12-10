package com.example.falldetector.alert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FallEventSenderTest {

    private class MemoryStore : SentEventStore {
        val sent = mutableSetOf<String>()
        override fun isSent(eventId: String) = eventId in sent
        override fun markSent(eventId: String) {
            sent += eventId
        }
    }

    private class FakePoster(var result: DeliveryResult) : EventPoster {
        var calls = 0
        override fun post(eventId: String, json: String): DeliveryResult {
            calls++
            return result
        }
    }

    @Test
    fun delivered_marksEventSent() {
        val store = MemoryStore()
        val sender = FallEventSender(FakePoster(DeliveryResult.Delivered), store)
        assertEquals(FallEventSender.Outcome.Success, sender.send("e1", "{}", attempt = 0))
        assertTrue(store.isSent("e1"))
    }

    @Test
    fun alreadySentEvent_isNotPostedAgain() {
        val store = MemoryStore().apply { markSent("e1") }
        val poster = FakePoster(DeliveryResult.Delivered)
        val sender = FallEventSender(poster, store)
        assertEquals(FallEventSender.Outcome.Success, sender.send("e1", "{}", attempt = 2))
        assertEquals(0, poster.calls)
    }

    @Test
    fun retryableFailure_retriesUntilMaxAttempts() {
        val poster = FakePoster(DeliveryResult.RetryableFailure("timeout"))
        val sender = FallEventSender(poster, MemoryStore(), maxAttempts = 3)
        assertTrue(sender.send("e1", "{}", attempt = 0) is FallEventSender.Outcome.Retry)
        assertTrue(sender.send("e1", "{}", attempt = 1) is FallEventSender.Outcome.Retry)
        assertTrue(sender.send("e1", "{}", attempt = 2) is FallEventSender.Outcome.Failure)
    }

    @Test
    fun permanentFailure_doesNotRetry() {
        val store = MemoryStore()
        val sender = FallEventSender(FakePoster(DeliveryResult.PermanentFailure("HTTP 401")), store)
        val outcome = sender.send("e1", "{}", attempt = 0)
        assertEquals(FallEventSender.Outcome.Failure("HTTP 401"), outcome)
        assertTrue(store.sent.isEmpty())
    }

    @Test
    fun successAfterRetries_isRecordedOnce() {
        val store = MemoryStore()
        val poster = FakePoster(DeliveryResult.RetryableFailure("HTTP 503"))
        val sender = FallEventSender(poster, store)
        sender.send("e1", "{}", attempt = 0)
        poster.result = DeliveryResult.Delivered
        assertEquals(FallEventSender.Outcome.Success, sender.send("e1", "{}", attempt = 1))
        assertEquals(FallEventSender.Outcome.Success, sender.send("e1", "{}", attempt = 2))
        assertEquals(2, poster.calls)
    }
}
