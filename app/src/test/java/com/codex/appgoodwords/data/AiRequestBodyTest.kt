package com.codex.appgoodwords.data

import com.codex.appgoodwords.ui.screen.aiEffortHint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 생각 깊이(설정 → AI, 1.35.0)가 공급자마다 제자리에 실리는지. 기본이면 아무것도 싣지 않아 1.34.0까지와 같아야 합니다.
 * 이름이 틀리면 API가 400으로 되돌리거나(Claude·OpenAI) 모르는 칸이라 버려(서버) 고른 보람이 없습니다.
 */
class AiRequestBodyTest {
    @Test
    fun theServerGetsTheEffortWordOnlyWhenOneIsPicked() {
        val picked = serverAskBody("s", "u", "opus", AiProvider.CLAUDE_CLI, AiEffort.HIGH)
        assertEquals("high", picked.getString("effort"))
        assertEquals("claude_cli", picked.getString("provider"))
        assertFalse(serverAskBody("s", "u", "", AiProvider.CODEX_CLI, AiEffort.DEFAULT).has("effort"))
    }

    @Test
    fun claudeGetsOutputConfigEffortAndMoreRoomToThinkAtTheTop() {
        val max = anthropicAskBody("s", "u", "claude-opus-5-5", AiEffort.MAX)
        assertEquals("max", max.getJSONObject("output_config").getString("effort"))
        assertEquals(48_000, max.getInt("max_tokens"))
        // 예전 방식(`thinking.budget_tokens`)은 지금 모델에서 400입니다.
        assertFalse(max.has("thinking"))
        assertEquals(32_000, anthropicAskBody("s", "u", "m", AiEffort.XHIGH).getInt("max_tokens"))

        val plain = anthropicAskBody("s", "u", "claude-opus-5-5", AiEffort.DEFAULT)
        assertFalse(plain.has("output_config"))
        assertEquals(16_000, plain.getInt("max_tokens"))
        assertEquals("default", plain.getString("fallbacks"))
    }

    @Test
    fun openAiGetsReasoningEffort() {
        assertEquals("low", openAiAskBody("s", "u", "gpt-6-luna", AiEffort.LOW).getString("reasoning_effort"))
        assertFalse(openAiAskBody("s", "u", "gpt-6-luna", AiEffort.DEFAULT).has("reasoning_effort"))
    }

    @Test
    fun theStoredNameReadsBackAndUnknownIsTheDefault() {
        assertEquals(AiEffort.XHIGH, AiEffort.of("XHIGH"))
        assertEquals(AiEffort.DEFAULT, AiEffort.of(""))
        assertEquals(AiEffort.DEFAULT, AiEffort.of(null))
        assertEquals(AiEffort.DEFAULT, AiEffort.of("ULTRA"))
        assertEquals(AiEffort.MEDIUM, AiFeedbackSettings(effort = "MEDIUM").activeEffort)
        // 공급자를 바꿔도 깊이는 그대로입니다(사용자가 정함, 2026-12-09).
        assertEquals("MAX", AiFeedbackSettings(effort = "MAX").withProvider(AiProvider.OLLAMA).effort)
    }

    @Test
    fun theFiveWordsAndTheWaitsMatchTheServer() {
        // 서버 `aiEfforts`·`aiTimeoutFor`·`ollamaThinks`와 같아야 합니다(AGENTS.md "함께 고쳐야 하는 것").
        assertEquals(listOf("low", "medium", "high", "xhigh", "max"), AiEffort.entries.mapNotNull { it.wire })
        assertEquals(listOf(1, 1, 1, 1, 2, 3), AiEffort.entries.map { it.timeoutFactor })
        assertEquals(listOf(false, false, true, true, true, true), AiEffort.entries.map { it.ollamaThinks })
        assertTrue(aiEffortHint(AiProvider.OLLAMA, AiEffort.HIGH).contains("생각 모드를 켭니다"))
    }
}
