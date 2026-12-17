package com.codex.appgoodwords.ui.screen

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.codex.appgoodwords.data.RecallKind
import com.codex.appgoodwords.data.RecallSettings
import com.codex.appgoodwords.data.ReminderSettings
import com.codex.appgoodwords.data.ServerSyncSettings
import com.codex.appgoodwords.data.SyncStatus
import com.codex.appgoodwords.ui.theme.AppGoodWordsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 설정 → 알림의 되새김 알림 칸(1.43.0). */
class RecallSettingsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var recall by mutableStateOf(RecallSettings())
    private var sentNow = 0

    private fun show() {
        compose.setContent {
            AppGoodWordsTheme {
                SettingsScreen(
                    settings = ReminderSettings(),
                    serverSyncSettings = ServerSyncSettings(),
                    syncStatus = SyncStatus(),
                    categories = emptyList(),
                    syncBackups = emptyList(),
                    syncBackupDirectory = "",
                    onSettingsChanged = {},
                    onServerSyncSettingsChanged = {},
                    onSendTestNotification = {},
                    onResetViewCounts = {},
                    onExportRequested = {},
                    onImportRequested = {},
                    onTestServerConnection = {},
                    onSyncWithServer = {},
                    onUploadToServer = {},
                    onDownloadFromServer = {},
                    onRestoreBackup = {},
                    onDeleteCategory = {},
                    recallSettings = recall,
                    onRecallSettingsChanged = { recall = it },
                    onSendRecallNow = { sentNow++ },
                    section = SettingsSection.NOTIFICATIONS,
                    onSectionChange = {}
                )
            }
        }
    }

    private fun scrollTo(tag: String) {
        compose.onNodeWithTag(settingsListTag).performScrollToNode(hasTestTag(tag))
    }

    @Test
    fun itStartsOffAndShowsChoicesOnlyWhenOn() {
        show()
        scrollTo(recallSwitchTag)
        compose.onNodeWithText("되새김 알림").assertIsDisplayed()
        compose.onNodeWithTag(recallKindTag(RecallKind.PRINCIPLE)).assertDoesNotExist()

        compose.onNodeWithTag(recallSwitchTag).performClick()
        compose.waitForIdle()
        assertTrue(recall.enabled)
        scrollTo(recallSendNowTag)
        RecallKind.entries.forEach { compose.onNodeWithTag(recallKindTag(it)).assertIsSelected() }
        compose.onNodeWithTag(recallIntervalTag(180)).assertIsSelected()
        compose.onNodeWithText("09:00부터 21:00까지 3시간마다 옵니다.").assertIsDisplayed()
    }

    @Test
    fun kindsAndIntervalAreChosenByTapping() {
        recall = RecallSettings(enabled = true)
        show()
        scrollTo(recallSendNowTag)

        compose.onNodeWithTag(recallKindTag(RecallKind.HAPPY)).performClick()
        compose.onNodeWithTag(recallIntervalTag(60)).performClick()
        compose.waitForIdle()
        assertEquals(RecallKind.entries.toSet() - RecallKind.HAPPY, recall.kinds)
        assertEquals(60, recall.intervalMinutes)
        compose.onNodeWithTag(recallKindTag(RecallKind.HAPPY)).assertIsNotSelected()
        compose.onNodeWithText("09:00부터 21:00까지 1시간마다 옵니다.").assertIsDisplayed()

        compose.onNodeWithTag(recallSendNowTag).performClick()
        assertEquals(1, sentNow)
    }

    @Test
    fun choosingNothingSaysNothingWillCome() {
        recall = RecallSettings(enabled = true, kinds = emptySet())
        show()
        scrollTo(recallSendNowTag)

        compose.onNodeWithText("하나도 고르지 않으면 오지 않습니다.").assertIsDisplayed()
        compose.onNodeWithTag(recallSendNowTag).assertIsNotEnabled()
    }
}
