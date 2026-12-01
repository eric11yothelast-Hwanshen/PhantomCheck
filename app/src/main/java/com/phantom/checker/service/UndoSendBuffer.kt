package com.phantom.checker.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.phantom.checker.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * #660 防誤觸 5 秒撤回緩衝：
 * - 僅套用於 AutoReply（SMS 自動回覆）與通知一鍵快速回覆兩條路徑；使用者手動輸入直接回覆不入緩衝。
 * - 送出前顯示 5 秒「正在排隊發送（點擊撤回）」帶撤回按鈕通知；期間點擊即取消，逾時自動發送。
 */
object UndoSendBuffer {
    private const val TAG = "UndoSendBuffer"
    const val BUFFER_DELAY_MS = 5_000L
    const val CHANNEL_ID = "phantom_undo_send_buffer"
    const val ACTION_CANCEL_UNDO = "com.phantom.checker.ACTION_CANCEL_UNDO_SEND"
    const val EXTRA_TOKEN = "extra_undo_token"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pendingJobs = ConcurrentHashMap<String, Job>()

    fun enqueue(
        ctx: Context,
        targetLabel: String,
        previewText: String,
        delayMs: Long = BUFFER_DELAY_MS,
        onExecute: suspend () -> Unit
    ): String {
        val appCtx = ctx.applicationContext
        val token = UUID.randomUUID().toString()
        val notifId = NotifIds.undoSend(token.hashCode())
        postCountdownNotification(appCtx, token, notifId, targetLabel, previewText)

        val job = scope.launch {
            try {
                delay(delayMs)
                if (pendingJobs.remove(token) != null) {
                    cancelNotification(appCtx, notifId)
                    onExecute()
                }
            } catch (e: CancellationException) {
                cancelNotification(appCtx, notifId)
                throw e
            } catch (e: Exception) {
                cancelNotification(appCtx, notifId)
                Log.e(TAG, "UndoSendBuffer execute failed token=$token", e)
            }
        }
        pendingJobs[token] = job
        return token
    }

    fun cancel(ctx: Context, token: String): Boolean {
        val appCtx = ctx.applicationContext
        val job = pendingJobs.remove(token)
        cancelNotification(appCtx, NotifIds.undoSend(token.hashCode()))
        if (job != null) {
            job.cancel()
            Log.i(TAG, "Cancelled queued send token=$token")
            return true
        }
        return false
    }

    private fun cancelNotification(ctx: Context, notifId: Int) {
        try {
            ctx.getSystemService(NotificationManager::class.java)?.cancel(notifId)
        } catch (_: Exception) {
        }
    }

    private fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    com.phantom.checker.PhantomApplication.str(R.string.undo_send_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }
    }

    private fun postCountdownNotification(
        ctx: Context,
        token: String,
        notifId: Int,
        targetLabel: String,
        previewText: String
    ) {
        ensureChannel(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val cancelIntent = Intent(ctx, UndoSendReceiver::class.java).apply {
            action = ACTION_CANCEL_UNDO
            putExtra(EXTRA_TOKEN, token)
        }
        val cancelPi = PendingIntent.getBroadcast(
            ctx,
            notifId,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_phantom)
            .setContentTitle(
                com.phantom.checker.PhantomApplication.str(R.string.undo_send_notif_title, targetLabel)
            )
            .setContentText(previewText.take(80))
            .setOngoing(true)
            .setTimeoutAfter(BUFFER_DELAY_MS + 1_000L)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(
                0,
                com.phantom.checker.PhantomApplication.str(R.string.undo_send_cancel_action),
                cancelPi
            )
            .build()
        try {
            nm.notify(notifId, notif)
        } catch (_: SecurityException) {
        }
    }
}

class UndoSendReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != UndoSendBuffer.ACTION_CANCEL_UNDO) return
        val token = intent.getStringExtra(UndoSendBuffer.EXTRA_TOKEN) ?: return
        UndoSendBuffer.cancel(context.applicationContext, token)
    }
}
