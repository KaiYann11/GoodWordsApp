package com.codex.appgoodwords.ui.screen

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.codex.appgoodwords.data.AiFeedbackSettings
import com.codex.appgoodwords.data.AiProvider
import com.codex.appgoodwords.data.ReminderSettings
import com.codex.appgoodwords.data.ServerSyncSettings
import com.codex.appgoodwords.data.SyncStatus
import com.codex.appgoodwords.ui.theme.AppGoodWordsTheme
import com.codex.appgoodwords.ui.theme.LocalDarkTheme
import com.codex.appgoodwords.ui.theme.ThemeMode
import com.codex.appgoodwords.ui.theme.ThemePalette
import com.codex.appgoodwords.ui.theme.LocalBrand
import com.codex.appgoodwords.ui.theme.SunIconRed
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 설정의 갈래.
 *
 * 한 화면에 카드 열다섯 개가 이어져 있어 어디에 무엇이 있는지 눈에 들어오지 않았습니다. 첫 화면은 갈래 목록이고,
 * 누르면 그 갈래 화면이 열립니다.
 */
class SettingsSectionsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theFirstScreenListsTheSectionsWithTheirState() {
        showSettings(
            reminders = ReminderSettings(remindersEnabled = true, intervalMinutes = 120),
            ai = AiFeedbackSettings(coachEnabled = true, coachGapMinutes = 30).withProvider(AiProvider.OLLAMA)
        )

        SettingsSection.entries.forEach { section ->
            compose.onNodeWithTag(settingsSectionTag(section)).assertIsDisplayed()
        }
        // 들어가 보지 않고도 무엇이 켜져 있는지 압니다.
        compose.onNodeWithText("주기 알림 2시간마다", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Ollama · 한마디 30분마다", substring = true).assertIsDisplayed()
        // 갈래 안의 카드는 아직 없습니다.
        compose.onNodeWithText("반복 노출").assertDoesNotExist()
    }

    @Test
    fun aSectionOpensAndBackReturnsToTheListNotOutOfSettings() {
        showSettings()

        compose.onNodeWithTag(settingsSectionTag(SettingsSection.NOTIFICATIONS)).performClick()
        compose.onNodeWithText("반복 노출").assertIsDisplayed()
        compose.onNodeWithTag(settingsSectionTag(SettingsSection.AI)).assertDoesNotExist()

        // 휴대폰의 뒤로 가기는 설정을 닫지 않고 갈래 목록으로 돌아옵니다.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag(settingsSectionTag(SettingsSection.AI)).assertIsDisplayed()
        compose.onNodeWithText("반복 노출").assertDoesNotExist()
    }

    @Test
    fun aBlockedNotificationShowsOnTheListItself() {
        // 켜 두었는데 돌지 않는 것은 들어가 보기 전에 보여야 합니다.
        showSettings(reminders = ReminderSettings(remindersEnabled = true), notificationsBlocked = true)

        compose.onNodeWithText("알림 권한이 꺼져 있어 알림이 오지 않습니다").assertIsDisplayed()
    }

    @Test
    fun aShortGapWithFewAsksSaysTheDayRunsOutEarly() {
        // 10분마다 하루 다섯 번이면 첫 한마디부터 40분 안에 하루 몫을 다 씁니다. 고른 대로 두되 결과를 알려 줍니다.
        showSettings(
            ai = AiFeedbackSettings(coachEnabled = true, coachAskLimit = 5, coachGapMinutes = 10),
            section = SettingsSection.AI
        )

        // 화면에 보이는 자리는 에뮬레이터에서 직접 눌러 확인했습니다. 여기서는 고른 값에 따라 안내가 생기는지만 봅니다.
        compose.onNodeWithTag(aiCoachShortDayTag).assertExists()
        compose.onNodeWithText("40분 안에 하루 5번을", substring = true).assertExists()
        compose.onNodeWithTag(aiCoachBackgroundSwitchTag).assertExists()
    }

    @Test
    fun aLongEnoughGapNeedsNoWarning() {
        showSettings(
            ai = AiFeedbackSettings(coachEnabled = true, coachAskLimit = 5, coachGapMinutes = 180),
            section = SettingsSection.AI
        )

        compose.onNodeWithTag(aiCoachShortDayTag).assertDoesNotExist()
    }

    /** 실제 앱처럼 갈래를 밖에서 들고 있습니다(`AppGoodWordsApp`). */
    @Test
    fun theDisplaySectionSwitchesTheWholeAppAtOnce() {
        // 설정 → 화면(사용자가 정함, 2026-12-09). 저장 단추 없이 누르는 즉시 앱 전체가 바뀝니다 — 테마가 같은 값을 봅니다.
        var mode by mutableStateOf(ThemeMode.SYSTEM)
        var darkSeen = false
        compose.setContent {
            AppGoodWordsTheme(mode = mode) {
                darkSeen = LocalDarkTheme.current
                SettingsScreen(
                    settings = ReminderSettings(),
                    serverSyncSettings = ServerSyncSettings(),
                    syncStatus = SyncStatus(),
                    categories = emptyList(),
                    syncBackups = emptyList(),
                    syncBackupDirectory = "",
                    notificationsBlocked = false,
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
                    themeMode = mode,
                    onThemeModeChanged = { mode = it },
                    section = SettingsSection.DISPLAY,
                    onSectionChange = {}
                )
            }
        }

        compose.onNodeWithTag(themeModeChipTag(ThemeMode.SYSTEM)).assertIsSelected()
        compose.onNodeWithTag(themeModeChipTag(ThemeMode.DARK)).performClick()
        compose.waitForIdle()
        assertEquals(ThemeMode.DARK, mode)
        assertTrue("어둡게를 고르면 테마가 곧바로 어두워져야 합니다.", darkSeen)
        compose.onNodeWithTag(themeModeChipTag(ThemeMode.DARK)).assertIsSelected()
        compose.onNodeWithTag(themeModeChipTag(ThemeMode.LIGHT)).performClick()
        compose.waitForIdle()
        assertFalse(darkSeen)
    }

    @Test
    fun theSunPaletteRepaintsTheAppAndKeepsTheBrightness() {
        // 설정 → 화면 → 색(사용자가 정함, 2026-12-17). 해를 고르면 바탕·단추·얼굴색이 곧바로 해의 색이 되고, 밝기는 그대로입니다.
        var mode by mutableStateOf(ThemeMode.DARK)
        var palette by mutableStateOf(ThemePalette.BLUE)
        var primary = Color.Unspecified
        var glow = Color.Unspecified
        var darkSeen = false
        compose.setContent {
            AppGoodWordsTheme(mode = mode, palette = palette) {
                primary = MaterialTheme.colorScheme.primary
                glow = LocalBrand.current.glow
                darkSeen = LocalDarkTheme.current
                SettingsScreen(
                    settings = ReminderSettings(),
                    serverSyncSettings = ServerSyncSettings(),
                    syncStatus = SyncStatus(),
                    categories = emptyList(),
                    syncBackups = emptyList(),
                    syncBackupDirectory = "",
                    notificationsBlocked = false,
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
                    themeMode = mode,
                    onThemeModeChanged = { mode = it },
                    themePalette = palette,
                    onThemePaletteChanged = { palette = it },
                    section = SettingsSection.DISPLAY,
                    onSectionChange = {}
                )
            }
        }

        compose.onNodeWithTag(themePaletteChipTag(ThemePalette.BLUE)).assertIsSelected()
        val bluePrimary = primary
        compose.onNodeWithTag(themePaletteChipTag(ThemePalette.SUN)).performClick()
        compose.waitForIdle()
        assertEquals(ThemePalette.SUN, palette)
        compose.onNodeWithTag(themePaletteChipTag(ThemePalette.SUN)).assertIsSelected()
        assertTrue("해를 골라도 어둡게는 그대로여야 합니다.", darkSeen)
        assertTrue("해를 고르면 단추 색이 바뀌어야 합니다.", primary != bluePrimary)
        assertEquals(SunIconRed, glow)
        compose.onNodeWithText("해 진 뒤의 따뜻한 밤색", substring = true).assertIsDisplayed()
    }

    private fun showSettings(
        reminders: ReminderSettings = ReminderSettings(),
        ai: AiFeedbackSettings = AiFeedbackSettings(),
        notificationsBlocked: Boolean = false,
        section: SettingsSection? = null
    ) {
        compose.setContent {
            var current by remember { mutableStateOf(section) }
            AppGoodWordsTheme {
                SettingsScreen(
                    settings = reminders,
                    serverSyncSettings = ServerSyncSettings(),
                    syncStatus = SyncStatus(),
                    categories = emptyList(),
                    syncBackups = emptyList(),
                    syncBackupDirectory = "",
                    notificationsBlocked = notificationsBlocked,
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
                    aiFeedbackSettings = ai,
                    section = current,
                    onSectionChange = { current = it }
                )
            }
        }
    }
}
