package com.codex.appgoodwords.ui.screen

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

internal const val detailVideoTag = "detail_video"
internal const val detailVideoNoticeTag = "detail_video_notice"
internal const val videoViewerTag = "video_viewer"
internal const val videoViewerCloseTag = "video_viewer_close"

/**
 * 붙여 둔 영상 하나. 보관함 상세(1.37.1)와 일기의 영상 보기 창(1.37.2)이 함께 씁니다.
 *
 * 서버에 올라간 영상은 [attachmentVideoSource]가 서버 주소와 접속 키로 바꿔 줍니다(2026-12-10 전에는 `appgoodwords://` 주소를
 * 그대로 넘겨 재생되지 않았습니다). 주소는 처음 지을 때 한 번만 겁니다. `update`에서 다시 걸면 화면이 다시 그려질 때마다 영상이
 * 처음으로 돌아갑니다. 열지 못하면 시스템의 "재생할 수 없음" 창 대신 칸 안에 한 줄로 알립니다 — 서버에 닿지 못하면 폰이 30초쯤
 * 다시 이어 보다가 포기하므로 그만큼 걸립니다.
 */
@Composable
internal fun AttachmentVideo(
    uriString: String,
    serverUrl: String,
    apiKey: String,
    modifier: Modifier = Modifier.fillMaxWidth().height(240.dp),
    noticeColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    autoStart: Boolean = false
) {
    val source = remember(uriString, serverUrl, apiKey) { attachmentVideoSource(uriString, serverUrl, apiKey) }
    var failed by remember(source) { mutableStateOf(false) }
    when {
        source == null -> VideoNotice("서버 주소가 없어 서버에 올라간 영상을 열 수 없습니다. 설정에서 서버 주소를 넣어 주세요.", noticeColor)
        failed -> VideoNotice("영상을 열지 못했습니다. 서버에 이어져 있는지 확인해 주세요.", noticeColor)
        else -> key(source) {
            AndroidView(
                modifier = modifier.testTag(detailVideoTag),
                factory = { context ->
                    VideoView(context).apply {
                        val controller = MediaController(context)
                        controller.setAnchorView(this)
                        setMediaController(controller)
                        setOnPreparedListener { mediaPlayer ->
                            mediaPlayer.isLooping = false
                            // 누르기 전에도 첫 장면을 보여 줍니다. 그대로 두면 검은 칸이라 영상이 들어 있는지 알 수 없습니다.
                            if (autoStart) start() else seekTo(1)
                        }
                        setOnErrorListener { _, _, _ ->
                            failed = true
                            true
                        }
                        setVideoURI(Uri.parse(source.uri), source.headers)
                    }
                }
            )
        }
    }
}

@Composable
private fun VideoNotice(text: String, color: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = Modifier.testTag(detailVideoNoticeTag)
    )
}

/**
 * 일기에 붙인 영상을 화면 가득 틉니다(2026-12-10, 1.37.2). 전에는 작은 칸만 있고 눌러도 아무 일이 없었습니다.
 *
 * 사진 보기 창([AttachmentViewerDialog])과 달리 아무 데나 눌러 닫지 않습니다 — 영상 위를 누르는 것은 멈춤·넘기기 막대를
 * 부르는 일입니다. 닫기는 오른쪽 위 단추와 뒤로 가기입니다. 열면 바로 틉니다(보려고 누른 것이라).
 */
@Composable
internal fun VideoViewerDialog(
    uri: String,
    serverUrl: String,
    apiKey: String,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag(videoViewerTag)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                AttachmentVideo(
                    uriString = uri,
                    serverUrl = serverUrl,
                    apiKey = apiKey,
                    modifier = Modifier.fillMaxWidth().height(360.dp),
                    noticeColor = Color.White,
                    autoStart = true
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .safeDrawingPadding()
                    .padding(8.dp)
                    .testTag(videoViewerCloseTag)
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "영상 닫기", tint = Color.White)
            }
        }
    }
}
