package com.phantom.checker.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.OutcomeReceiver
import android.os.ext.SdkExtensions
import androidx.annotation.RequiresApi
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.phantom.checker.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Period
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * #381 / #419 Health Connect 生理數據整合橋接層（androidx.health.connect:connect-client:1.1.0）：
 * 1. 增強不依賴：未安裝 HC（含無 GMS 機型）或未授權時誠實降級，絕不 crash（getOrCreate 必 catch IllegalStateException）。
 * 2. 原始生理數值永不出本機：僅於本機 aggregateGroupByPeriod 一次聚合（單次對話 IPC ≤ 5），採 per-type 權限查詢，已授 3 權限的既有用戶不回退。
 * 3. 無 API key 時讀取與 Stats 趨勢／明細照常運作。
 */
object HealthConnectBridge {

    private const val HC_PROVIDER_PACKAGE = "com.google.android.apps.healthdata"
    private val FMT_MM_DD: DateTimeFormatter = DateTimeFormatter.ofPattern("MM/dd", Locale.US)

    val PERM_READ_SLEEP: String = HealthPermission.getReadPermission(SleepSessionRecord::class)
    val PERM_READ_STEPS: String = HealthPermission.getReadPermission(StepsRecord::class)
    val PERM_READ_HEART_RATE: String = HealthPermission.getReadPermission(HeartRateRecord::class)
    val PERM_READ_DISTANCE: String = HealthPermission.getReadPermission(DistanceRecord::class)
    val PERM_READ_TOTAL_CALORIES: String = HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class)

    /** 既有用戶核心三權限（保持不變以免破壞已授三權限者之行為） */
    val REQUIRED_READ_PERMISSIONS: Set<String> = setOf(
        PERM_READ_SLEEP,
        PERM_READ_STEPS,
        PERM_READ_HEART_RATE
    )

    /** #419 擴充權限（距離、總消耗熱量），採 per-type 漸進式授權 */
    val OPTIONAL_READ_PERMISSIONS: Set<String> = setOf(
        PERM_READ_DISTANCE,
        PERM_READ_TOTAL_CALORIES
    )

    /** 完整 5 項讀取權限（供權限中心請求使用） */
    val ALL_READ_PERMISSIONS: Set<String> = REQUIRED_READ_PERMISSIONS + OPTIONAL_READ_PERMISSIONS

    data class HealthPermissionStatus(
        val sleep: Boolean = false,
        val steps: Boolean = false,
        val heartRate: Boolean = false,
        val distance: Boolean = false,
        val calories: Boolean = false
    ) {
        val anyGranted: Boolean get() = sleep || steps || heartRate || distance || calories
        val allCoreGranted: Boolean get() = sleep && steps && heartRate
        val allGranted: Boolean get() = sleep && steps && heartRate && distance && calories
        val grantedCount: Int get() = listOf(sleep, steps, heartRate, distance, calories).count { it }
    }

    enum class SdkAvailability {
        AVAILABLE,
        PROVIDER_UPDATE_REQUIRED,
        UNAVAILABLE
    }

    data class DailyHealthPoint(
        val dayLabel: String, // MM/dd
        val sleepHours: Float,
        val steps: Long,
        val avgHeartRateBpm: Long,
        val distanceMeters: Double = 0.0,
        val caloriesKcal: Double = 0.0,
        val multiSourceWarning: Boolean = false
    )

    data class HealthDataSourceOption(
        val key: String,
        val label: String,
        val isOnDevice: Boolean = false
    )

    data class MorningHealthSnapshot(
        val lastNightSleepHours: Float,
        val yesterdaySteps: Long,
        val yesterdayAvgHeartRate: Long,
        val baseline7dAvgHeartRate: Long
    )

    fun checkAvailability(ctx: Context): SdkAvailability {
        return try {
            when (HealthConnectClient.getSdkStatus(ctx.applicationContext, HC_PROVIDER_PACKAGE)) {
                HealthConnectClient.SDK_AVAILABLE -> SdkAvailability.AVAILABLE
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> SdkAvailability.PROVIDER_UPDATE_REQUIRED
                else -> SdkAvailability.UNAVAILABLE
            }
        } catch (_: Exception) {
            SdkAvailability.UNAVAILABLE
        } catch (_: LinkageError) {
            SdkAvailability.UNAVAILABLE
        }
    }

    /** 安全取得 HealthConnectClient：明確捕捉 IllegalStateException 與未裝 HC 之無 GMS ROM 例外 */
    fun getClientSafely(ctx: Context): HealthConnectClient? {
        if (checkAvailability(ctx) != SdkAvailability.AVAILABLE) return null
        return try {
            HealthConnectClient.getOrCreate(ctx.applicationContext)
        } catch (_: IllegalStateException) {
            null
        } catch (_: Exception) {
            null
        } catch (_: LinkageError) {
            null
        }
    }

    /** 取得 5 項健康讀取權限的 per-type 授權狀態 */
    suspend fun getPermissionStatus(ctx: Context): HealthPermissionStatus = withContext(Dispatchers.IO) {
        val client = getClientSafely(ctx) ?: return@withContext HealthPermissionStatus()
        try {
            val granted = client.permissionController.getGrantedPermissions()
            HealthPermissionStatus(
                sleep = PERM_READ_SLEEP in granted,
                steps = PERM_READ_STEPS in granted,
                heartRate = PERM_READ_HEART_RATE in granted,
                distance = PERM_READ_DISTANCE in granted,
                calories = PERM_READ_TOTAL_CALORIES in granted
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            HealthPermissionStatus()
        }
    }

    suspend fun hasAnyReadPermission(ctx: Context): Boolean = getPermissionStatus(ctx).anyGranted

    /** 核心三權限檢查（保留原簽名與語意，不強制要求新權限，避免破壞既有用戶） */
    suspend fun hasAllReadPermissions(ctx: Context): Boolean = getPermissionStatus(ctx).allCoreGranted

    /** 誠實引導 Intent：Android 14+ 開啟系統 Health Connect 設定；Android 13 導向安裝頁 */
    fun buildInstallOrSettingsIntent(ctx: Context): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val sysIntent = Intent("android.health.connect.action.HEALTH_HOME_SETTINGS").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (sysIntent.resolveActivity(ctx.packageManager) != null) return sysIntent
        }
        val playIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://details?id=$HC_PROVIDER_PACKAGE")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (playIntent.resolveActivity(ctx.packageManager) != null) return playIntent
        return Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=$HC_PROVIDER_PACKAGE")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * #687 取得手機內建計步感測器之動態 SPN（Android 14+ 且 SDK Extension ≥ 22；絕不 hardcode SPN）。
     * 舊版系統或無 GMS / 無 HealthConnectManager 機型誠實降級回傳 null。
     */
    suspend fun getCurrentDeviceDataSourcePackage(ctx: Context): String? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return@withContext null
        val extVersion = runCatching {
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        }.getOrDefault(0)
        if (extVersion < 22) return@withContext null
        try {
            queryCurrentDeviceDataSourceApi34(ctx.applicationContext)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } catch (_: LinkageError) {
            null
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun queryCurrentDeviceDataSourceApi34(appCtx: Context): String? {
        val manager = appCtx.getSystemService(android.health.connect.HealthConnectManager::class.java)
            ?: return null
        return suspendCancellableCoroutine { cont ->
            try {
                manager.getCurrentDeviceDataSource(
                    appCtx.mainExecutor,
                    object : OutcomeReceiver<android.health.connect.DeviceDataSource, android.health.connect.HealthConnectException> {
                        override fun onResult(result: android.health.connect.DeviceDataSource) {
                            if (cont.isActive) {
                                cont.resume(result.deviceDataOrigin.packageName.takeIf { it.isNotBlank() })
                            }
                        }

                        override fun onError(error: android.health.connect.HealthConnectException) {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                )
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(null)
            } catch (_: LinkageError) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    /** #687 依使用者偏好解析 Health Connect dataOriginFilter（空集合代表自動模式） */
    suspend fun resolveDataOriginFilter(ctx: Context): Set<DataOrigin> = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val preferred = PhantomPrefs.getHealthPreferredSource(appCtx).trim()
        when (preferred) {
            PhantomPrefs.HEALTH_SOURCE_AUTO -> emptySet()
            PhantomPrefs.HEALTH_SOURCE_ON_DEVICE -> buildSet {
                add(DataOrigin("android"))
                getCurrentDeviceDataSourcePackage(appCtx)?.let { add(DataOrigin(it)) }
            }
            else -> setOf(DataOrigin(preferred))
        }
    }

    /** #687 顯示目前選擇的健康數據來源名稱（供洞察頁總結卡／權限中心／health_query 報表共用） */
    fun formatSourceDisplayName(ctx: Context): String {
        val appCtx = ctx.applicationContext
        val preferred = PhantomPrefs.getHealthPreferredSource(appCtx).trim()
        return when (preferred) {
            PhantomPrefs.HEALTH_SOURCE_AUTO -> ctx.getString(R.string.health_source_auto_short)
            PhantomPrefs.HEALTH_SOURCE_ON_DEVICE -> ctx.getString(R.string.health_source_on_device)
            else -> {
                val savedLabel = PhantomPrefs.getHealthPreferredSourceLabel(appCtx).trim()
                if (savedLabel.isNotEmpty()) savedLabel else resolvePackageLabel(appCtx, preferred)
            }
        }
    }

    private fun resolvePackageLabel(appCtx: Context, pkg: String): String {
        return runCatching {
            val pm = appCtx.packageManager
            val ai = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(ai).toString().takeIf { it.isNotBlank() } ?: pkg
        }.getOrDefault(pkg)
    }

    /**
     * #687 探索近 30 日實際有寫入健康指標的 DataOrigin 清單（僅在使用者開啟「健康數據來源」選擇器時呼叫，不佔常規對話 IPC）。
     */
    suspend fun discoverDataSources(ctx: Context): List<HealthDataSourceOption> = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val client = getClientSafely(appCtx) ?: return@withContext emptyList()
        val perm = getPermissionStatus(appCtx)
        if (!perm.anyGranted) return@withContext emptyList()

        val now = Instant.now()
        val since30d = now.minusSeconds(30L * 24L * 60L * 60L)
        val range = TimeRangeFilter.between(since30d, now)
        val discoveredPkgs = LinkedHashSet<String>()

        suspend fun <T : androidx.health.connect.client.records.Record> sampleType(clazz: kotlin.reflect.KClass<T>) {
            try {
                val resp = client.readRecords(
                    ReadRecordsRequest(
                        recordType = clazz,
                        timeRangeFilter = range,
                        pageSize = 50
                    )
                )
                resp.records.forEach { rec ->
                    val pkg = rec.metadata.dataOrigin.packageName
                    if (pkg.isNotBlank()) discoveredPkgs.add(pkg)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }

        if (perm.steps) sampleType(StepsRecord::class)
        if (perm.sleep) sampleType(SleepSessionRecord::class)
        if (perm.heartRate) sampleType(HeartRateRecord::class)
        if (perm.distance) sampleType(DistanceRecord::class)
        if (perm.calories) sampleType(TotalCaloriesBurnedRecord::class)

        val currentDeviceSpn = getCurrentDeviceDataSourcePackage(appCtx)
        val hasOnDevice = discoveredPkgs.any { it == "android" || (currentDeviceSpn != null && it == currentDeviceSpn) }
        val options = mutableListOf<HealthDataSourceOption>()
        if (hasOnDevice) {
            options.add(
                HealthDataSourceOption(
                    key = PhantomPrefs.HEALTH_SOURCE_ON_DEVICE,
                    label = ctx.getString(R.string.health_source_on_device),
                    isOnDevice = true
                )
            )
        }
        discoveredPkgs
            .filterNot { it == "android" || (currentDeviceSpn != null && it == currentDeviceSpn) }
            .forEach { pkg ->
                options.add(
                    HealthDataSourceOption(
                        key = pkg,
                        label = resolvePackageLabel(appCtx, pkg),
                        isOnDevice = false
                    )
                )
            }
        options.sortedWith(compareBy<HealthDataSourceOption> { it.isOnDevice }.thenBy { it.label.lowercase(Locale.getDefault()) })
    }

    /** 本機聚合近 7 日健康數據（per-type 查詢：僅查詢已授權型別，未授權型別維持 0；自動套用偏好來源過濾） */
    suspend fun readLast7DaysTrend(
        ctx: Context,
        precheckedPerm: HealthPermissionStatus? = null,
        dataOriginFilter: Set<DataOrigin>? = null
    ): List<DailyHealthPoint> = readRecentDaysTrend(
        ctx = ctx,
        days = 7,
        precheckedPerm = precheckedPerm,
        dataOriginFilter = dataOriginFilter
    )

    /**
     * 本機聚合近 N 日健康數據（支援 1..30 日）：
     * 以 aggregateGroupByPeriod(Period.ofDays(1)) 一次聚合全部已授權指標（日間 4 指標 1 次 IPC + 跨午夜睡眠 1 次 IPC），
     * 連同權限查詢整次對話總 IPC ≤ 3（遠低於舊版 30 天 150 次 IPC）。
     * #687：支援 dataOriginFilter（未顯式傳入時自動讀取 PhantomPrefs 偏好來源，確保所有入口單一資料路徑）。
     */
    suspend fun readRecentDaysTrend(
        ctx: Context,
        days: Int = 7,
        precheckedPerm: HealthPermissionStatus? = null,
        dataOriginFilter: Set<DataOrigin>? = null
    ): List<DailyHealthPoint> = withContext(Dispatchers.IO) {
        val client = getClientSafely(ctx) ?: return@withContext emptyList()
        val perm = precheckedPerm ?: getPermissionStatus(ctx)
        if (!perm.anyGranted) return@withContext emptyList()
        val effectiveFilter = dataOriginFilter ?: resolveDataOriginFilter(ctx)

        val clampedDays = days.coerceIn(1, 30)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val firstDay = today.minusDays((clampedDays - 1).toLong())
        val labelFmt = FMT_MM_DD

        val stepsByDate = HashMap<LocalDate, Long>()
        val hrByDate = HashMap<LocalDate, Long>()
        val distByDate = HashMap<LocalDate, Double>()
        val calByDate = HashMap<LocalDate, Double>()
        val sleepByDate = HashMap<LocalDate, Float>()
        val multiSourceByDate = HashMap<LocalDate, Boolean>()

        // 1. 一次 aggregateGroupByPeriod(Period.ofDays(1)) 聚合步數／心率／距離／熱量（1 次 IPC）
        val dailyMetrics = buildSet<AggregateMetric<*>> {
            if (perm.steps) add(StepsRecord.COUNT_TOTAL)
            if (perm.heartRate) add(HeartRateRecord.BPM_AVG)
            if (perm.distance) add(DistanceRecord.DISTANCE_TOTAL)
            if (perm.calories) add(TotalCaloriesBurnedRecord.ENERGY_TOTAL)
        }
        if (dailyMetrics.isNotEmpty()) {
            try {
                val dailyBuckets = client.aggregateGroupByPeriod(
                    AggregateGroupByPeriodRequest(
                        metrics = dailyMetrics,
                        timeRangeFilter = TimeRangeFilter.between(
                            firstDay.atStartOfDay(),
                            today.plusDays(1).atStartOfDay()
                        ),
                        timeRangeSlicer = Period.ofDays(1),
                        dataOriginFilter = effectiveFilter
                    )
                )
                for (bucket in dailyBuckets) {
                    val bucketDate = bucket.startTime.toLocalDate()
                    if (perm.steps) {
                        bucket.result[StepsRecord.COUNT_TOTAL]?.let { stepsByDate[bucketDate] = it }
                    }
                    if (perm.heartRate) {
                        bucket.result[HeartRateRecord.BPM_AVG]?.let { hrByDate[bucketDate] = it }
                    }
                    if (perm.distance) {
                        bucket.result[DistanceRecord.DISTANCE_TOTAL]?.inMeters?.let { distByDate[bucketDate] = it }
                    }
                    if (perm.calories) {
                        bucket.result[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories?.let { calByDate[bucketDate] = it }
                    }
                    if (effectiveFilter.isEmpty() && bucket.result.dataOrigins.size > 1) {
                        multiSourceByDate[bucketDate] = true
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }

        // 2. 一次 aggregateGroupByPeriod(Period.ofDays(1)) 聚合跨午夜睡眠（前晚 18:00 至當日 18:00，1 次 IPC）
        if (perm.sleep) {
            try {
                val sleepBuckets = client.aggregateGroupByPeriod(
                    AggregateGroupByPeriodRequest(
                        metrics = setOf(SleepSessionRecord.SLEEP_DURATION_TOTAL),
                        timeRangeFilter = TimeRangeFilter.between(
                            firstDay.minusDays(1).atTime(LocalTime.of(18, 0)),
                            today.atTime(LocalTime.of(18, 0))
                        ),
                        timeRangeSlicer = Period.ofDays(1),
                        dataOriginFilter = effectiveFilter
                    )
                )
                for (bucket in sleepBuckets) {
                    val bucketDate = bucket.endTime.toLocalDate()
                    val dur = bucket.result[SleepSessionRecord.SLEEP_DURATION_TOTAL]
                    if (dur != null) {
                        sleepByDate[bucketDate] = dur.toMinutes() / 60f
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }

        val out = ArrayList<DailyHealthPoint>(clampedDays)
        for (offset in (clampedDays - 1).toLong() downTo 0L) {
            val day = today.minusDays(offset)
            out.add(
                DailyHealthPoint(
                    dayLabel = day.format(labelFmt),
                    sleepHours = sleepByDate[day] ?: 0f,
                    steps = stepsByDate[day] ?: 0L,
                    avgHeartRateBpm = hrByDate[day] ?: 0L,
                    distanceMeters = distByDate[day] ?: 0.0,
                    caloriesKcal = calByDate[day] ?: 0.0,
                    multiSourceWarning = multiSourceByDate[day] == true
                )
            )
        }
        out
    }

    /** 格式化距離（自動切換 m / km） */
    fun formatDistance(meters: Double): String {
        if (meters <= 0.0) return "—"
        return if (meters >= 1000.0) {
            String.format(Locale.US, "%.2f km", meters / 1000.0)
        } else {
            "${meters.toLong()} m"
        }
    }

    /** #419 / #687 零 token 純本機 health_query 確定性回覆卡（含來源模式、每日明細小表、多來源提示與未授權型別提示） */
    suspend fun buildHealthQueryReport(ctx: Context, days: Int = 7): String = withContext(Dispatchers.IO) {
        val clampedDays = days.coerceIn(1, 30)
        when (checkAvailability(ctx)) {
            SdkAvailability.UNAVAILABLE ->
                return@withContext "❤️ 查不到健康數據：此裝置未安裝或未支援 Health Connect，無法讀取生理紀錄（可至「權限中心」查看說明）。"
            SdkAvailability.PROVIDER_UPDATE_REQUIRED ->
                return@withContext "❤️ 查不到健康數據：Health Connect 需要安裝或更新，請至「權限中心」點擊安裝／更新後再試。"
            SdkAvailability.AVAILABLE -> Unit
        }
        val perm = getPermissionStatus(ctx)
        if (!perm.anyGranted) {
            return@withContext "❤️ 查不到健康數據：尚未授權任何 Health Connect 讀取權限，請前往「權限中心」開啟 Health Connect 授權。"
        }
        val trend = readRecentDaysTrend(ctx, clampedDays, precheckedPerm = perm)
        val hasAnyData = trend.any {
            it.sleepHours > 0f || it.steps > 0L || it.avgHeartRateBpm > 0L || it.distanceMeters > 0.0 || it.caloriesKcal > 0.0
        }
        val isAutoMode = PhantomPrefs.getHealthPreferredSource(ctx).isBlank()
        val sourceLabel = formatSourceDisplayName(ctx)
        val hasMultiSource = isAutoMode && trend.any { it.multiSourceWarning }
        val missingTypes = buildList {
            if (!perm.sleep) add("睡眠")
            if (!perm.steps) add("步數")
            if (!perm.heartRate) add("心率")
            if (!perm.distance) add("距離")
            if (!perm.calories) add("熱量")
        }
        buildString {
            appendLine("❤️ **Health Connect 近 $clampedDays 日健康明細（本機聚合，零額度）**")
            appendLine("來源：$sourceLabel")
            if (!hasAnyData) {
                appendLine("近 $clampedDays 日查無已同步的健康紀錄。")
            } else {
                appendLine()
                appendLine("| 日期 | 睡眠 | 步數 | 均心率 | 距離 | 熱量 |")
                appendLine("| --- | --- | --- | --- | --- | --- |")
                trend.forEach { pt ->
                    val sleepStr = if (!perm.sleep) "—" else if (pt.sleepHours > 0f) String.format(Locale.US, "%.1fh", pt.sleepHours) else "—"
                    val stepsStr = if (!perm.steps) "—" else if (pt.steps > 0L) String.format(Locale.US, "%,d", pt.steps) else "—"
                    val hrStr = if (!perm.heartRate) "—" else if (pt.avgHeartRateBpm > 0L) "${pt.avgHeartRateBpm}" else "—"
                    val distStr = if (!perm.distance) "—" else formatDistance(pt.distanceMeters)
                    val calStr = if (!perm.calories) "—" else if (pt.caloriesKcal > 0.0) "${pt.caloriesKcal.toLong()} kcal" else "—"
                    appendLine("| ${pt.dayLabel} | $sleepStr | $stepsStr | $hrStr | $distStr | $calStr |")
                }
            }
            if (hasMultiSource) {
                appendLine()
                appendLine("ℹ️ 偵測到多個健康來源：自動模式下熱量與心率可能為多來源相加，建議至「權限中心 → 健康數據來源」指定單一偏好來源。")
            }
            if (missingTypes.isNotEmpty()) {
                appendLine()
                appendLine("ℹ️ 尚未授權型別（顯示「—」）：${missingTypes.joinToString("、")}；可至「權限中心」補授權。")
            }
        }.trim()
    }

    /** 由已取得的近 7 日趨勢直接計算晨間簡報快照（零額外 IPC） */
    fun computeMorningSnapshotFromTrend(trend: List<DailyHealthPoint>): MorningHealthSnapshot? {
        if (trend.isEmpty()) return null
        val todayPoint = trend.lastOrNull() ?: return null
        val yesterdayPoint = trend.getOrNull(trend.size - 2) ?: todayPoint
        val hrSamples = trend.mapNotNull { it.avgHeartRateBpm.takeIf { bpm -> bpm > 0L } }
        val baselineHr = if (hrSamples.size >= 3) hrSamples.average().toLong() else 0L
        return MorningHealthSnapshot(
            lastNightSleepHours = todayPoint.sleepHours,
            yesterdaySteps = yesterdayPoint.steps,
            yesterdayAvgHeartRate = yesterdayPoint.avgHeartRateBpm,
            baseline7dAvgHeartRate = baselineHr
        )
    }

    /** 晨間簡報用本機聚合快照（前一晚睡眠＋昨日步數與心率＋7 日基準心率） */
    suspend fun readMorningSnapshot(ctx: Context): MorningHealthSnapshot? = withContext(Dispatchers.IO) {
        computeMorningSnapshotFromTrend(readLast7DaysTrend(ctx))
    }

    /**
     * #381 查表式規則引擎（固定規則驅動，AI 不可自創建議；無命中回傳 null 寧缺勿濫；
     * 嚴格遵守紅線：輸出僅為規則結論一句話，絕不外送原始數值）。
     */
    fun evaluateLookupRule(
        snapshot: MorningHealthSnapshot,
        hasEarlyEventBefore9Am: Boolean
    ): String? {
        return when {
            snapshot.lastNightSleepHours in 0.1f..5.95f && hasEarlyEventBefore9Am ->
                "昨晚睡眠偏短且今早九點前有排定行程，建議今晚提早 30 分鐘就寢，並為早間行程預留緩衝。"
            snapshot.lastNightSleepHours in 0.1f..5.95f ->
                "昨晚睡眠時數偏短，建議今天中午安排短暫休息以維持專注力。"
            snapshot.yesterdayAvgHeartRate > 0L &&
                snapshot.baseline7dAvgHeartRate > 0L &&
                (snapshot.yesterdayAvgHeartRate - snapshot.baseline7dAvgHeartRate) >= 12L ->
                "近期靜止／平均心率較七日基準明顯偏高，建議今日放緩步調並多補充水分。"
            snapshot.yesterdaySteps in 1L..2999L ->
                "昨日活動量偏低，今日可趁空檔起身伸展或散步 10–15 分鐘。"
            snapshot.yesterdaySteps >= 10_000L ->
                "昨日達成萬步目標，保持相當不錯的日常活動節奏！"
            else -> null
        }
    }
}
