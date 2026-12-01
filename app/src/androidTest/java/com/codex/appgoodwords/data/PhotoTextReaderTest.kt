package com.codex.appgoodwords.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 진짜 ML Kit로 그린 책 쪽을 읽습니다(에뮬레이터에서). 둘째 줄만 노란 형광펜을 칠했습니다.
 */
class PhotoTextReaderTest {
    init {
        PhotoTextReader.attach(androidx.test.core.app.ApplicationProvider.getApplicationContext())
    }

    private val lines = listOf("작은 습관이 모여 큰 변화를 만든다.", "꾸준함은 재능을 이긴다.", "오늘도 한 쪽을 읽는다.")

    private fun page(highlight: Int?): Bitmap {
        val bmp = Bitmap.createBitmap(1400, 700, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(250, 248, 240))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 30, 30); textSize = 64f }
        val marker = Paint().apply { color = Color.rgb(255, 241, 118) }
        lines.forEachIndexed { i, text ->
            val base = 160f + i * 180f
            if (i == highlight) c.drawRect(70f, base - 70f, 90f + paint.measureText(text), base + 22f, marker)
            c.drawText(text, 80f, base, paint)
        }
        return bmp
    }

    private fun norm(s: String) = s.replace(" ", "")

    @Test fun readsKoreanSentencesAndTheHighlightedLine() {
        runBlocking {
            val words = PhotoTextReader.read(page(highlight = 1))
            val sentences = PhotoQuotes.sentences(words).map(::norm)
            val highlights = PhotoQuotes.highlights(words).map(::norm)
            android.util.Log.i("PhotoTextReaderTest", "sentences=$sentences highlights=$highlights")
            assertTrue(sentences.toString(), sentences.any { it.contains("꾸준함은재능을") })
            assertTrue(sentences.toString(), sentences.any { it.contains("작은습관이") })
            assertTrue(highlights.toString(), highlights.size == 1 && highlights[0].contains("재능을"))
            assertTrue(highlights.toString(), highlights.none { it.contains("습관") || it.contains("오늘도") })
        }
    }

    @Test fun aPlainPageHasNoHighlights() {
        runBlocking {
            val words = PhotoTextReader.read(page(highlight = null))
            assertTrue(words.isNotEmpty())
            assertTrue(PhotoQuotes.highlights(words).toString(), !PhotoQuotes.hasHighlights(words))
        }
    }
}
