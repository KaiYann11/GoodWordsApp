package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.network.HttpException
import coil.request.ImageRequest
import com.codex.appgoodwords.data.AttachmentProblem

internal fun attachmentProblemTag(uri: String) = "attachment_problem_$uri"

/** Coil이 열지 못한 까닭을 가립니다. 서버 답이 있으면 그 번호로, 없으면 난 오류로 봅니다. */
internal fun attachmentProblemOf(uri: String, serverUrl: String, error: Throwable?): AttachmentProblem =
    AttachmentProblem.classify(
        uri = uri,
        httpCode = (error as? HttpException)?.response?.code,
        error = error,
        hasServer = serverUrl.isNotBlank()
    )

/**
 * 붙여 둔 사진 한 장. 열지 못하면 빈 칸 대신 **까닭**을 띄웁니다(사용자가 정함, 2026-12-14).
 *
 * 작은 칸(목록·고르기)에는 짧은 말([AttachmentProblem.short])을, 크게 보는 화면([detailed])에는 무엇을 하면 되는지까지
 * 적은 말([AttachmentProblem.detail])을 씁니다. 까닭을 아는 쪽이 따로 할 일이 있으면 [onProblem]으로 받습니다(다시 고르기).
 *
 * @param model [attachmentImageRequest]가 만든 요청. null이면(서버 주소가 없어 받을 곳이 없음) 바로 까닭을 띄웁니다.
 */
@Composable
internal fun AttachmentImage(
    uri: String,
    model: ImageRequest?,
    serverUrl: String,
    imageLoader: ImageLoader,
    contentDescription: String,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
    detailed: Boolean = false,
    onProblem: (AttachmentProblem?) -> Unit = {}
) {
    var problem by remember(uri, model) {
        mutableStateOf(if (model == null) AttachmentProblem.classify(uri, null, null, hasServer = false) else null)
    }
    LaunchedEffect(problem) { onProblem(problem) }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (model != null) {
            AsyncImage(
                model = model,
                imageLoader = imageLoader,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { problem = null },
                onError = { state -> problem = attachmentProblemOf(uri, serverUrl, state.result.throwable) }
            )
        }
        problem?.let { found ->
            if (detailed) {
                Text(
                    text = "${found.short}\n\n${found.detail}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(24.dp)
                        .testTag(attachmentProblemTag(uri))
                )
            } else {
                // 까닭은 칸 아래쪽에 둡니다. 고르는 칸은 오른쪽 위에 ×가 얹혀 가운데 글자를 가립니다. 옅은 테두리로 빈 칸이 아니라
                // 열리지 않는 사진 칸임을 보입니다.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                        .semantics { this.contentDescription = "열리지 않는 첨부: ${found.short}" }
                        .testTag(attachmentProblemTag(uri)),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Text(
                        text = found.short,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
