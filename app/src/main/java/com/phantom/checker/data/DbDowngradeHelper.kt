package com.phantom.checker.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.util.Log

/**
 * #651 / #654 v5.6.3+：v6.0.0 整批回退後遺留的 Room schema 降級修復（28 → 25，保留資料）。
 *
 * 背景：v6.0.0 把 Room schema 由 25 一路升到 28，相對 5.x 的完整增量共三段：
 * - 25 → 26：`task_template` 新增 `fireAtMillis`、`networkEnabled`、`customPrompt`；
 * - 26 → 27：新增 `scheduled_sends` 表（含索引）；
 * - 27 → 28：#641 排程錨定日，`task_template` 再新增 `anchorWeekday`、`anchorMonthDay`。
 *
 * #648 回退把程式碼拉回 5.x（version = 25），但曾安裝 v6.0.0 的裝置 DB 檔 `user_version`
 * 仍停在 27／28；5.x Room 開啟時版本較新＋identity 不符 → 啟動即拋 IllegalStateException
 * （每次啟動必閃退）。#651 只處理到 27，實際發佈的 v6.0.0（commit 846d260）是 28，
 * 因此 #654 把降級範圍放寬到 28。
 *
 * 本物件在 Room 首次開啟前（[com.phantom.checker.PhantomApplication.onCreate]）以 framework
 * SQLite 直接開同一個 DB 檔，把 v6 多出來的結構逆推移除並把 `user_version` 降回 25，
 * 讓 5.x Room 重新寫入自己的 identity，使用者訊息／記事／待辦資料全數保留。
 *
 * 嚴格禁止使用 `fallbackToDestructiveMigrationOnDowngrade()`（那會清空使用者資料）。
 */
object DbDowngradeHelper {
    private const val TAG = "DbDowngrade"

    /** Room 目前（5.x）schema 版本。 */
    const val TARGET_VERSION = 25

    /**
     * 已知 v6.0.0 升上去的最高版本（#654 起為 28）；超過此值的版本不屬於本次修復範圍，維持原樣不動。
     */
    private const val HIGHEST_UPGRADED_VERSION = 28

    /**
     * v6.0.0 於 `task_template` 新增、5.x 不存在的五個欄位（降級時移除）：
     * `fireAtMillis`／`networkEnabled`／`customPrompt`（25 → 26），
     * 以及 #641 排程錨定日新增的 `anchorWeekday`／`anchorMonthDay`（27 → 28，#654 補上）。
     */
    private val TASK_TEMPLATE_V6_COLUMNS = listOf(
        "fireAtMillis",
        "networkEnabled",
        "customPrompt",
        "anchorWeekday",
        "anchorMonthDay"
    )

    /** 5.x `task_template` 既有欄位（重建表時只複製兩邊都存在的欄位）。 */
    private val TASK_TEMPLATE_V25_COLUMNS = listOf(
        "id",
        "name",
        "isEnabled",
        "triggerType",
        "triggerTime",
        "intervalMinutes",
        "queryKey",
        "polishEnabled",
        "deliverTo",
        "createdAt",
        "lastRunAt"
    )

    /** 5.x `task_template` 的 Room 生成 DDL（與 MIGRATION_20_21 完全一致）。 */
    private const val CREATE_TASK_TEMPLATE_V25_REBUILD = """
        CREATE TABLE IF NOT EXISTS `task_template_v25_rebuild` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `name` TEXT NOT NULL,
            `isEnabled` INTEGER NOT NULL,
            `triggerType` TEXT NOT NULL,
            `triggerTime` TEXT NOT NULL,
            `intervalMinutes` INTEGER NOT NULL,
            `queryKey` TEXT NOT NULL,
            `polishEnabled` INTEGER NOT NULL,
            `deliverTo` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `lastRunAt` INTEGER NOT NULL
        )
    """

    /** 5.x `task_template` 宣告的複合索引（重建表後必須補回，否則 Room 驗證會失敗）。 */
    private const val CREATE_TASK_TEMPLATE_V25_INDEX =
        "CREATE INDEX IF NOT EXISTS `index_task_template_isEnabled_triggerType` " +
            "ON `task_template` (`isEnabled`, `triggerType`)"

    /**
     * 在 Room 首次開啟 DB 前呼叫（同步、成本僅一次檔案開啟＋PRAGMA 讀取）。
     *
     * 流程：DB 檔不存在／為空 → 直接放行；`user_version` ≤ 25 → 放行；26～28 → 執行降級腳本；
     * 其他值 → 跳過不動。全流程 try/catch，任何失敗只記錄診斷日誌、不讓 App 崩潰。
     *
     * @param context 任意 Context（內部取 applicationContext）
     * @param dbName Room 使用的資料庫檔名
     */
    fun ensureRoomSchemaDowngrade(context: Context, dbName: String = "phantomcheck.db") {
        val dbFile = try {
            context.applicationContext.getDatabasePath(dbName)
        } catch (t: Throwable) {
            Log.e(TAG, "取得資料庫路徑失敗，跳過降級檢查", t)
            return
        }
        if (!dbFile.exists() || dbFile.length() == 0L) return

        try {
            // 以 READ_WRITE 開啟「既有」檔案：不帶 CREATE_IF_NECESSARY，避免憑空建出新 DB。
            SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READWRITE
            ).use { db ->
                val current = readUserVersion(db)
                when {
                    current <= TARGET_VERSION -> Unit // 已是（或低於）5.x 版本，不動
                    current > HIGHEST_UPGRADED_VERSION -> Log.w(
                        TAG,
                        "資料庫版本 $current 超出 #651/#654 降級修復範圍（> $HIGHEST_UPGRADED_VERSION），維持原樣"
                    )
                    !isLegacyRolledBackV6Schema(db) -> Unit // #659/#660 新版 v26/v27 schema，維持原樣
                    else -> {
                        downgrade(db)
                        Log.i(TAG, "Room 資料庫已由 $current 降級至 $TARGET_VERSION（#651/#654，資料保留）")
                    }
                }
            }
        } catch (t: Throwable) {
            // #651 需求 4：降級失敗不得崩潰，放行原樣開啟並留下日誌供診斷。
            Log.e(TAG, "Room 資料庫降級失敗（放行原樣開啟）", t)
        }
    }

    /** 僅當資料庫仍含舊回退版 v6.0.0 殘留結構（task_template v6 欄或 scheduled_sends 表）且尚未建立新版表時才降級。 */
    private fun isLegacyRolledBackV6Schema(db: SQLiteDatabase): Boolean {
        val hasScheduledActions = tableExists(db, "scheduled_actions")
        val hasScheduledReplies = tableExists(db, "scheduled_replies")
        if (hasScheduledActions || hasScheduledReplies) return false
        val hasLegacyTable = tableExists(db, "scheduled_sends")
        val taskCols = tableColumns(db, "task_template")
        val hasLegacyCols = TASK_TEMPLATE_V6_COLUMNS.any { it in taskCols }
        return hasLegacyTable || hasLegacyCols
    }

    private fun tableExists(db: SQLiteDatabase, tableName: String): Boolean =
        db.rawQuery(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name=? LIMIT 1",
            arrayOf(tableName)
        ).use { it.moveToFirst() }

    private fun readUserVersion(db: SQLiteDatabase): Int =
        db.rawQuery("PRAGMA user_version", null).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }

    /** 依 #651 需求 3 於單一 transaction 內執行降級腳本（冪等：重跑不會壞）。 */
    private fun downgrade(db: SQLiteDatabase) {
        db.beginTransaction()
        try {
            // 26 → 27 的純新增表／索引：先砍索引再砍表，兩個方向都安全。
            db.execSQL("DROP INDEX IF EXISTS `index_scheduled_sends_sendAt`")
            db.execSQL("DROP TABLE IF EXISTS `scheduled_sends`")

            // 25 → 26 的 `task_template` 三欄：優先 ALTER TABLE DROP COLUMN，不支援則重建表。
            val columns = tableColumns(db, "task_template")
            if (columns.isNotEmpty() && TASK_TEMPLATE_V6_COLUMNS.any { it in columns }) {
                if (!dropColumnsByAlterTable(db)) {
                    rebuildTaskTemplateV25(db)
                }
            }

            db.execSQL("PRAGMA user_version = $TARGET_VERSION")

            // 清掉 Room identity，讓 5.x Room 重寫自己的 v25 identity。
            // 注意：Room 2.8 的 checkIdentity 只看 room_master_table「是否存在」，表存在但沒有
            // id=42 的列時 identityHash 會是 null 而直接拋 "Room cannot verify the data integrity"，
            // 因此單純 DELETE 列不足以修好，必須移除整張表 → Room 改走 onValidateSchema +
            // updateIdentity 重建（語意等同規格的「清 identity」，且是唯一能真正修好的做法）。
            db.execSQL("DROP TABLE IF EXISTS `room_master_table`")

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * @return true 表示此裝置 SQLite 支援 `ALTER TABLE ... DROP COLUMN`（Android 14+/SQLite ≥ 3.35）且已成功移除。
     */
    private fun dropColumnsByAlterTable(db: SQLiteDatabase): Boolean = try {
        TASK_TEMPLATE_V6_COLUMNS.forEach { column ->
            if (column in tableColumns(db, "task_template")) {
                db.execSQL("ALTER TABLE `task_template` DROP COLUMN `$column`")
            }
        }
        true
    } catch (e: SQLiteException) {
        Log.w(TAG, "此裝置 SQLite 不支援 ALTER TABLE DROP COLUMN，改用 5.x schema 重建表", e)
        false
    }

    /** 舊版 SQLite 的退路：CREATE 新表 → INSERT SELECT 5.x 欄位 → DROP 舊表 → RENAME → 補索引。 */
    private fun rebuildTaskTemplateV25(db: SQLiteDatabase) {
        val existing = tableColumns(db, "task_template")
        val shared = TASK_TEMPLATE_V25_COLUMNS.filter { it in existing }

        db.execSQL("DROP TABLE IF EXISTS `task_template_v25_rebuild`")
        db.execSQL(CREATE_TASK_TEMPLATE_V25_REBUILD)
        if (shared.isNotEmpty()) {
            val columnList = shared.joinToString(", ") { "`$it`" }
            db.execSQL(
                "INSERT INTO `task_template_v25_rebuild` ($columnList) " +
                    "SELECT $columnList FROM `task_template`"
            )
        }
        db.execSQL("DROP TABLE IF EXISTS `task_template`")
        db.execSQL("ALTER TABLE `task_template_v25_rebuild` RENAME TO `task_template`")
        db.execSQL(CREATE_TASK_TEMPLATE_V25_INDEX)
    }

    private fun tableColumns(db: SQLiteDatabase, table: String): Set<String> {
        val columns = LinkedHashSet<String>()
        db.rawQuery("PRAGMA table_info(`$table`)", null).use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            if (nameIndex >= 0) {
                while (cursor.moveToNext()) {
                    columns.add(cursor.getString(nameIndex))
                }
            }
        }
        return columns
    }
}
