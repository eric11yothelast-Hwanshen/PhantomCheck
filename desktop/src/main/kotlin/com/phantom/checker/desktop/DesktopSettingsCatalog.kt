package com.phantom.checker.desktop

/**
 * #520 / #607 桌面設定中心雙語可搜尋目錄。
 * #607：分類 4→6（CONNECTION／NOTIFICATIONS／ORB_CHAT／APPEARANCE／SYSTEM／ABOUT），
 * 既有 entry id 全數保留、僅重映射 subTab；新增 #606 懸浮聊天室標頭與視窗尺寸兩項。
 */
data class DesktopSettingEntry(
    val id: String,
    val subTab: String, // CONNECTION | NOTIFICATIONS | ORB_CHAT | APPEARANCE | SYSTEM | ABOUT
    val titleZh: String,
    val titleEn: String,
    val keywords: String
)

object DesktopSettingsCatalog {
    val entries: List<DesktopSettingEntry> = listOf(
        // CONNECTION (5)
        DesktopSettingEntry("server_port", "CONNECTION", "伺服器埠號與連線狀態", "Server Port & Status", "port wss server mdns lan ip fingerprint 埠號 伺服器 連線"),
        DesktopSettingEntry("firewall", "CONNECTION", "Windows 防火牆檢查與允許", "Windows Firewall Check", "firewall 防火牆 規則 allow"),
        DesktopSettingEntry("qr_pair", "CONNECTION", "配對新手機（QR Code／配對碼）", "Pair New Phone (QR / Code)", "qr pair code 配對 掃碼"),
        DesktopSettingEntry("paired_phones", "CONNECTION", "已配對手機清單與解除", "Paired Phones & Unpair", "paired device revoke unpair 已配對 解除"),
        DesktopSettingEntry("auto_connect", "CONNECTION", "自動連線與伺服器自啟", "Auto-Connect & Server Startup", "auto connect reconnect 自動 連線"),
        // NOTIFICATIONS (4)
        DesktopSettingEntry("banner_settings", "NOTIFICATIONS", "頂部訊息橫幅開關與秒數", "Top Message Banner & Duration", "banner top 橫幅 秒數"),
        DesktopSettingEntry("toast_custom", "NOTIFICATIONS", "右下角彈窗尺寸／內容／背景／顏色／音量／頻率", "Corner Toast Size / Content / Sound / Frequency", "toast popup size color sound frequency volume test 彈窗 音量 頻率 測試通知"),
        DesktopSettingEntry("mirror_native_notif", "NOTIFICATIONS", "鏡像模式／原生系統通知／通知音效", "Mirror Mode / Native Notification / Sound", "mirror native sound 鏡像 原生 通知音"),
        DesktopSettingEntry("dnd_schedule", "NOTIFICATIONS", "勿擾模式與排程時段", "Do Not Disturb & Quiet Hours", "dnd quiet hours 勿擾 靜音 時段"),
        DesktopSettingEntry("notify_screen_mode", "NOTIFICATIONS", "通知視窗目標螢幕（主螢幕／跟隨懸浮球／跟隨滑鼠／指定螢幕）", "Notification Target Screen (Primary / Orb / Mouse / Explicit)", "screen monitor multi display notify banner toast target 螢幕 多螢幕 通知 目標"),
        // ORB_CHAT (3)
        DesktopSettingEntry("floating_orb", "ORB_CHAT", "懸浮助手球（大小／透明度／吸附／懸停動作／半圓選單／全螢幕隱藏）", "Floating Orb (Size / Snap / Hover / Radial / Fullscreen)", "orb floating snap hover action radial fullscreen 懸浮球 吸附 懸停 半圓 全螢幕"),
        DesktopSettingEntry("floating_chat_header_size", "ORB_CHAT", "懸浮聊天室標頭密度（緊湊／標準）", "Floating Chat Header Size (Compact / Standard)", "floating chat header compact standard density 懸浮 聊天 標頭 緊湊 標準"),
        DesktopSettingEntry("floating_chat_win_size", "ORB_CHAT", "懸浮聊天室視窗尺寸（小／中／大）", "Floating Chat Window Size (S/M/L)", "floating chat window size small medium large 懸浮 聊天 視窗 尺寸"),
        // APPEARANCE (9)
        DesktopSettingEntry("accent_color", "APPEARANCE", "強調色預設與自訂 HEX", "Accent Color & Custom HEX", "accent color hex 強調色 顏色"),
        DesktopSettingEntry("light_hc", "APPEARANCE", "淺色主題與高對比度文字", "Light Theme & High Contrast Text", "light dark theme high contrast 淺色 深色 高對比"),
        DesktopSettingEntry("anim_mode", "APPEARANCE", "全域動畫模式（平衡／省電）", "Global Animation Mode (Balanced / Power-saver)", "animation motion power saver balanced 動畫 動效 省電 平衡"),
        DesktopSettingEntry("page_transition", "APPEARANCE", "頁面轉場樣式", "Page Transition Style", "transition slide fade scale 轉場 樣式"),
        DesktopSettingEntry("density_font", "APPEARANCE", "介面密度／全域字級／聊天字級", "UI Density / Font Scale / Chat Font Size", "density font scale chat size 密度 字級 聊天"),
        DesktopSettingEntry("card_glass", "APPEARANCE", "卡片樣式／圓角／毛玻璃等級", "Card Style / Corner Radius / Glass Level", "card style corner glass blur 卡片 圓角 毛玻璃"),
        DesktopSettingEntry("messages_view_mode", "APPEARANCE", "訊息列表檢視模式（對話／依 App 分組）", "Messages View Mode (Conversations / Group by App)", "messages view mode conversation group app 訊息 檢視 分組"),
        DesktopSettingEntry("background_scrim", "APPEARANCE", "背景主題／自訂背景圖／表面不透明度／遮罩", "Background Theme / Custom Image / Opacity / Scrim", "background wallpaper opacity scrim 背景 桌布 透明度 遮罩"),
        DesktopSettingEntry("sidebar_startup", "APPEARANCE", "側欄寬度／收合與預設起始頁", "Sidebar Width / Collapse & Default Startup Tab", "sidebar collapse startup tab home 側欄 收合 起始頁 總覽"),
        // SYSTEM (6)
        DesktopSettingEntry("language", "SYSTEM", "介面語言（繁體中文／English）", "Interface Language", "language zh en 中文 英文 語言"),
        DesktopSettingEntry("autostart", "SYSTEM", "Windows 開機自動啟動", "Start on Windows Login", "autostart boot startup 開機 自啟"),
        DesktopSettingEntry("close_behavior", "SYSTEM", "關閉視窗行為（縮至系統匣）", "Close Behavior (Minimize to Tray)", "tray minimize exit 關閉 系統匣"),
        DesktopSettingEntry("backoff_ping", "SYSTEM", "重連退避與 Ping 心跳間隔", "Reconnect Backoff & Ping Interval", "backoff ping interval 重連 間隔 心跳"),
        DesktopSettingEntry("time_preview", "SYSTEM", "24 小時制時間與預覽長度", "24-Hour Time & Preview Length", "time 24h preview length 時間 預覽 長度"),
        DesktopSettingEntry("diag_reset", "SYSTEM", "診斷匯出／開啟日誌資料夾／重設設定", "Diagnostics / Log Folder / Reset Settings", "log diagnostic export reset 診斷 日誌 匯出 重設"),
        DesktopSettingEntry("desktop_widget_card", "SYSTEM", "今日快覽小卡（待辦／未讀／電量，預設關）", "Today Widget Card (To-dos / Unread / Battery)", "widget card 小卡 快覽 待辦 未讀 電量"),
        // ABOUT (2)
        DesktopSettingEntry("check_updates", "ABOUT", "檢查桌面端更新與近期版本說明", "Check Updates & Release Notes", "update release version 更新 版本"),
        DesktopSettingEntry("update_channel", "ABOUT", "更新通道（正式版／測試版）", "Update Channel (Stable / Beta)", "update channel beta stable prerelease 更新 通道 正式版 測試版"),
        DesktopSettingEntry("about_links", "ABOUT", "關於 PhantomCheck 與隱私權／授權條款", "About PhantomCheck, Privacy & License", "about version license privacy repo 關於 版本 隱私 授權")
    )

    fun search(query: String): List<DesktopSettingEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return entries.filter { e ->
            e.titleZh.lowercase().contains(q) ||
                e.titleEn.lowercase().contains(q) ||
                e.keywords.lowercase().contains(q)
        }
    }
}
