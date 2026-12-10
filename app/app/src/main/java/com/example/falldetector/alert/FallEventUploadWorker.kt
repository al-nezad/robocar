package com.example.falldetector.alert

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Delivers one fall event to the webhook; WorkManager handles backoff and survives app restarts. */
class FallEventUploadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val eventId = inputData.getString(KEY_EVENT_ID)
        val json = inputData.getString(KEY_JSON)
        if (eventId == null || json == null) return@withContext Result.failure(errorData("missing event data"))

        val sender = FallEventSender(
            poster = WebhookClient(WebhookConfig.fromBuildConfig(), log = { Log.i(TAG, it) }),
            store = PrefsSentEventStore(applicationContext),
            maxAttempts = MAX_ATTEMPTS,
        )
        when (val outcome = sender.send(eventId, json, runAttemptCount)) {
            FallEventSender.Outcome.Success -> {
                Log.i(TAG, "Fall event $eventId delivered")
                Result.success()
            }
            is FallEventSender.Outcome.Retry -> {
                Log.w(TAG, "Fall event $eventId attempt ${runAttemptCount + 1} failed: ${outcome.reason}; retrying")
                Result.retry()
            }
            is FallEventSender.Outcome.Failure -> {
                Log.e(TAG, "Fall event $eventId not delivered: ${outcome.reason}")
                Result.failure(errorData(outcome.reason))
            }
        }
    }

    private fun errorData(reason: String) = workDataOf(KEY_ERROR to reason)

    companion object {
        private const val TAG = "FallEventUpload"
        const val KEY_EVENT_ID = "event_id"
        const val KEY_JSON = "json"
        const val KEY_ERROR = "error"
        const val MAX_ATTEMPTS = 5

        fun uniqueWorkName(eventId: String) = "fall-event-$eventId"

        /** Enqueues delivery once per event id; enqueueing the same id again is a no-op. */
        fun enqueue(context: Context, eventId: String, json: String) {
            val request = OneTimeWorkRequestBuilder<FallEventUploadWorker>()
                .setInputData(workDataOf(KEY_EVENT_ID to eventId, KEY_JSON to json))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                .addTag(TAG)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(uniqueWorkName(eventId), ExistingWorkPolicy.KEEP, request)
        }
    }
}
