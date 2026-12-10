package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** 긴 글 칸이 자랄 수 있는 가장 큰 키. 아홉 줄쯤 — 자판이 올라온 작은 화면·대화상자에도 칸 전체가 들어갑니다. */
internal val LongTextMaxHeight = 240.dp

/**
 * 여러 줄 글 칸의 키를 [LongTextMaxHeight]에서 멈춥니다(2026-12-10, 1.37.2).
 *
 * 글 칸이 끝없이 자라면 칸은 바깥 스크롤 안에서 길어지기만 하고, 그 스크롤은 쓰는 줄(커서)을 따라가지 않습니다 — 스무 줄을
 * 넘게 쓰면 쓰는 줄이 자판 밑이나 대화상자 아래로 내려가 보이지 않았습니다(에뮬레이터에서 확인, 담기 화면과 일기 쓰기 창 모두).
 * 키를 멈추면 칸 **안에서** 스크롤되고, 칸 안의 스크롤은 늘 커서를 보여 줍니다(독후감 칸이 이렇게 동작합니다).
 */
internal fun Modifier.longTextBox(): Modifier = heightIn(max = LongTextMaxHeight)
