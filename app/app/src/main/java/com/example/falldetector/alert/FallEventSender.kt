package com.example.falldetector.alert

import android.content.Context

/** Remembers which events were already delivered so retries never post twice. */
interface SentEventStore {
    fun isSent(eventId: String): Boolean
    fun markSent(eventId: String)
}

class PrefsSentEventStore(context: Context) : SentEventStore {

    private val prefs = context.getSharedPreferences("sent_fall_events", Context.MODE_PRIVATE)

    override fun isSent(eventId: String): Boolean = prefs.contains(eventId)

    override fun markSent(eventId: String) {
        val editor = prefs.edit().putLong(eventId, System.currentTimeMillis())
        // Keep the store small: drop the oldest ids beyond the limit.
        val all = prefs.all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }
        if (all.size >= MAX_ENTRIES) {
            all.sortedBy { it.second }.take(all.size - MAX_ENTRIES + 1).forEach { editor.remove(it.first) }
        }
        editor.apply()
    }

    private companion object {
        const val MAX_ENTRIES = 100
    }
}

/** Retry/duplicate policy for one upload attempt, independent of WorkManager. */
class FallEventSender(
    private val poster: EventPoster,
    private val store: SentEventStore,
    private val maxAttempts: Int = 5,
) {

    sealed interface Outcome {
        data object Success : Outcome
        data class Retry(val reason: String) : Outcome
        data class Failure(val reason: String) : Outcome
    }

    /** [attempt] is 0-based (WorkManager's runAttemptCount). */
    fun send(eventId: String, json: String, attempt: Int): Outcome {
        if (store.isSent(eventId)) return Outcome.Success
        return when (val result = poster.post(eventId, json)) {
            DeliveryResult.Delivered -> {
                store.markSent(eventId)
                Outcome.Success
            }
            is DeliveryResult.RetryableFailure ->
                if (attempt + 1 >= maxAttempts) Outcome.Failure("gave up after ${attempt + 1} attempts: ${result.reason}")
                else Outcome.Retry(result.reason)
            is DeliveryResult.PermanentFailure -> Outcome.Failure(result.reason)
        }
    }
}
