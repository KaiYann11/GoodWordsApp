package com.codex.appgoodwords.data

import java.io.FileNotFoundException
import java.io.IOException

/**
 * 붙여 둔 사진·영상이 열리지 않는 까닭(사용자가 정함, 2026-12-14 — "빈 칸에 까닭 표시" + "설정에 사진 점검").
 *
 * 예전에는 열리지 않는 사진이 빈 회색 칸으로만 남아, 원본이 지워진 것인지 서버에 닿지 못한 것인지 알 길이 없었습니다.
 * 둘은 할 일이 다릅니다 — 원본이 지워졌으면 되살릴 수 없어 다시 붙여야 하고, 서버에 닿지 못했으면 Tailscale·인터넷만
 * 켜면 다시 보입니다.
 *
 * @property short 작은 칸에 쓰는 말. 64dp 칸에 들어가게 짧게 둡니다.
 * @property detail 크게 볼 때와 설정의 점검 결과에 쓰는 말. 무엇을 하면 되는지까지 적습니다.
 */
enum class AttachmentProblem(val short: String, val detail: String) {
    ORIGINAL_GONE(
        "원본 없음",
        "휴대폰에서 원본이 지워졌거나 옮겨져(또는 앱을 다시 설치해 열 권한이 끊겨) 열 수 없습니다. 서버에 올라가기 전이라 앱에서는 " +
            "되살릴 수 없습니다. 같은 사진이 남아 있으면 다시 붙여 주세요."
    ),
    UNREACHABLE(
        "서버 닿지 않음",
        "사진은 서버에 올라가 있는데 지금 서버에 닿지 못했습니다. Tailscale과 인터넷이 켜져 있는지 보고 다시 열어 주세요."
    ),
    NO_SERVER(
        "서버 연결 필요",
        "서버에 올라간 사진인데 이 기기에 서버 주소가 없습니다. 설정 → 서버·동기화에서 주소와 접속 키를 넣어 주세요."
    ),
    KEY_REJECTED(
        "접속 키 확인",
        "서버가 접속 키를 받지 않았습니다. 설정 → 서버·동기화의 접속 키를 확인해 주세요."
    ),
    NOT_ON_SERVER(
        "서버에 없음",
        "서버 주소로 바뀐 사진인데 서버에 그 파일이 없습니다. 서버의 첨부 폴더를 확인해야 합니다."
    ),
    UNREADABLE(
        "열 수 없음",
        "파일은 있는데 사진으로 열지 못했습니다. 망가졌거나 앱이 모르는 형식입니다."
    );

    companion object {
        /**
         * 열지 못한 까닭을 가립니다.
         *
         * @param httpCode 서버가 답한 상태 번호. 답을 받지 못했으면 null입니다.
         * @param error 열다가 난 오류. 서버 답이 있으면 보지 않습니다.
         * @param hasServer 이 기기에 서버 주소가 있는지.
         */
        fun classify(uri: String, httpCode: Int?, error: Throwable?, hasServer: Boolean): AttachmentProblem = when {
            AttachmentUris.isServerAttachment(uri) -> when {
                !hasServer -> NO_SERVER
                httpCode == 404 -> NOT_ON_SERVER
                httpCode == 401 || httpCode == 403 -> KEY_REJECTED
                httpCode != null -> UNREADABLE
                error is IOException -> UNREACHABLE
                else -> UNREADABLE
            }
            // 지운 파일은 FileNotFoundException, 다시 설치해 권한이 끊긴 파일은 SecurityException입니다.
            AttachmentUris.isLocal(uri) -> when (error) {
                is FileNotFoundException, is SecurityException, is IllegalArgumentException -> ORIGINAL_GONE
                is IOException -> ORIGINAL_GONE
                // 제공자가 빈손으로 답하면 Coil이 "Unable to open"으로 알립니다 — 원본이 없는 것과 같습니다.
                is IllegalStateException -> if (error.message.orEmpty().startsWith("Unable to open")) ORIGINAL_GONE else UNREADABLE
                else -> UNREADABLE
            }
            else -> UNREADABLE
        }
    }
}

/** 점검 결과(설정 → 사진 점검). [problems]는 열리지 않는 첨부와 그 까닭입니다. 새 기록이 위입니다. */
data class AttachmentCheckResult(
    val total: Int,
    val problems: List<Pair<AttachmentShot, AttachmentProblem>>,
    /** 서버에 한 번 닿지 못하면 나머지 서버 첨부는 묻지 않고 같은 까닭으로 둡니다. 그 수입니다. */
    val skippedAfterUnreachable: Int = 0
) {
    val ok: Int get() = total - problems.size

    /** 까닭별로 묶습니다. 할 일이 큰 것(원본 없음)이 위입니다. */
    fun byProblem(): Map<AttachmentProblem, List<AttachmentShot>> =
        problems.groupBy({ it.second }, { it.first }).toSortedMap(compareBy { it.ordinal })
}

/**
 * 모든 첨부를 하나씩 열어 봅니다. 열어 보는 일은 [openLocal]·[askServer]가 맡아, 기기 없이 검증할 수 있습니다.
 *
 * **서버에 한 번 닿지 못하면 나머지는 묻지 않습니다.** 사진 수십 장을 하나씩 기다리면(장마다 몇 초) 점검이 몇 분씩 걸리고,
 * 까닭은 어차피 같습니다.
 */
object AttachmentCheck {
    suspend fun run(
        shots: List<AttachmentShot>,
        hasServer: Boolean,
        /** 기기 파일을 열어 봅니다. 열리면 null, 아니면 난 오류. */
        openLocal: suspend (String) -> Throwable?,
        /** 서버에 있는지 묻습니다. 답한 상태 번호를 돌려주고, 닿지 못하면 IOException을 던집니다. */
        askServer: suspend (String) -> Int
    ): AttachmentCheckResult {
        val unique = shots.distinctBy { it.uri }
        val problems = mutableListOf<Pair<AttachmentShot, AttachmentProblem>>()
        var unreachable = false
        var skipped = 0
        for (shot in unique) {
            val uri = shot.uri
            val problem = when {
                AttachmentUris.isServerAttachment(uri) -> when {
                    !hasServer -> AttachmentProblem.NO_SERVER
                    unreachable -> {
                        skipped += 1
                        AttachmentProblem.UNREACHABLE
                    }
                    else -> {
                        val code = runCatching { askServer(uri) }
                        val error = code.exceptionOrNull()
                        if (error is IOException) unreachable = true
                        val status = code.getOrNull()
                        if (status != null && status in 200..299) null
                        else AttachmentProblem.classify(uri, status, error, hasServer = true)
                    }
                }
                AttachmentUris.isLocal(uri) -> openLocal(uri)?.let {
                    AttachmentProblem.classify(uri, null, it, hasServer)
                }
                else -> AttachmentProblem.UNREADABLE
            }
            if (problem != null) problems += shot to problem
        }
        return AttachmentCheckResult(total = unique.size, problems = problems, skippedAfterUnreachable = skipped)
    }
}
