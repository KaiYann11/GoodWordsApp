package com.codex.appgoodwords.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 화면의 색(사용자가 정함, 2026-12-17 — 해 테마). */
class ThemePaletteTest {

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return maxOf(la, lb).toDouble() / minOf(la, lb).toDouble()
    }

    @Test
    fun unknownPaletteIsTheOriginalBlue() {
        assertEquals(ThemePalette.BLUE, ThemePalette.fromCode(null))
        assertEquals(ThemePalette.BLUE, ThemePalette.fromCode(""))
        assertEquals(ThemePalette.BLUE, ThemePalette.fromCode("SEPIA"))
        assertEquals(ThemePalette.SUN, ThemePalette.fromCode("SUN"))
        assertEquals(listOf("기본 파랑", "해"), ThemePalette.entries.map { it.label })
    }

    @Test
    fun theBluePaletteIsExactlyWhatItWasBefore() {
        // 기본 색은 바뀌지 않아야 합니다 — 예전 화면들이 쓰던 파랑(어두운 화면에서도 같은 파랑)과 옅은 바탕 그대로.
        assertEquals(Indigo, colorSchemeOf(ThemePalette.BLUE, dark = false).primary)
        assertEquals(IndigoNight, colorSchemeOf(ThemePalette.BLUE, dark = true).primary)
        assertEquals(Canvas, colorSchemeOf(ThemePalette.BLUE, dark = false).background)
        assertEquals(Brand(Indigo, IndigoSoft, brandOf(ThemePalette.BLUE, false).aurora), brandOf(ThemePalette.BLUE, false))
        assertEquals(Indigo, brandOf(ThemePalette.BLUE, dark = true).glow)
        assertEquals(IndigoSoftNight, brandOf(ThemePalette.BLUE, dark = true).soft)
        assertEquals(Indigo.copy(alpha = 0.22f), brandOf(ThemePalette.BLUE, false).aurora.first())
        assertEquals(ThemePalette.BLUE, brandOf(ThemePalette.BLUE, true).palette)
        assertEquals(ThemePalette.SUN, brandOf(ThemePalette.SUN, true).palette)
    }

    @Test
    fun theSunPaletteComesFromTheIconAndStaysReadable() {
        val light = colorSchemeOf(ThemePalette.SUN, dark = false)
        val dark = colorSchemeOf(ThemePalette.SUN, dark = true)
        assertEquals(SunIconRed, brandOf(ThemePalette.SUN, dark = false).glow)
        assertEquals(Color(0xFFE8483A), SunIconRed) // 런처 아이콘의 해
        // 글자가 얹히는 짝은 모두 4.5 넘게 읽혀야 합니다.
        for (scheme in listOf(light, dark)) {
            assertTrue(contrast(scheme.primary, scheme.onPrimary) >= 4.5)
            assertTrue(contrast(scheme.onBackground, scheme.background) >= 4.5)
            assertTrue(contrast(scheme.onSurface, scheme.surface) >= 4.5)
            assertTrue(contrast(scheme.onSurfaceVariant, scheme.surface) >= 4.5)
            assertTrue(contrast(scheme.onPrimaryContainer, scheme.primaryContainer) >= 4.5)
            assertTrue(contrast(scheme.error, scheme.onError) >= 4.5)
            assertTrue("단추가 바탕 위에서 보여야 합니다.", contrast(scheme.primary, scheme.surface) >= 3.0)
        }
        assertTrue("지우기 색은 단추 빨강과 달라야 합니다.", light.error != light.primary)
    }
}
