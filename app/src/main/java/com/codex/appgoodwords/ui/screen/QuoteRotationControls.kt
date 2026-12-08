package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.QuoteRotation

/** 홈 글귀 카드의 ⋯ 단추와 그 메뉴 줄, 보관함 상세의 빈도 칩. 시험과 눌러 보기가 짚습니다. */
internal const val homeQuoteMenuTag = "home_quote_menu"
internal fun homeQuoteRotationTag(rotation: QuoteRotation): String = "home_quote_rotation_" + rotation.name.lowercase()
internal fun quoteRotationChipTag(rotation: QuoteRotation): String = "quote_rotation_" + rotation.name.lowercase()

/**
 * 빈도를 바꾼 것 하나(사용자가 정함, 2026-12-09). 그만 보기는 스낵바의 되돌리기로 거둘 수 있어 바꾸기 전 값을 들고 있습니다.
 *
 * @property moved 그 글귀가 지금의 글귀(홈·위젯)여서 다음 글귀로 넘어갔는지. 되돌리면 그 글귀를 다시 지금의 글귀로 둡니다.
 */
data class QuoteRotationChange(
    val itemId: Long,
    val previous: QuoteRotation,
    val rotation: QuoteRotation,
    val moved: Boolean
) {
    val message: String
        get() = when (rotation) {
            QuoteRotation.NORMAL -> "이 글귀가 다른 글귀와 같은 차례로 돌아옵니다."
            QuoteRotation.MORE -> "이 글귀가 더 자주 돌아옵니다."
            QuoteRotation.LESS -> "이 글귀가 덜 자주 돌아옵니다."
            QuoteRotation.OFF -> if (moved) {
                "이 글귀는 홈·위젯·알림에 다시 오지 않습니다. 다음 글귀로 넘겼습니다."
            } else {
                "이 글귀는 홈·위젯·알림에 다시 오지 않습니다."
            }
        }

    /** 그만 보기만 되돌리기를 답니다 — 고른 글귀가 눈앞에서 사라지는 것이라 실수로 눌렀을 때 돌아갈 길이 있어야 합니다. */
    val canUndo: Boolean get() = rotation == QuoteRotation.OFF
}

/** 고른 빈도가 무엇을 하는지 한 줄로. 상세 화면 칩 아래에 적습니다. */
internal fun quoteRotationHint(rotation: QuoteRotation): String = when (rotation) {
    QuoteRotation.NORMAL -> "다른 글귀와 같은 차례로 돌아옵니다."
    QuoteRotation.MORE -> "다른 글귀보다 두 배쯤 자주 돌아옵니다."
    QuoteRotation.LESS -> "다른 글귀보다 절반쯤만 돌아옵니다."
    QuoteRotation.OFF -> "홈·위젯·알림에 오지 않습니다. 보관함과 검색에는 그대로 있습니다."
}

/**
 * 홈 글귀 카드 머리의 ⋯(사용자가 정함, 2026-12-09). 누르면 보통·더 자주·덜 자주·그만 보기가 펼쳐지고 지금 것에 ✓가 붙습니다.
 *
 * 카드의 단추 줄(읽음·다음 글귀)은 늘 쓰는 것이라 그대로 두고, 가끔 고르는 빈도는 메뉴에 접어 둡니다.
 */
@Composable
internal fun HomeQuoteRotationMenu(
    rotation: QuoteRotation,
    onChange: (QuoteRotation) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { open = true },
            modifier = Modifier
                .size(32.dp)
                .testTag(homeQuoteMenuTag)
        ) {
            Icon(
                imageVector = Icons.Outlined.MoreVert,
                contentDescription = "이 글귀가 돌아오는 빈도",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            QuoteRotation.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        open = false
                        if (option != rotation) onChange(option)
                    },
                    trailingIcon = if (option == rotation) {
                        { Icon(Icons.Outlined.Check, contentDescription = "지금 고른 것") }
                    } else {
                        null
                    },
                    modifier = Modifier.testTag(homeQuoteRotationTag(option))
                )
            }
        }
    }
}

/** 보관함 상세의 빈도 칩. 읽는 종류(글귀·링크·영상)에만 둡니다. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuoteRotationRow(
    rotation: QuoteRotation,
    onChange: (QuoteRotation) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "홈·위젯·알림에 돌아오는 빈도",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuoteRotation.entries.forEach { option ->
                FilterChip(
                    selected = rotation == option,
                    onClick = { if (rotation != option) onChange(option) },
                    label = { Text(option.label) },
                    modifier = Modifier.testTag(quoteRotationChipTag(option))
                )
            }
        }
        Text(
            text = quoteRotationHint(rotation),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
