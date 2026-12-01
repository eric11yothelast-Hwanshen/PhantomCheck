package com.phantom.checker.service

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.phantom.checker.R
import com.phantom.checker.data.MessageEntity
import com.phantom.checker.data.ScheduledReplyEntity
import com.phantom.checker.ui.ConversationActivity
import com.phantom.checker.util.PhantomPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * #660 排程回覆管理器（ReplyProxyManager 排程佇列）：
 * - 草稿僅存本機 Room（scheduled_replies），絕不外送任何 AI。
 * - 精確度需求為分鐘級：優先 setExactAndAllowWhileIdle → setAndAllowWhileIdle → set。
 * - 草稿含驗證碼/OTP/銀行類敏感關鍵字時，到點不自動送出，改推二次確認通知。
 * - session 失效時不靜默丟失，通知使用者點擊進入對話頁手動處理。
 */
object ScheduledReplyManager {
    private const val TAG = "ScheduledReply"
    const val CHANNEL_ID = "phantom_scheduled_replies"
    const val ACTION_FIRE = "com.phantom.checker.ACTION_SCHEDULED_REPLY_FIRE"
    const val ACTION_CONFIRM = "com.phantom.checker.ACTION_SCHEDULED_REPLY_CONFIRM"
    const val ACTION_CANCEL = "com.phantom.checker.ACTION_SCHEDULED_REPLY_CANCEL"
    const val EXTRA_REPLY_ID = "extra_scheduled_reply_id"
    private const val REQ_BASE = 66000

    private val SENSITIVE_KEYWORDS = listOf(
        "驗證碼", "OTP", "一次性密碼", "信用卡", "銀行", "帳單", "密碼"
    )

    fun containsSensitiveKeywords(text: String): Boolean =
        SENSITIVE_KEYWORDS.any { kw -> text.contains(kw, ignoreCase = true) }

    /** 預設明早 08:30（使用 java.time，避免 SimpleDateFormat）。 */
    fun defaultNextMorningMillis(zone: ZoneId = ZoneId.systemDefault()): Long {
        val tomorrow = LocalDate.now(zone).plusDays(1)
        return ZonedDateTime.of(tomorrow, LocalTime.of(8, 30), zone).toInstant().toEpochMilli()
    }

    suspend fun scheduleReply(
        ctx: Context,
        packageName: String,
        appLabel: String,
        sender: String,
        conversationKey: String,
        draftText: String,
        sendAt: Long
    ): ScheduledReplyEntity = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val effectiveConvKey = conversationKey.ifBlank { sender }
        val sessionKey = ReplyProxyManager.buildSessionKey(packageName, sender, effectiveConvKey)
        val entity = ScheduledReplyEntity(
            sessionKey = sessionKey,
            packageName = packageName,
            appLabel = appLabel.ifBlank { packageName },
            sender = sender,
            conversationKey = effectiveConvKey,
            draftText = draftText.trim(),
            sendAt = sendAt,
            isSent = false,
            attemptCount = 0,
            status = ScheduledReplyEntity.STATUS_PENDING
        )
        val id = AppDatabaseHolder.db(appCtx).scheduledReplyDao().insert(entity)
        val saved = entity.copy(id = id)
        scheduleAlarm(appCtx, id, sendAt)
        saved
    }

    suspend fun cancelReply(ctx: Context, replyId: Long) = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        cancelAlarm(appCtx, replyId)
        try {
            appCtx.getSystemService(NotificationManager::class.java)?.cancel(NotifIds.scheduledReply(replyId))
        } catch (_: Exception) {
        }
        AppDatabaseHolder.db(appCtx).scheduledReplyDao().deleteById(replyId)
    }

    suspend fun rescheduleAllPending(ctx: Context) = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val now = System.currentTimeMillis()
        val pending = AppDatabaseHolder.db(appCtx).scheduledReplyDao().pending()
        pending.forEach { item ->
            if (item.status == ScheduledReplyEntity.STATUS_PENDING) {
                if (item.sendAt <= now) {
                    executeScheduledReply(appCtx, item.id, userConfirmedSensitive = false)
                } else {
                    scheduleAlarm(appCtx, item.id, item.sendAt)
                }
            }
        }
    }

    suspend fun executeScheduledReply(
        ctx: Context,
        replyId: Long,
        userConfirmedSensitive: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val db = AppDatabaseHolder.db(appCtx)
        val dao = db.scheduledReplyDao()
        val entity = dao.byId(replyId) ?: return@withContext
        if (entity.isSent || entity.status == ScheduledReplyEntity.STATUS_CANCELLED) return@withContext

        // 敏感關鍵字二次確認閘門：未經使用者明確確認絕不自動發送
        if (!userConfirmedSensitive && containsSensitiveKeywords(entity.draftText)) {
            dao.markStatus(replyId, ScheduledReplyEntity.STATUS_NEEDS_CONFIRM, entity.attemptCount)
            postSensitiveConfirmNotification(appCtx, entity)
            return@withContext
        }

        val attempts = entity.attemptCount + 1
        val effectiveConvKey = entity.conversationKey.ifBlank { entity.sender }
        val res = NotificationCollectorService.sendReplyToNotification(
            context = appCtx,
            packageName = entity.packageName,
            sender = entity.sender,
            contentSnippet = "",
            replyText = entity.draftText,
            conversationKey = effectiveConvKey
        )
        when (res) {
            is NotificationCollectorService.Companion.ReplySendResult.Success -> {
                dao.markSent(replyId, attempts)
                db.messageDao().insert(
                    MessageEntity(
                        packageName = entity.packageName,
                        appLabel = entity.appLabel,
                        sender = "我",
                        content = entity.draftText,
                        timestamp = System.currentTimeMillis(),
                        riskScore = 0,
                        riskLabel = "",
                        riskReason = "",
                        isRead = true,
                        conversationKey = effectiveConvKey,
                        dedupKey = null,
                        isOwn = true
                    )
                )
                ReplyProxyManager.appendMessageAndNotify(
                    ctx = appCtx,
                    sessionKey = entity.sessionKey,
                    isSelf = true,
                    text = entity.draftText
                )
                postSentNotification(appCtx, entity)
            }
            is NotificationCollectorService.Companion.ReplySendResult.Unavailable -> {
                Log.w(TAG, "Scheduled reply session expired id=$replyId reason=${res.reason}")
                dao.markStatus(replyId, ScheduledReplyEntity.STATUS_EXPIRED, attempts)
                postSessionExpiredNotification(appCtx, entity)
            }
        }
    }

    private fun scheduleAlarm(ctx: Context, replyId: Long, triggerAtMillis: Long) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildFirePendingIntent(ctx, replyId)
        am.cancel(pi)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (canExact) {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                return
            } catch (_: SecurityException) {
            } catch (_: Exception) {
            }
        }
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        } catch (_: Exception) {
            runCatching { am.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi) }
        }
    }

    private fun cancelAlarm(ctx: Context, replyId: Long) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildFirePendingIntent(ctx, replyId)
        am.cancel(pi)
        pi.cancel()
    }

    private fun buildFirePendingIntent(ctx: Context, replyId: Long): PendingIntent {
        val intent = Intent(ctx, ScheduledReplyReceiver::class.java).apply {
            action = ACTION_FIRE
            putExtra(EXTRA_REPLY_ID, replyId)
        }
        val reqCode = REQ_BASE + Math.floorMod(replyId, 900L).toInt()
        return PendingIntent.getBroadcast(
            ctx,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    com.phantom.checker.PhantomApplication.str(R.string.scheduled_reply_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }
    }

    private fun postSensitiveConfirmNotification(ctx: Context, entity: ScheduledReplyEntity) {
        ensureChannel(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val confirmPi = PendingIntent.getBroadcast(
            ctx,
            REQ_BASE + 1000 + Math.floorMod(entity.id, 400L).toInt(),
            Intent(ctx, ScheduledReplyReceiver::class.java).apply {
                action = ACTION_CONFIRM
                putExtra(EXTRA_REPLY_ID, entity.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelPi = PendingIntent.getBroadcast(
            ctx,
            REQ_BASE + 1500 + Math.floorMod(entity.id, 400L).toInt(),
            Intent(ctx, ScheduledReplyReceiver::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_REPLY_ID, entity.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_phantom)
            .setContentTitle(
                com.phantom.checker.PhantomApplication.str(R.string.scheduled_reply_sensitive_title, entity.sender)
            )
            .setContentText(
                com.phantom.checker.PhantomApplication.str(
                    R.string.scheduled_reply_sensitive_body,
                    entity.draftText.take(60)
                )
            )
            .addAction(0, com.phantom.checker.PhantomApplication.str(R.string.scheduled_reply_confirm_send), confirmPi)
            .addAction(0, com.phantom.checker.PhantomApplication.str(R.string.common_cancel), cancelPi)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(NotifIds.scheduledReply(entity.id), notif)
        } catch (_: SecurityException) {
        }
    }

    private fun postSentNotification(ctx: Context, entity: ScheduledReplyEntity) {
        ensureChannel(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_phantom)
            .setContentTitle(
                com.phantom.checker.PhantomApplication.str(R.string.scheduled_reply_sent_title, entity.sender)
            )
            .setContentText(entity.draftText.take(80))
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(NotifIds.scheduledReply(entity.id), notif)
        } catch (_: SecurityException) {
        }
    }

    private fun postSessionExpiredNotification(ctx: Context, entity: ScheduledReplyEntity) {
        ensureChannel(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val openConvIntent = ConversationActivity.createIntent(
            ctx = ctx,
            packageName = entity.packageName,
            appLabel = entity.appLabel,
            conversationKey = entity.conversationKey.ifBlank { entity.sender }
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            ctx,
            REQ_BASE + 2000 + Math.floorMod(entity.id, 400L).toInt(),
            openConvIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_phantom)
            .setContentTitle(
                com.phantom.checker.PhantomApplication.str(R.string.scheduled_reply_expired_title, entity.sender)
            )
            .setContentText(
                com.phantom.checker.PhantomApplication.str(
                    R.string.scheduled_reply_expired_body,
                    entity.draftText.take(60)
                )
            )
            .setContentIntent(openPi)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(NotifIds.scheduledReply(entity.id), notif)
        } catch (_: SecurityException) {
        }
    }
}

class ScheduledReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appCtx = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ScheduledReplyManager.ACTION_FIRE -> {
                        val id = intent.getLongExtra(ScheduledReplyManager.EXTRA_REPLY_ID, -1L)
                        if (id > 0L) ScheduledReplyManager.executeScheduledReply(appCtx, id, userConfirmedSensitive = false)
                    }
                    ScheduledReplyManager.ACTION_CONFIRM -> {
                        val id = intent.getLongExtra(ScheduledReplyManager.EXTRA_REPLY_ID, -1L)
                        if (id > 0L) ScheduledReplyManager.executeScheduledReply(appCtx, id, userConfirmedSensitive = true)
                    }
                    ScheduledReplyManager.ACTION_CANCEL -> {
                        val id = intent.getLongExtra(ScheduledReplyManager.EXTRA_REPLY_ID, -1L)
                        if (id > 0L) ScheduledReplyManager.cancelReply(appCtx, id)
                    }
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED -> {
                        ScheduledReplyManager.rescheduleAllPending(appCtx)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ScheduledReply", "Receiver error action=${intent.action}", e)
            } finally {
                pending.finish()
            }
        }
    }
}
