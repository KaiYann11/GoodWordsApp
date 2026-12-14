package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.ReviewQuotes

internal fun memoQuoteSentenceTag(index: Int): String = "memo_quote_sentence_$index"
internal const val detailMakeQuoteTag = "detail_make_quote"
internal const val memoQuotePreviewTag = "memo_quote_preview"
internal const val memoQuoteSaveTag = "memo_quote_save"

/**
 * 노트에서 문장을 골라 새 글귀로 담는 창(사용자가 정함, 2026-12-14 — "문장 골라 새 글귀로", 지은이 비움). 메모로 시작해
 * 같은 날 아이디어·공부 노트로 넓혔습니다([com.codex.appgoodwords.data.NoteQuoteSources]).
 *
 * 독후감의 "문장 탭으로 고르기"와 같은 부품입니다([ReviewQuotes.pieces], [PickSentences]). 고른 문장은 쓴 그대로 이어
 * 아래에 미리 보이고, **글귀로 담기**를 누르면 노트는 그대로 두고 새 글귀가 생깁니다.
 *
 * @param sourceName 노트 이름("메모", "아이디어", "공부 노트"). 안내 글에 씁니다.
 */
@Composable
internal fun MemoQuoteDialog(
    body: String,
    sourceName: String = "메모",
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val pieces = remember(body) { ReviewQuotes.pieces(body) }
    val sentences = remember(body) { ReviewQuotes.sentences(body) }
    var picked by rememberSaveable(body) { mutableStateOf(emptyList<Int>()) }
    val text = remember(body, picked) { ReviewQuotes.quoteText(body, sentences, picked.toSet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("글귀로 담을 문장") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "문장을 눌러 고르세요. ${sourceName}는 그대로 두고, 고른 문장이 새 글귀로 담깁니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PickSentences(
                    pieces = pieces,
                    picked = picked.toSet(),
                    onToggle = { index -> picked = if (index in picked) picked - index else picked + index },
                    modifier = Modifier.heightIn(max = 320.dp),
                    tagOf = ::memoQuoteSentenceTag
                )
                Text(
                    text = if (text.isBlank()) "아직 고른 문장이 없습니다." else "담길 글귀 · $text",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().testTag(memoQuotePreviewTag)
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = { onSave(text) },
                modifier = Modifier.testTag(memoQuoteSaveTag)
            ) { Text("글귀로 담기") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}
