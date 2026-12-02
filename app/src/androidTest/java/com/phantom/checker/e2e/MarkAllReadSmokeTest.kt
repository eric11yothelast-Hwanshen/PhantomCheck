package com.phantom.checker.e2e

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import com.phantom.checker.R
import com.phantom.checker.data.MessageEntity
import com.phantom.checker.service.AppDatabaseHolder
import com.phantom.checker.ui.MainActivity
import com.phantom.checker.util.PhantomPrefs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * #673 CENTER 堆疊模式「全部標已讀」回歸防護：
 * 注入 2 筆未讀訊息並切至 CENTER 模式，驗證 BentoMiniSummaryStrip 顯示可點擊的「全部標已讀」，
 * 點擊後 DAO 未讀數歸零且按鈕自動隱藏。
 */
class MarkAllReadSmokeTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        clearDatabase()
        seedBaselinePrefs()
        grantPostNotifications()
        PhantomPrefs.setHomeCardLayoutMode(appContext, PhantomPrefs.HomeCardLayoutMode.CENTER)
        val now = System.currentTimeMillis()
        insertMessages(
            MessageEntity(
                packageName = "com.fake.alpha",
                appLabel = "FakeAlpha",
                sender = "Alpha",
                content = "Unread message 1",
                timestamp = now - 1_000L,
                isRead = false,
            ),
            MessageEntity(
                packageName = "com.fake.beta",
                appLabel = "FakeBeta",
                sender = "Beta",
                content = "Unread message 2",
                timestamp = now - 60_000L,
                isRead = false,
            ),
        )
        scenario = launchMainActivity()
        compose.dismissRookieIntroIfShown()
    }

    @After
    fun tearDown() {
        scenario?.close()
        seedBaselinePrefs()
    }

    @Test
    fun smoke_centerModeMarkAllReadClearsUnreadCount() {
        val markAllReadLabel = str(R.string.common_mark_all_read)
        compose.waitForText(markAllReadLabel, timeoutMs = 15_000L)

        val buttonMatcher = hasText(markAllReadLabel) and hasClickAction()
        compose.onNode(buttonMatcher)
            .assertIsDisplayed()
            .performClick()

        compose.waitForTextGone(markAllReadLabel)
        compose.waitUntil(8_000L) {
            runBlocking { AppDatabaseHolder.db(appContext).messageDao().unreadCount() } == 0
        }
        val remainingUnread = runBlocking { AppDatabaseHolder.db(appContext).messageDao().unreadCount() }
        assertEquals("點擊一鍵已讀後 DAO 未讀數應歸零", 0, remainingUnread)
    }
}
