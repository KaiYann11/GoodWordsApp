package com.codex.appgoodwords.ui.screen

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.codex.appgoodwords.data.SourceLinks

/**
 * 원문 주소를 브라우저(또는 그 주소를 맡는 앱)로 엽니다. http·https가 아니면 아무것도 하지 않습니다([SourceLinks]).
 * 웹 주소를 맡는다고 밝힌 앱(BROWSABLE)만 고릅니다.
 */
internal fun openSourceLink(context: Context, url: String) {
    val safe = SourceLinks.openableUrl(url) ?: return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safe))
        .addCategory(Intent.CATEGORY_BROWSABLE)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
    }
}
