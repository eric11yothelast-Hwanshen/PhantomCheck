package com.phantom.checker.service

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.phantom.checker.data.MessageEntity
import com.phantom.checker.util.CoachSyncStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object CoachSyncScheduler {
    private const val UNIQUE_WORK = "communication_coach_notification_sync"

    fun enqueue(context: Context) {
        val request = OneTimeWorkRequestBuilder<CoachSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            UNIQUE_WORK,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }

    fun stop(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK)
    }
}

class CoachSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!CoachSyncStore.isEnabled(applicationContext)) return Result.success()
        val baseUrl = CoachSyncStore.baseUrl(applicationContext).trimEnd('/')
        val token = CoachSyncStore.accessToken(applicationContext)
        if (baseUrl.isBlank() || token.isBlank()) return Result.failure()

        return try {
            val db = AppDatabaseHolder.db(applicationContext)
            val dao = db.messageDao()
            var cursor = CoachSyncStore.cursor(applicationContext)
            val selected = CoachSyncStore.selectedSources(applicationContext)
            repeat(100) {
                if (!CoachSyncStore.isEnabled(applicationContext)) return Result.success()
                val batch = dao.afterIdCursor(cursor, 100)
                if (batch.isEmpty()) return Result.success()
                val permitted = batch.filter { message ->
                    CoachSyncStore.sourceKey(message.packageName, message.conversationKey) in selected
                }
                if (permitted.isNotEmpty()) {
                    if (!CoachSyncStore.isEnabled(applicationContext)) return Result.success()
                    CoachSyncNetwork.sendBatch(baseUrl, token, permitted)
                }
                cursor = batch.last().id
                CoachSyncStore.setCursor(applicationContext, cursor)
                if (batch.size < 100) return Result.success()
            }
            CoachSyncScheduler.enqueue(applicationContext)
            Result.success()
        } catch (error: CoachSyncHttpException) {
            if (error.statusCode == 401 || error.statusCode == 403) {
                CoachSyncStore.setEnabled(applicationContext, false)
                Result.failure()
            } else {
                Result.retry()
            }
        } catch (_: java.io.IOException) {
            Result.retry()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

object CoachSyncNetwork {
    suspend fun pair(baseUrl: String, code: String, deviceName: String): String = withContext(Dispatchers.IO) {
        val response = request(
            "$baseUrl/api/device/pair",
            "POST",
            JSONObject().put("code", code).put("device_name", deviceName).toString()
        )
        response.optString("access_token").takeIf { it.isNotBlank() }
            ?: throw java.io.IOException("Pairing response did not contain a token")
    }

    suspend fun sendBatch(baseUrl: String, token: String, messages: List<MessageEntity>) = withContext(Dispatchers.IO) {
        val rows = JSONArray()
        messages.forEach { message ->
            rows.put(
                JSONObject()
                    .put("package_name", message.packageName.take(200))
                    .put("app_label", message.appLabel.take(200))
                    .put("sender", message.sender.take(300))
                    .put("conversation_key", message.conversationKey.take(300))
                    .put("content", message.content.take(10_000))
                    .put("timestamp_ms", message.timestamp)
                    .put("source_id", "${message.packageName}:${message.id}:${message.timestamp}".take(300))
                    .put("is_own", message.isOwn)
            )
        }
        request("$baseUrl/api/device/ingest", "POST", JSONObject().put("messages", rows).toString(), token)
    }

    suspend fun unpair(baseUrl: String, token: String) = withContext(Dispatchers.IO) {
        request("$baseUrl/api/device/unpair", "POST", "{}", token)
    }

    private fun request(endpoint: String, method: String, body: String, bearer: String? = null): JSONObject {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (!bearer.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $bearer")
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw CoachSyncHttpException(status)
            return if (responseText.isBlank()) JSONObject() else JSONObject(responseText)
        } finally {
            connection.disconnect()
        }
    }
}

class CoachSyncHttpException(val statusCode: Int) : java.io.IOException("Communication coach returned HTTP $statusCode")
