package com.codex.appgoodwords.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteQuoteSourcesTest {
    @Test
    fun memosIdeasAndStudyNotesOnly() {
        assertEquals(setOf(ContentType.MEMO, ContentType.IDEA, ContentType.CONCEPT), ContentType.entries.filter(NoteQuoteSources::accepts).toSet())
        assertFalse(NoteQuoteSources.accepts(ContentType.QUOTE))
        assertTrue(NoteQuoteSources.accepts(ContentType.CONCEPT))
    }

    @Test
    fun theSnackbarNamesWhereTheQuoteCameFrom() {
        assertEquals("글귀로 담았습니다. 이 메모와 이어져 있습니다.", NoteQuoteSources.savedMessage(ContentType.MEMO))
        assertEquals("글귀로 담았습니다. 이 아이디어와 이어져 있습니다.", NoteQuoteSources.savedMessage(ContentType.IDEA))
        assertEquals("글귀로 담았습니다. 이 공부 노트와 이어져 있습니다.", NoteQuoteSources.savedMessage(ContentType.CONCEPT))
    }
}
