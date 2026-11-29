package com.phantom.checker.service

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat
import com.phantom.checker.PhantomApplication
import com.phantom.checker.R
import com.phantom.checker.data.MessageEntity
import com.phantom.checker.data.ScheduledSendEntity
import com.phantom.checker.util.PhantomPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * #634 唯一 SMS 發送出口（不得出現繞過緩衝的第二條路徑）。
 * 只負責「真的把簡訊交給 SmsManager」，回呼與入庫由呼叫端在 onSend 內完成。
 */
object SmsSender {
    fun resolveSmsManager(ctx: Context, subId: Int = -1): SmsManager? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val sm = ctx.getSystemService(SmsManager::class.java)
            if (subId >= 0) sm.createForSubscriptionId(subId) else sm
        } else {
            @Suppress("DEPRECATION")
            if (subId >= 0) SmsManager.getSmsManagerForSubscriptionId(subId) else SmsManager.getDefault()
        }
    } catch (_: Exception) {
        null
    }

    /** 回傳 true 表示已成功呼叫系統送出發送（不保證送達） */
    fun send(ctx: Context, phone: String, body: String, subId: Int = -1): Boolean {
        val manager = resolveSmsManager(ctx, subId) ?: return false
        val parts = manager.divideMessage(body)
        if (parts.isNullOrEmpty()) return false
        return try {
            manager.sendMultipartTextMessage(phone, null, parts, null, null)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * #634 5 秒撤回緩衝（延遲發送，不是召回）。
 *
 * 所有發送入口（AutoReply、通知快速回覆、一鍵發送、對話頁直接發送、排程發送）
 * 一律先進入本佇列；真實發送延後 5 秒執行，期間可撤回（cancel），送出後不可召回。
 * 佇列以 UUID fire id 去重，旋轉或畫面重建不會重複發送；全域開關關閉時直接送出（仍走同一出口）。
 */
object PendingSendQueue {
    const val BUFFER_MS = 5000L

    data class PendingSend(
        val id: String,
        val phone: String,
        val body: String,
        val conversationKey: String,
        val createdAt: Long,
        val fireAt: Long
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private val pending = LinkedHashMap<String, PendingSend>()
    private val jobs = HashMap<String, Job>()
    private val _state = MutableStateFlow<List<PendingSend>>(emptyList())
    val state: StateFlow<List<PendingSend>> = _state

    private fun publishLocked() {
        _state.value = pending.values.sortedBy { it.fireAt }
    }

    /**
     * 排入緩衝。回傳 fire id（全域緩衝關閉時回傳 null 並立即執行）。
     * [onSend] 必須是幂等的一次性發送動作。
     */
    fun enqueue(
        ctx: Context,
        phone: String,
        body: String,
        conversationKey: String = "",
        onSend: suspend () -> Unit
    ): String? {
        val appCtx = ctx.applicationContext
        if (!PhantomPrefs.isSendBufferEnabled(appCtx)) {
            scope.launch { runCatching { onSend() } }
            return null
        }
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val item = PendingSend(id, phone, body, conversationKey, now, now + BUFFER_MS)
        synchronized(lock) {
            pending[id] = item
            publishLocked()
        }
        jobs[id] = scope.launch {
            delay(BUFFER_MS)
            val fire = synchronized(lock) {
                pending.remove(id)?.also { publishLocked() }
            }
            if (fire != null) runCatching { onSend() }
            synchronized(lock) { jobs.remove(id) }
        }
        return id
    }

    /** 撤回：倒數結束前取消，不留下任何殘留 */
    fun cancel(id: String): Boolean {
        val job = synchronized(lock) { jobs.remove(id) }
        job?.cancel()
        val removed = synchronized(lock) { pending.remove(id)?.also { publishLocked() } }
        return removed != null
    }

    fun remainingMs(id: String): Long {
        val item = synchronized(lock) { pending[id] } ?: return 0L
        return (item.fireAt - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    fun pendingFor(conversationKey: String): List<PendingSend> =
        synchronized(lock) { pending.values.filter { it.conversationKey == conversationKey } }
}

/**
 * #634 排程發送：持久化（Room scheduled_sends）＋ AlarmManager 精確觸發（拒絕時降級），
 * 重開機由 BootReceiver 重排。發送前若 proxy session 已被 LRU 逐出，改用通知告知「排程回覆已失效」。
 */
object ScheduledSendScheduler {
    const val ACTION_SCHEDULED_SEND = "com.phantom.checker.ACTION_SCHEDULED_SEND"
    const val EXTRA_SCHEDULED_ID = "extra_scheduled_send_id"
    private const val REQUEST_BASE = 0x33000000
    private const val INVALID_NOTIF_ID = 770401

    private fun requestCode(id: Long): Int = REQUEST_BASE xor (id xor (id ushr 32)).toInt()

    fun ensureSendable(ctx: Context): Boolean {
        if (!PhantomPrefs.isScheduledSendEnabled(ctx)) return false
        return SmsSender.resolveSmsManager(ctx) != null
    }

    suspend fun schedule(ctx: Context, entity: ScheduledSendEntity): Long {
        val appCtx = ctx.applicationContext
        val dao = AppDatabaseHolder.db(appCtx).scheduledSendDao()
        val id = dao.insert(entity)
        val stored = dao.byId(id) ?: entity.copy(id = id)
        setAlarm(appCtx, stored)
        return id
    }

    suspend fun cancel(ctx: Context, id: Long) {
        val appCtx = ctx.applicationContext
        alarmPendingIntent(appCtx, id).let { pi ->
            val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            am?.cancel(pi)
            pi.cancel()
        }
        AppDatabaseHolder.db(appCtx).scheduledSendDao().deleteById(id)
    }

    private fun alarmPendingIntent(ctx: Context, id: Long): PendingIntent {
        val intent = Intent(ctx, ScheduledSendReceiver::class.java).apply {
            action = ACTION_SCHEDULED_SEND
            putExtra(EXTRA_SCHEDULED_ID, id)
        }
        return PendingIntent.getBroadcast(
            ctx,
            requestCode(id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun setAlarm(ctx: Context, entity: ScheduledSendEntity) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = alarmPendingIntent(ctx, entity.id)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (canExact) {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entity.sendAt, pi)
                return
            } catch (_: SecurityException) {
            } catch (_: Exception) {
            }
        }
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entity.sendAt, pi)
        } catch (_: Exception) {
            runCatching { am.set(AlarmManager.RTC_WAKEUP, entity.sendAt, pi) }
        }
    }

    suspend fun rescheduleAll(ctx: Context) {
        val appCtx = ctx.applicationContext
        val dao = AppDatabaseHolder.db(appCtx).scheduledSendDao()
        val now = System.currentTimeMillis()
        runCatching { dao.purgeBefore(now - 7L * 24L * 60L * 60L * 1000L) }
        dao.all().forEach { row ->
            if (row.sendAt > now) setAlarm(appCtx, row) else fire(appCtx, row.id)
        }
    }

    /** 觸發：session 失效則通知，不誤發；成功才刪除資料列 */
    suspend fun fire(ctx: Context, scheduledId: Long) {
        val appCtx = ctx.applicationContext
        val dao = AppDatabaseHolder.db(appCtx).scheduledSendDao()
        val row = dao.byId(scheduledId) ?: return
        if (row.proxySessionKey.isNotBlank()) {
            val session = ReplyProxyManager.getSession(row.proxySessionKey)
            if (session == null) {
                notifySessionExpired(appCtx, row)
                dao.deleteById(scheduledId)
                return
            }
        }
        // #636 / #634 鐵律：排程發送也必須走同一 PendingSendQueue（不得出現繞過緩衝的第二條路徑）
        PendingSendQueue.enqueue(
            ctx = appCtx,
            phone = row.phone,
            body = row.body,
            conversationKey = row.conversationKey
        ) {
            val sent = SmsSender.send(appCtx, row.phone, row.body, row.subId)
            if (sent) {
                recordEcho(appCtx, row)
            } else {
                notifySendFailed(appCtx, row)
            }
        }
        dao.deleteById(scheduledId)
    }

    private suspend fun recordEcho(ctx: Context, row: ScheduledSendEntity) {
        runCatching {
            NotificationCollectorService.recordOwnReplyEcho(
                ctx = ctx,
                packageName = row.packageName,
                conversationKey = row.conversationKey,
                replyText = row.body
            )
            AppDatabaseHolder.db(ctx).messageDao().insert(
                MessageEntity(
                    packageName = row.packageName,
                    appLabel = row.appLabel.ifBlank { row.packageName },
                    sender = PhantomApplication.str(R.string.schedule_sms_me_label),
                    content = row.body,
                    timestamp = System.currentTimeMillis(),
                    riskScore = 0,
                    riskLabel = "",
                    riskReason = "",
                    isRead = true,
                    conversationKey = row.conversationKey,
                    dedupKey = null,
                    isOwn = true
                )
            )
        }
    }

    private fun notifySessionExpired(ctx: Context, row: ScheduledSendEntity) {
        notify(
            ctx,
            PhantomApplication.str(R.string.schedule_sms_expired_title),
            PhantomApplication.str(R.string.schedule_sms_expired_body, row.phone)
        )
    }

    private fun notifySendFailed(ctx: Context, row: ScheduledSendEntity) {
        notify(
            ctx,
            PhantomApplication.str(R.string.schedule_sms_failed_title),
            PhantomApplication.str(R.string.schedule_sms_failed_body, row.phone)
        )
    }

    private fun notify(ctx: Context, title: String, body: String) {
        runCatching {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            ReminderScheduler.ensureChannel(ctx)
            // 點擊回到主頁訊息分頁，讓使用者重寫回覆
            val openIntent = Intent(ctx, com.phantom.checker.ui.MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(DailySummaryPolicy.EXTRA_OPEN_TAB, DailySummaryPolicy.TAB_STATS)
            }
            val pi = PendingIntent.getActivity(
                ctx,
                INVALID_NOTIF_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(ctx, ReminderScheduler.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_phantom)
                .setContentTitle(title)
                .setContentText(body)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            nm.notify(INVALID_NOTIF_ID, notif)
        }
    }
}

class ScheduledSendReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != ScheduledSendScheduler.ACTION_SCHEDULED_SEND) return
        val id = intent.getLongExtra(ScheduledSendScheduler.EXTRA_SCHEDULED_ID, -1L)
        if (id <= 0L) return
        val appCtx = ctx.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ScheduledSendScheduler.fire(appCtx, id)
            } catch (e: Exception) {
                android.util.Log.w("ScheduledSend", "fire failed id=$id", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
