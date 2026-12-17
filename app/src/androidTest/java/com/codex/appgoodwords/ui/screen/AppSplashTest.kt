package com.codex.appgoodwords.ui.screen

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import org.junit.Rule
import org.junit.Test

class AppSplashTest {
    @get:Rule val compose = createComposeRule()

    @Test fun staysWhileLoadingAndLeavesAfterTheIntro() {
        val ready = mutableStateOf(false)
        var introDone by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { AppSplash(ready = ready.value, introDone = introDone, onIntroDone = { introDone = true }) }
        compose.mainClock.advanceTimeBy(3_000)
        assertTrue("the intro ends on its own", introDone)
        compose.onNodeWithTag(appSplashTag).assertExists()
        compose.onNodeWithContentDescription("오늘의 글귀를 여는 중").assertExists()
        // 글자 하나하나는 접근성 나무에 나오지 않습니다(홈의 '오늘의 글귀' 제목과 섞이지 않게).
        compose.onNodeWithText("오늘의 글귀").assertDoesNotExist()
        compose.runOnIdle { ready.value = true }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag(appSplashTag).assertDoesNotExist()
    }

    @Test fun waitsForTheIntroEvenWhenLoadingIsInstant() {
        var introDone by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { AppSplash(ready = true, introDone = introDone, onIntroDone = { introDone = true }) }
        compose.mainClock.advanceTimeBy(600)
        assertFalse(introDone)
        compose.onNodeWithTag(appSplashTag).assertExists()
        compose.mainClock.advanceTimeBy(2_400)
        assertTrue(introDone)
        compose.onNodeWithTag(appSplashTag).assertDoesNotExist()
    }

    @Test fun aTapSkipsTheRestOfTheScene() {
        // 약 2.5초 장면은 누르면 바로 끝납니다(사용자가 정함, 2026-12-17).
        var introDone by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { AppSplash(ready = true, introDone = introDone, onIntroDone = { introDone = true }) }
        compose.mainClock.advanceTimeBy(700)
        assertFalse(introDone)
        compose.onNodeWithTag(appSplashTag).performTouchInput { click() }
        compose.mainClock.advanceTimeBy(100)
        assertTrue("a tap ends the scene", introDone)
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithTag(appSplashTag).assertDoesNotExist()
    }

    @Test fun anAlreadyPlayedIntroLeavesWithinASecond() {
        compose.mainClock.autoAdvance = false
        compose.setContent { AppSplash(ready = true, introDone = true, onIntroDone = {}) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag(appSplashTag).assertDoesNotExist()
    }
}
