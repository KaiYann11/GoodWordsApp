package com.codex.appgoodwords

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import com.codex.appgoodwords.ui.AppGoodWordsApp
import com.codex.appgoodwords.ui.AppViewModelFactory
import com.codex.appgoodwords.ui.MainViewModel
import com.codex.appgoodwords.work.AppNotifications

/**
 * [FragmentActivity]를 씁니다. 앱 잠금이 쓰는 BiometricPrompt가 그것을 요구합니다.
 * ComponentActivity의 기능은 그대로입니다(FragmentActivity가 그것을 물려받습니다).
 */
class MainActivity : FragmentActivity() {
    private val viewModel: MainViewModel by viewModels {
        AppViewModelFactory((application as AppGoodWordsApplication).container)
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        handleIncomingIntent(intent)

        setContent {
            AppGoodWordsApp(viewModel = viewModel)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        (application as AppGoodWordsApplication).mainScreenVisible = true
        // 오래 비웠다 돌아오면 글귀를 새로 섞습니다. 화면을 돌린 것과 가르려고 onResume이 아니라
        // onStart에서 봅니다. 잠깐 뜨는 권한 창은 onStop까지 가지 않습니다.
        viewModel.onAppForegrounded()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshConfirmedToday()
        viewModel.refreshRoutineToday()
    }

    override fun onStop() {
        super.onStop()
        (application as AppGoodWordsApplication).mainScreenVisible = false
        viewModel.onAppBackgrounded()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            return
        }
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val sharedText = if (intent?.action == Intent.ACTION_SEND) {
            intent.getStringExtra(Intent.EXTRA_TEXT)
        } else {
            null
        }

        val contentId = intent?.getLongExtra(AppNotifications.extraContentId, 0L) ?: 0L
        val markConfirmed = intent?.getBooleanExtra(AppNotifications.extraMarkConfirmed, false) ?: false
        val recordView = intent?.getBooleanExtra(AppNotifications.extraRecordView, true) ?: true

        viewModel.handleSharedText(sharedText)
        if (intent?.getBooleanExtra(AppNotifications.extraCaptureIdea, false) == true) {
            viewModel.handleCaptureIdeaRequest()
        }
        // 한 번 쓰고 지웁니다. 남겨 두면 화면을 돌릴 때마다 보던 탭에서 홈으로 끌려갑니다.
        if (intent?.getBooleanExtra(AppNotifications.extraOpenDailyCoach, false) == true) {
            intent?.removeExtra(AppNotifications.extraOpenDailyCoach)
            viewModel.handleOpenDailyCoachRequest()
        }
        if (intent?.getBooleanExtra(AppNotifications.extraOpenDailyCoachTalk, false) == true) {
            intent?.removeExtra(AppNotifications.extraOpenDailyCoachTalk)
            viewModel.handleOpenDailyCoachTalkRequest()
        }
        if (intent?.getBooleanExtra(AppNotifications.extraOpenWalk, false) == true) {
            intent?.removeExtra(AppNotifications.extraOpenWalk)
            viewModel.handleOpenWalkRequest()
        }
        // 하루 마무리 알림(사용자가 정함, 2026-11-19)을 눌렀으면 마무리 화면으로.
        if (intent?.getBooleanExtra(AppNotifications.extraOpenDayClose, false) == true) {
            intent?.removeExtra(AppNotifications.extraOpenDayClose)
            viewModel.handleOpenDayCloseRequest()
        }
        val routineId = intent?.getLongExtra(AppNotifications.extraOpenRoutineId, 0L) ?: 0L
        if (routineId > 0L) {
            intent?.removeExtra(AppNotifications.extraOpenRoutineId)
            viewModel.handleOpenRoutineRequest(routineId)
        }
        // 할 일 알람을 누르면 루틴 탭 안의 할 일 칸, 그 할 일로 갑니다(2026-12-09). 전에는 이 값을 읽는 곳이 없어 홈만 열렸습니다.
        val todoId = intent?.getLongExtra(AppNotifications.extraTodoId, 0L) ?: 0L
        if (todoId > 0L) {
            intent?.removeExtra(AppNotifications.extraTodoId)
            viewModel.handleOpenTodoRequest(todoId)
        }
        if (contentId > 0L) {
            viewModel.handleOpenItemRequest(
                itemId = contentId,
                markConfirmed = markConfirmed,
                recordView = recordView
            )
        }
    }
}
