package com.codex.appgoodwords.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "app_good_words_settings")

class SettingsStore(
    private val context: Context
) {
    private object Keys {
        val aiTalkStates = stringPreferencesKey("ai_talk_states")
        val aiSortStates = stringPreferencesKey("ai_sort_states")
        /** 되새김 알림([RecallSettings], 1.43.0). 이 기기에만 둡니다 — 동기화 스냅샷과 백업에 넣지 않습니다. */
        val recallEnabled = booleanPreferencesKey("recall_enabled")
        val recallKinds = stringPreferencesKey("recall_kinds")
        val recallIntervalMinutes = intPreferencesKey("recall_interval_minutes")
        val recallStartHour = intPreferencesKey("recall_start_hour")
        val recallStartMinute = intPreferencesKey("recall_start_minute")
        val recallEndHour = intPreferencesKey("recall_end_hour")
        val recallEndMinute = intPreferencesKey("recall_end_minute")
        /** 최근에 되새김으로 보여 준 기록의 syncId(오래된 것부터, 줄바꿈으로 나눔). 다음 것을 고를 때 되풀이를 피합니다. */
        val recallRecent = stringPreferencesKey("recall_recent")
        val remindersEnabled = booleanPreferencesKey("reminders_enabled")
        val intervalMinutes = intPreferencesKey("interval_minutes")
        val legacyIntervalHours = intPreferencesKey("interval_hours")
        val preferredHour = intPreferencesKey("preferred_hour")
        val preferredMinute = intPreferencesKey("preferred_minute")
        val repeatEndHour = intPreferencesKey("repeat_end_hour")
        val repeatEndMinute = intPreferencesKey("repeat_end_minute")
        val categoryFilter = stringPreferencesKey("category_filter")
        val showOnLaunch = booleanPreferencesKey("show_on_launch")
        val lockScreenVisible = booleanPreferencesKey("lock_screen_visible")
        val notificationSoundEnabled = booleanPreferencesKey("notification_sound_enabled")
        val dailySummaryEnabled = booleanPreferencesKey("daily_summary_enabled")
        val summaryHour = intPreferencesKey("summary_hour")
        val summaryMinute = intPreferencesKey("summary_minute")
        val serverUrl = stringPreferencesKey("server_url")
        val serverApiKey = stringPreferencesKey("server_api_key")
        val widgetContentId = longPreferencesKey("widget_content_id")
        val settingsUpdatedAt = longPreferencesKey("settings_updated_at")
        val autoSyncEnabled = booleanPreferencesKey("auto_sync_enabled")
        val autoSyncIntervalHours = intPreferencesKey("auto_sync_interval_hours")
        val lastSyncAt = longPreferencesKey("last_sync_at")
        /** AI 열쇠는 이 기기에만 둡니다. 동기화 스냅샷과 백업 파일에는 넣지 않습니다. */
        val aiApiKey = stringPreferencesKey("ai_api_key")
        /** Claude 열쇠. OpenAI 열쇠와 자리를 나눠 두어야 공급자를 바꿔도 지워지지 않습니다. */
        val aiAnthropicKey = stringPreferencesKey("ai_anthropic_key")
        val aiProvider = stringPreferencesKey("ai_provider")
        val aiModel = stringPreferencesKey("ai_model")
        /** 생각 깊이([AiEffort]). 1.35.0부터. 없으면 기본입니다. */
        val aiEffort = stringPreferencesKey("ai_effort")
        /**
         * 복사해 둔 물음이 어느 기간의 것인지.
         *
         * 손으로 물어보는 길에서 씁니다. 앱을 나가 채팅창에 붙여넣고 오는 사이에 앱이 꺼질 수
         * 있어, 화면 상태가 아니라 여기에 적어 둡니다. 날짜와 기간만 있으면 그때의 구간을
         * 그대로 다시 계산할 수 있습니다.
         */
        val aiPromptPeriod = stringPreferencesKey("ai_prompt_period")
        val aiPromptDate = stringPreferencesKey("ai_prompt_date")
        val aiSchedule = stringPreferencesKey("ai_schedule")
        val aiHour = intPreferencesKey("ai_hour")
        val aiMinute = intPreferencesKey("ai_minute")
        val aiIncludeDiaryBody = booleanPreferencesKey("ai_include_diary_body")
        val aiIncludeGoals = booleanPreferencesKey("ai_include_goals")
        val aiMoodMap = booleanPreferencesKey("ai_mood_map")
        val aiYearReview = booleanPreferencesKey("ai_year_review")
        val aiLastRunAt = longPreferencesKey("ai_last_run_at")
        val aiLastError = stringPreferencesKey("ai_last_error")
        val aiNudgeEnabled = booleanPreferencesKey("ai_nudge_enabled")
        val aiLastNudgedAt = longPreferencesKey("ai_last_nudged_at")
        /** 오늘 하루를 보고 한마디를 받을지. 값이 드는 길이라 기본은 꺼짐입니다. */
        val aiCoachEnabled = booleanPreferencesKey("ai_coach_enabled")
        /** 하루에 저절로 물을 횟수와 그 사이 틈. 값이 드는 정도는 사람마다 다르게 느낍니다. */
        val aiCoachAskLimit = intPreferencesKey("ai_coach_ask_limit")
        val aiCoachGapMinutes = intPreferencesKey("ai_coach_gap_minutes")
        /** 아직 안 밟은 루틴을 한 줄로 알려 줄지. AI를 부르지 않아 값이 들지 않습니다. */
        val aiCoachNudgeEnabled = booleanPreferencesKey("ai_coach_nudge_enabled")
        /** 앱을 닫아 두어도 주기마다 받아 알릴지. */
        val aiCoachBackground = booleanPreferencesKey("ai_coach_background")
        /**
         * 오늘 받은 한마디와, 오늘 몇 번 물었는지([DailyCoachState]).
         *
         * 글 한 덩어리로 넣습니다. 자정이면 버리는 것이라 레코드로 만들지 않았고,
         * 칸마다 열쇠를 내면 하루짜리 글 때문에 설정이 예닐곱 개 늘어납니다.
         */
        val aiCoachState = stringPreferencesKey("ai_coach_state")
        /**
         * 하루의 축으로 삼을 걸음들. 이름을 쉼표로 이어 둡니다.
         *
         * 이 기기에만 둡니다. 기기를 나눠 쓰는 사람은 폰에서 하루를 밟고 태블릿에서는 돌아보기만
         * 하기도 합니다. 한쪽에서 고른 축이 다른 쪽까지 따라가면 오히려 성가십니다.
         */
        val dailySteps = stringPreferencesKey("daily_steps")
        /** 이 걸음 수를 넘은 날을 걸은 날로 셉니다([Walking]). 하루의 축처럼 이 기기에만 둡니다. */
        val walkGoalSteps = intPreferencesKey("walk_goal_steps")
        /** 하루 마무리를 마친 날(사용자가 정함, 2026-11-19). 이 기기에만 둡니다 — 홈 카드와 알림을 그날은 거둡니다. */
        val dayClosedDate = stringPreferencesKey("day_closed_date")
        /** 화면 밝기(`ThemeMode` 이름 — 사용자가 정함, 2026-12-09). 이 기기에만 둡니다. 없으면 휴대폰을 따릅니다. */
        val themeMode = stringPreferencesKey("theme_mode")
        /** 화면의 색(`ThemePalette` 이름 — 사용자가 정함, 2026-12-17). 밝기처럼 이 기기에만 둡니다. 없으면 기본 파랑입니다. */
        val themePalette = stringPreferencesKey("theme_palette")
        /** 걷기를 하루의 걸음에 한 번 넣었는지([addWalkStepOnce]). 사용자가 뺀 뒤에 다시 넣지 않으려고 둡니다. */
        val walkStepAdded = booleanPreferencesKey("walk_step_added")
        /**
         * [aiModel]을 어느 꼴로 적었는지([AiModels.SCHEME]). 없으면 1.25.x까지 적은 모델 이름이라 읽을 때 옮깁니다
         * ([AiModels.migrateLegacy]). 설정을 한 번 저장하면 옮긴 값과 함께 지금 판이 적힙니다.
         */
        val aiModelScheme = intPreferencesKey("ai_model_scheme")
        /**
         * 1.26.0이 마지막으로 답한 모델 하나를 적던 칸. 이제 칸마다 [aiModelCheck]에 둡니다 — 답을 적을 때 이 칸은 지웁니다.
         */
        val aiLastAnswer = stringPreferencesKey("ai_last_answer")

        /** 공급자마다 받아 둔 모델 목록([AiModelListJson]). 열쇠·서버가 기기마다 달라 이 기기에만 둡니다. */
        fun aiModelList(provider: AiProvider) = stringPreferencesKey("ai_models_" + provider.name.lowercase())
        /** 공급자마다 칸별로 알아 둔 "지금 답하는 모델"([AiModelListJson.encodeCheck]). 이 기기에만 둡니다. */
        fun aiModelCheck(provider: AiProvider) = stringPreferencesKey("ai_model_check_" + provider.name.lowercase())
        /**
         * 목표에 들이는 시간을 재는 타이머([GoalTimer]). **이 기기에만 둡니다** — 재는 것은 이 휴대폰에서 하는 일이고,
         * 남기기를 눌러야 기록이 되어 동기화됩니다.
         */
        val goalTimerGoal = stringPreferencesKey("goal_timer_goal")
        val goalTimerStartedAt = longPreferencesKey("goal_timer_started_at")
        val goalTimerStoppedAt = longPreferencesKey("goal_timer_stopped_at")

        /** 앱 잠금. 비밀번호는 담지 않습니다. 기기에 있는 잠금을 빌려 씁니다. */
        val appLockEnabled = booleanPreferencesKey("app_lock_enabled")
        /**
         * 일기만 따로 거는 잠금.
         *
         * 앱 잠금과 별개입니다. 앱은 열어 두고 쓰면서도 일기는 가리고 싶을 수 있습니다.
         * 폰을 잠깐 건네줄 때 나머지는 보여 줘도 되지만 일기는 아닙니다.
         */
        val diaryLockEnabled = booleanPreferencesKey("diary_lock_enabled")
        val lastSyncError = stringPreferencesKey("last_sync_error")
        /** 서버에서 마지막으로 본 리비전 번호. 다음 동기화에서 "이 뒤에 바뀐 것만" 달라고 씁니다. */
        val serverRev = longPreferencesKey("server_rev")
        /** 이 시각 뒤에 고친 레코드만 서버로 보냅니다. */
        val lastPushAt = longPreferencesKey("last_push_at")
        /** [requestFullPush]를 부를 때마다 오르는 번호. 동기화가 도는 사이에 온 부탁을 알아보는 데 씁니다. */
        val fullPushRequests = longPreferencesKey("full_push_requests")
        /** 서버가 통째로 교체될 때마다 오르는 세대 번호. 다르면 리비전 번호를 믿을 수 없습니다. */
        val serverEpoch = longPreferencesKey("server_epoch")
        /**
         * 안드로이드에 맡겨 받는 중인 설치 파일([AppUpdatePending]). 이 기기에만 둡니다.
         *
         * 받는 동안 앱이 꺼져도 시스템은 계속 받으므로, 다시 켰을 때 이어서 보여 주고 다 받은 것의 해시를 맞춰 볼 값이
         * 있어야 합니다.
         */
        val appUpdatePending = stringPreferencesKey("app_update_pending")
        /**
         * 지난 동기화에서 서버로 올리지 못한 첨부의 수와 까닭. 동기화는 성공해도 사진만 못 갈 수 있어 따로 둡니다.
         * 올리지 못한 것이 없으면 빈 값입니다.
         */
        val attachmentNote = stringPreferencesKey("attachment_note")
    }

    val settingsFlow: Flow<ReminderSettings> = context.dataStore.data.map { preferences ->
        val intervalMinutes = preferences[Keys.intervalMinutes]
            ?: ((preferences[Keys.legacyIntervalHours] ?: 6) * 60)

        ReminderSettings(
            remindersEnabled = preferences[Keys.remindersEnabled] ?: true,
            intervalMinutes = intervalMinutes.coerceAtLeast(ReminderSettings.MIN_INTERVAL_MINUTES),
            preferredHour = preferences[Keys.preferredHour] ?: 9,
            preferredMinute = preferences[Keys.preferredMinute] ?: 0,
            repeatEndHour = preferences[Keys.repeatEndHour] ?: 22,
            repeatEndMinute = preferences[Keys.repeatEndMinute] ?: 0,
            categoryFilter = preferences[Keys.categoryFilter].orEmpty(),
            showOnLaunch = preferences[Keys.showOnLaunch] ?: true,
            lockScreenVisible = preferences[Keys.lockScreenVisible] ?: true,
            notificationSoundEnabled = preferences[Keys.notificationSoundEnabled] ?: true,
            dailySummaryEnabled = preferences[Keys.dailySummaryEnabled] ?: true,
            summaryHour = preferences[Keys.summaryHour] ?: 21,
            summaryMinute = preferences[Keys.summaryMinute] ?: 0
        )
    }

    val serverSyncSettingsFlow: Flow<ServerSyncSettings> = context.dataStore.data.map { preferences ->
        ServerSyncSettings(
            serverUrl = preferences[Keys.serverUrl].orEmpty(),
            apiKey = preferences[Keys.serverApiKey].orEmpty(),
            autoSyncEnabled = preferences[Keys.autoSyncEnabled] ?: false,
            autoSyncIntervalHours = preferences[Keys.autoSyncIntervalHours]
                ?: ServerSyncSettings.DEFAULT_INTERVAL_HOURS
        )
    }

    val aiFeedbackSettingsFlow: Flow<AiFeedbackSettings> = context.dataStore.data.map { preferences ->
        val provider = preferences[Keys.aiProvider].orEmpty().ifBlank { AiProvider.OPENAI.name }
        val storedModel = preferences[Keys.aiModel].orEmpty()
        AiFeedbackSettings(
            provider = provider,
            // 예전 열쇠 자리는 그대로 OpenAI 열쇠로 읽습니다. 이미 넣어 둔 사람이 다시 넣지 않아야 합니다.
            openAiKey = preferences[Keys.aiApiKey].orEmpty(),
            anthropicKey = preferences[Keys.aiAnthropicKey].orEmpty(),
            // 1.25.x까지 적은 이름(`claude-sonnet-5-5`)은 같은 계열의 최신으로 읽습니다(사용자가 고름, 2026-11-25).
            model = if ((preferences[Keys.aiModelScheme] ?: 1) < AiModels.SCHEME) {
                AiModels.migrateLegacy(AiProvider.of(provider), storedModel)
            } else {
                storedModel
            },
            effort = AiEffort.of(preferences[Keys.aiEffort]).let { if (it == AiEffort.DEFAULT) "" else it.name },
            schedule = preferences[Keys.aiSchedule].orEmpty(),
            hour = preferences[Keys.aiHour] ?: AiFeedbackSettings.DEFAULT_HOUR,
            minute = preferences[Keys.aiMinute] ?: 0,
            includeDiaryBody = preferences[Keys.aiIncludeDiaryBody] ?: false,
            includeGoals = preferences[Keys.aiIncludeGoals] ?: false,
            moodMapAi = preferences[Keys.aiMoodMap] ?: false,
            yearReviewAi = preferences[Keys.aiYearReview] ?: false,
            lastRunAt = preferences[Keys.aiLastRunAt] ?: 0L,
            lastError = preferences[Keys.aiLastError].orEmpty(),
            // 알림은 기본으로 켭니다. 오래 뜸해졌다는 것은 알려 주는 편이 낫고, 값도 들지 않습니다.
            nudgeEnabled = preferences[Keys.aiNudgeEnabled] ?: true,
            lastNudgedAt = preferences[Keys.aiLastNudgedAt] ?: 0L,
            // 값이 드는 요청을 저절로 보내는 길이라 켜는 것은 사용자가 정합니다.
            coachEnabled = preferences[Keys.aiCoachEnabled] ?: false,
            coachAskLimit = preferences[Keys.aiCoachAskLimit] ?: AiFeedbackSettings.DEFAULT_ASK_LIMIT,
            coachGapMinutes = preferences[Keys.aiCoachGapMinutes] ?: AiFeedbackSettings.DEFAULT_GAP_MINUTES,
            // 값이 들지 않는 쪽이라 기본으로 켭니다.
            coachNudgeEnabled = preferences[Keys.aiCoachNudgeEnabled] ?: true,
            // 한마디 자체가 기본 꺼짐이라, 켠 사람에게만 해당합니다.
            coachBackground = preferences[Keys.aiCoachBackground] ?: true
        )
    }

    /**
     * 오늘 받은 한마디.
     *
     * 이 기기에만 남습니다. 동기화 스냅샷과 백업 파일에는 담기지 않습니다 —
     * 자정이면 버릴 글이라 기기끼리 맞출 것이 없습니다([DailyCoachState]).
     */
    val dailyCoachStateFlow: Flow<DailyCoachState> = context.dataStore.data.map { preferences ->
        DailyCoachJson.decode(preferences[Keys.aiCoachState].orEmpty())
    }

    suspend fun getDailyCoachState(): DailyCoachState = dailyCoachStateFlow.first()

    /** 안드로이드에 맡겨 받는 중인 설치 파일. 없거나 읽을 수 없으면 null입니다. */
    suspend fun getAppUpdatePending(): AppUpdatePending? =
        AppUpdateJson.decodePending(context.dataStore.data.first()[Keys.appUpdatePending].orEmpty())

    /** null이면 지웁니다. 다 받아 맞춰 보았거나 실패했을 때입니다. */
    suspend fun setAppUpdatePending(pending: AppUpdatePending?) {
        context.dataStore.edit { preferences ->
            if (pending == null) {
                preferences.remove(Keys.appUpdatePending)
            } else {
                preferences[Keys.appUpdatePending] = AppUpdateJson.encodePending(pending)
            }
        }
    }

    suspend fun setDailyCoachState(state: DailyCoachState) {
        context.dataStore.edit { preferences ->
            preferences[Keys.aiCoachState] = DailyCoachJson.encode(state)
        }
    }

    /**
     * 받아 둔 한마디를 읽고 고쳐 쓰는 것을 한 번에 합니다.
     *
     * 따로 읽고 쓰면 그 사이에 다른 쪽이 써 둔 것을 덮습니다 — 한마디를 묻는 몇 분 사이에 보낸 내 말이나 눌러 둔 담기가
     * 묻기 전의 상태로 사라집니다.
     */
    suspend fun updateDailyCoachState(transform: (DailyCoachState) -> DailyCoachState): DailyCoachState {
        var updated = DailyCoachState()
        context.dataStore.edit { preferences ->
            updated = transform(DailyCoachJson.decode(preferences[Keys.aiCoachState].orEmpty()))
            preferences[Keys.aiCoachState] = DailyCoachJson.encode(updated)
        }
        return updated
    }

    val dailyStepsFlow: Flow<List<DailyStep>> = context.dataStore.data.map { preferences ->
        DailyStep.parse(preferences[Keys.dailySteps].orEmpty())
    }

    suspend fun getDailySteps(): List<DailyStep> = dailyStepsFlow.first()

    /**
     * 하루의 축을 바꿉니다.
     *
     * 하나도 안 남기면 카드가 뜻을 잃으므로 그때는 저장하지 않고 되돌립니다. 연속 날수는
     * 어디에도 적혀 있지 않고 기록에서 다시 세므로, 바꾸는 순간 지난 날수도 새 기준이 됩니다.
     */
    suspend fun setDailySteps(steps: List<DailyStep>) {
        val kept = steps.distinct().ifEmpty { DailyStep.DEFAULTS }
        context.dataStore.edit { preferences ->
            preferences[Keys.dailySteps] = DailyStep.store(kept)
        }
    }

    /**
     * 걷기를 하루의 걸음에 **한 번만** 넣습니다(사용자가 정함, 2026-11-07 — "하루의 걸음에 걷기 넣기").
     *
     * 업데이트하자마자 넣지 않고, Health Connect를 처음 잇거나 첫 걷기를 기록할 때 부릅니다. 걸음 기록이 들어오기 전에
     * 넣으면 지난날이 모두 "안 걸은 날"이 되어 점수가 근거 없이 내려갑니다. 사용자가 설정에서 뺀 뒤에는 다시 넣지 않습니다.
     */
    suspend fun addWalkStepOnce() {
        context.dataStore.edit { preferences ->
            if (preferences[Keys.walkStepAdded] == true) return@edit
            preferences[Keys.walkStepAdded] = true
            val steps = DailyStep.parse(preferences[Keys.dailySteps].orEmpty())
            preferences[Keys.dailySteps] = DailyStep.store(DailyStep.withWalk(steps))
        }
    }

    val walkGoalStepsFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[Keys.walkGoalSteps]?.takeIf { it > 0 } ?: Walking.DEFAULT_GOAL_STEPS
    }

    suspend fun getWalkGoalSteps(): Int = walkGoalStepsFlow.first()

    suspend fun setWalkGoalSteps(steps: Int) {
        context.dataStore.edit { preferences ->
            preferences[Keys.walkGoalSteps] = steps.coerceAtLeast(1)
        }
    }

    /**
     * 하루 마무리를 마친 날(`yyyy-MM-dd`, 없으면 빈 글). 동기화하지 않습니다 — 마무리는 이 휴대폰의 저녁 차례이고, 다른 기기에서
     * 마무리했다고 이 휴대폰의 알림을 거두면 모르고 지나갑니다.
     */
    val dayClosedDateFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[Keys.dayClosedDate].orEmpty()
    }

    suspend fun getDayClosedDate(): String = dayClosedDateFlow.first()

    suspend fun setDayClosed(date: java.time.LocalDate) {
        context.dataStore.edit { preferences ->
            preferences[Keys.dayClosedDate] = date.toString()
        }
    }

    /** 화면 밝기의 이름(`ThemeMode.name`). 빈 글이면 휴대폰을 따릅니다 — 읽는 쪽이 `ThemeMode.fromCode`로 바꿉니다. */
    val themeModeFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[Keys.themeMode].orEmpty()
    }

    suspend fun setThemeMode(name: String) {
        context.dataStore.edit { preferences ->
            preferences[Keys.themeMode] = name
        }
    }

    /** 화면의 색 이름(`ThemePalette.name`). 빈 글이면 기본 파랑입니다 — 읽는 쪽이 `ThemePalette.fromCode`로 바꿉니다. */
    val themePaletteFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[Keys.themePalette].orEmpty()
    }

    suspend fun setThemePalette(name: String) {
        context.dataStore.edit { preferences ->
            preferences[Keys.themePalette] = name
        }
    }

    val goalTimerFlow: Flow<GoalTimer?> = context.dataStore.data.map { preferences ->
        val goalSyncId = preferences[Keys.goalTimerGoal].orEmpty()
        val startedAt = preferences[Keys.goalTimerStartedAt] ?: 0L
        if (goalSyncId.isBlank() || startedAt <= 0L) {
            null
        } else {
            GoalTimer(
                goalSyncId = goalSyncId,
                startedAt = startedAt,
                stoppedAt = preferences[Keys.goalTimerStoppedAt]?.takeIf { it >= startedAt }
            )
        }
    }

    /** 재기 시작합니다. 한 번에 하나라, 다른 목표에서 재던 것은 버립니다(화면은 그때 시작을 막습니다). */
    suspend fun startGoalTimer(goalSyncId: String, now: Long) {
        context.dataStore.edit { preferences ->
            preferences[Keys.goalTimerGoal] = goalSyncId
            preferences[Keys.goalTimerStartedAt] = now
            preferences.remove(Keys.goalTimerStoppedAt)
        }
    }

    /** 재기를 끝냅니다. 잰 시간은 남기기 전까지 그대로 둡니다. 재고 있지 않으면 아무것도 하지 않습니다. */
    suspend fun stopGoalTimer(now: Long) {
        context.dataStore.edit { preferences ->
            val startedAt = preferences[Keys.goalTimerStartedAt] ?: return@edit
            if (preferences[Keys.goalTimerStoppedAt] == null) {
                preferences[Keys.goalTimerStoppedAt] = maxOf(now, startedAt)
            }
        }
    }

    suspend fun clearGoalTimer() {
        context.dataStore.edit { preferences ->
            preferences.remove(Keys.goalTimerGoal)
            preferences.remove(Keys.goalTimerStartedAt)
            preferences.remove(Keys.goalTimerStoppedAt)
        }
    }

    /** 분석·검토는 이 기기에만 남습니다. 동기화/내보내기 설정과 별개입니다. */
    val aiTalkStatesFlow: Flow<List<AiTalkState>> = context.dataStore.data.map {
        AiTalk.decode(it[Keys.aiTalkStates].orEmpty())
    }

    suspend fun updateAiTalkStates(change: (List<AiTalkState>) -> List<AiTalkState>) {
        context.dataStore.edit { preferences ->
            val next = change(AiTalk.decode(preferences[Keys.aiTalkStates].orEmpty()))
            // 진행 중인 요청을 새 요청으로 밀어내지 않습니다. start에서 자리 수를 확인합니다.
            preferences[Keys.aiTalkStates] = AiTalk.encode(next)
        }
    }

    val aiSortStatesFlow: Flow<Map<String, AiSortState>> = context.dataStore.data.map {
        AiSort.decode(it[Keys.aiSortStates].orEmpty())
    }

    suspend fun updateAiSortStates(change: (Map<String, AiSortState>) -> Map<String, AiSortState>) {
        context.dataStore.edit { preferences ->
            val before = AiSort.decode(preferences[Keys.aiSortStates].orEmpty())
            preferences[Keys.aiSortStates] = AiSort.encode(AiSort.prune(change(before)))
        }
    }

    val recallSettingsFlow: Flow<RecallSettings> = context.dataStore.data.map { preferences ->
        val defaults = RecallSettings()
        RecallSettings(
            enabled = preferences[Keys.recallEnabled] ?: defaults.enabled,
            kinds = preferences[Keys.recallKinds]?.let(RecallKind::parse) ?: defaults.kinds,
            intervalMinutes = (preferences[Keys.recallIntervalMinutes] ?: defaults.intervalMinutes)
                .coerceAtLeast(RecallSettings.MIN_INTERVAL_MINUTES),
            startHour = preferences[Keys.recallStartHour] ?: defaults.startHour,
            startMinute = preferences[Keys.recallStartMinute] ?: defaults.startMinute,
            endHour = preferences[Keys.recallEndHour] ?: defaults.endHour,
            endMinute = preferences[Keys.recallEndMinute] ?: defaults.endMinute
        )
    }

    suspend fun getRecallSettings(): RecallSettings = recallSettingsFlow.first()

    suspend fun updateRecallSettings(settings: RecallSettings) {
        context.dataStore.edit { preferences ->
            preferences[Keys.recallEnabled] = settings.enabled
            preferences[Keys.recallKinds] = RecallKind.encode(settings.kinds)
            preferences[Keys.recallIntervalMinutes] = settings.effectiveIntervalMinutes
            preferences[Keys.recallStartHour] = settings.startHour
            preferences[Keys.recallStartMinute] = settings.startMinute
            preferences[Keys.recallEndHour] = settings.endHour
            preferences[Keys.recallEndMinute] = settings.endMinute
        }
    }

    suspend fun getRecallRecent(): List<String> =
        context.dataStore.data.first()[Keys.recallRecent].orEmpty().split('\n').filter { it.isNotBlank() }

    /** 보여 준 것을 최근 목록에 더합니다(읽고 고치고 쓰기를 한 번에). */
    suspend fun rememberRecall(syncId: String) {
        context.dataStore.edit { preferences ->
            val before = preferences[Keys.recallRecent].orEmpty().split('\n').filter { it.isNotBlank() }
            preferences[Keys.recallRecent] = Recall.remember(before, syncId).joinToString("\n")
        }
    }

    val appLockEnabledFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[Keys.appLockEnabled] ?: false
    }

    val diaryLockEnabledFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[Keys.diaryLockEnabled] ?: false
    }

    suspend fun setDiaryLockEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences -> preferences[Keys.diaryLockEnabled] = enabled }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences -> preferences[Keys.appLockEnabled] = enabled }
    }

    val syncStatusFlow: Flow<SyncStatus> = context.dataStore.data.map { preferences ->
        SyncStatus(
            lastSyncAt = preferences[Keys.lastSyncAt] ?: 0L,
            lastError = preferences[Keys.lastSyncError].orEmpty(),
            attachmentNote = preferences[Keys.attachmentNote].orEmpty()
        )
    }

    /** 이번 동기화에서 올리지 못한 첨부. 모두 올렸으면 빈 값으로 지웁니다. */
    suspend fun recordAttachmentNote(note: String) {
        context.dataStore.edit { preferences -> preferences[Keys.attachmentNote] = note }
    }

    suspend fun getSettings(): ReminderSettings = settingsFlow.first()

    suspend fun getServerSyncSettings(): ServerSyncSettings = serverSyncSettingsFlow.first()

    suspend fun getAiFeedbackSettings(): AiFeedbackSettings = aiFeedbackSettingsFlow.first()

    suspend fun updateAiFeedbackSettings(settings: AiFeedbackSettings) {
        context.dataStore.edit { preferences ->
            preferences[Keys.aiProvider] = settings.activeProvider.name
            preferences[Keys.aiApiKey] = settings.openAiKey.trim()
            preferences[Keys.aiAnthropicKey] = settings.anthropicKey.trim()
            // 빈 값은 "그 공급자의 기본"이라는 뜻이라 그대로 둡니다.
            preferences[Keys.aiModel] = settings.model.trim()
            // 읽을 때 옮긴 값을 적었으니 다시 옮기지 않습니다. 옮긴 뒤 "다른 모델…"에서 고른 이름을 또 계열로 바꾸면 안 됩니다.
            preferences[Keys.aiModelScheme] = AiModels.SCHEME
            preferences[Keys.aiEffort] = settings.activeEffort.let { if (it == AiEffort.DEFAULT) "" else it.name }
            preferences[Keys.aiSchedule] = settings.schedule
            preferences[Keys.aiHour] = settings.hour.coerceIn(0, 23)
            preferences[Keys.aiMinute] = settings.minute.coerceIn(0, 59)
            preferences[Keys.aiIncludeDiaryBody] = settings.includeDiaryBody
            preferences[Keys.aiIncludeGoals] = settings.includeGoals
            preferences[Keys.aiMoodMap] = settings.moodMapAi
            preferences[Keys.aiYearReview] = settings.yearReviewAi
            preferences[Keys.aiNudgeEnabled] = settings.nudgeEnabled
            preferences[Keys.aiCoachEnabled] = settings.coachEnabled
            preferences[Keys.aiCoachAskLimit] = settings.askLimit
            preferences[Keys.aiCoachGapMinutes] = settings.gapMinutes.toInt()
            preferences[Keys.aiCoachNudgeEnabled] = settings.coachNudgeEnabled
            preferences[Keys.aiCoachBackground] = settings.coachBackground
        }
    }

    /** 공급자마다 받아 둔 모델 목록. 받은 적이 없으면 빈 목록입니다(그때는 [AiProvider.builtInModels]로 버팁니다). */
    val aiModelListsFlow: Flow<Map<AiProvider, AiModelList>> = context.dataStore.data.map { preferences ->
        AiProvider.entries.associateWith { AiModelListJson.decode(preferences[Keys.aiModelList(it)]) }
    }

    suspend fun getAiModelList(provider: AiProvider): AiModelList =
        AiModelListJson.decode(context.dataStore.data.first()[Keys.aiModelList(provider)])

    suspend fun saveAiModelList(provider: AiProvider, list: AiModelList) {
        context.dataStore.edit { preferences -> preferences[Keys.aiModelList(provider)] = AiModelListJson.encode(list) }
    }

    /** 공급자마다 칸별로 알아 둔 "지금 답하는 모델"(설정 → AI). 알아 둔 것이 없으면 빈 [AiModelCheck]입니다. */
    val aiModelChecksFlow: Flow<Map<AiProvider, AiModelCheck>> = context.dataStore.data.map { preferences ->
        AiProvider.entries.associateWith { AiModelListJson.decodeCheck(preferences[Keys.aiModelCheck(it)]) }
    }

    suspend fun getAiModelCheck(provider: AiProvider): AiModelCheck =
        AiModelListJson.decodeCheck(context.dataStore.data.first()[Keys.aiModelCheck(provider)])

    /**
     * 알아 둔 이름을 고칩니다. 읽고 고치고 쓰는 것을 한 번에 합니다 — "모델 정보 받아오기"가 몇 초 도는 사이에 AI가 답해
     * 이름을 적어도 서로 덮어쓰지 않습니다.
     */
    suspend fun updateAiModelCheck(provider: AiProvider, transform: (AiModelCheck) -> AiModelCheck) {
        context.dataStore.edit { preferences ->
            val key = Keys.aiModelCheck(provider)
            preferences[key] = AiModelListJson.encodeCheck(transform(AiModelListJson.decodeCheck(preferences[key])))
            preferences.remove(Keys.aiLastAnswer)
        }
    }

    /** AI가 [model]로 답했습니다 — [choice] 칸의 이름을 그것으로 고쳐 둡니다. */
    suspend fun recordAiAnswer(provider: AiProvider, choice: String, model: String) {
        updateAiModelCheck(provider) { it.withAnswer(choice.trim(), model.trim()) }
    }

    /**
     * 복사해 둔 물음.
     *
     * 붙여넣은 답을 저장할 때 "언제부터 언제까지를 보고 쓴 글인지"가 있어야 합니다.
     * 화면 상태로 들고 있으면, 채팅 앱에 다녀오는 사이에 앱이 꺼졌을 때 사라집니다.
     */
    val pendingGrowthPromptFlow: Flow<PendingGrowthPrompt?> = context.dataStore.data.map { preferences ->
        val date = preferences[Keys.aiPromptDate].orEmpty()
        val copiedOn = runCatching { LocalDate.parse(date) }.getOrNull() ?: return@map null
        PendingGrowthPrompt(
            period = ReportPeriod.of(preferences[Keys.aiPromptPeriod]),
            copiedOn = copiedOn
        )
    }

    suspend fun getPendingGrowthPrompt(): PendingGrowthPrompt? = pendingGrowthPromptFlow.first()

    suspend fun setPendingGrowthPrompt(period: ReportPeriod, copiedOn: LocalDate) {
        context.dataStore.edit { preferences ->
            preferences[Keys.aiPromptPeriod] = period.name
            preferences[Keys.aiPromptDate] = copiedOn.toString()
        }
    }

    /** 답을 받아 적었으면 지웁니다. 남겨 두면 다음에 붙여넣는 답까지 옛 구간으로 들어갑니다. */
    suspend fun clearPendingGrowthPrompt() {
        context.dataStore.edit { preferences ->
            preferences.remove(Keys.aiPromptPeriod)
            preferences.remove(Keys.aiPromptDate)
        }
    }

    /** 만들어 본 결과. 배경에서 돌다 실패하면 화면에 뜨지 않아 여기에 남깁니다. */
    suspend fun recordAiFeedbackResult(runAt: Long, error: String) {
        context.dataStore.edit { preferences ->
            preferences[Keys.aiLastRunAt] = runAt
            preferences[Keys.aiLastError] = error
        }
    }

    /** 오래 뜸하다고 알린 시각. 한 번 알린 뒤에는 이 값을 보고 쉽니다. */
    suspend fun recordGrowthNudge(nudgedAt: Long) {
        context.dataStore.edit { preferences ->
            preferences[Keys.aiLastNudgedAt] = nudgedAt
        }
    }

    /** 설정은 레코드가 아니라 한 덩어리여서, 병합에서 최근에 손댄 쪽을 고르려면 시각이 필요하다. */
    suspend fun getSettingsUpdatedAt(): Long = context.dataStore.data.first()[Keys.settingsUpdatedAt] ?: 0L

    /** 서버에서 받은 설정을 되쓸 때는 원래 시각을 유지해야 병합이 무한히 뒤집히지 않는다. */
    suspend fun updateSettings(settings: ReminderSettings, updatedAt: Long) {
        updateSettings(settings)
        context.dataStore.edit { preferences ->
            preferences[Keys.settingsUpdatedAt] = updatedAt
        }
    }

    suspend fun updateSettings(settings: ReminderSettings) {
        context.dataStore.edit { preferences ->
            preferences[Keys.settingsUpdatedAt] = System.currentTimeMillis()
            preferences[Keys.remindersEnabled] = settings.remindersEnabled
            preferences[Keys.intervalMinutes] = settings.effectiveIntervalMinutes
            preferences[Keys.preferredHour] = settings.preferredHour
            preferences[Keys.preferredMinute] = settings.preferredMinute
            preferences[Keys.repeatEndHour] = settings.repeatEndHour
            preferences[Keys.repeatEndMinute] = settings.repeatEndMinute
            preferences[Keys.categoryFilter] = settings.categoryFilter
            preferences[Keys.showOnLaunch] = settings.showOnLaunch
            preferences[Keys.lockScreenVisible] = settings.lockScreenVisible
            preferences[Keys.notificationSoundEnabled] = settings.notificationSoundEnabled
            preferences[Keys.dailySummaryEnabled] = settings.dailySummaryEnabled
            preferences[Keys.summaryHour] = settings.summaryHour
            preferences[Keys.summaryMinute] = settings.summaryMinute
        }
    }

    /**
     * 지금의 글귀 — 위젯이 보여 주는 항목. 0이면 아직 고른 항목이 없다는 뜻이다.
     *
     * 홈 맨 위의 글귀도 이것을 봅니다. 알림이 오면 위젯이 그 글귀로 바뀌고([com.codex.appgoodwords.work.QuoteReminderWorker]),
     * 홈·위젯 어느 쪽에서 "다음 글귀"를 눌러도 같은 자리가 바뀌어 셋이 늘 같은 글귀를 말합니다.
     */
    val widgetContentIdFlow: Flow<Long> = context.dataStore.data.map { preferences ->
        preferences[Keys.widgetContentId] ?: 0L
    }

    suspend fun getWidgetContentId(): Long = widgetContentIdFlow.first()

    suspend fun setWidgetContentId(itemId: Long) {
        context.dataStore.edit { preferences ->
            preferences[Keys.widgetContentId] = itemId
        }
    }

    suspend fun updateServerSyncSettings(settings: ServerSyncSettings) {
        context.dataStore.edit { preferences ->
            val url = settings.serverUrl.trim()
            // 다른 서버의 리비전 번호를 그대로 쓰면 안 바뀐 것처럼 보여 아무것도 못 받습니다.
            if (preferences[Keys.serverUrl] != url) {
                preferences[Keys.serverRev] = 0L
                preferences[Keys.serverEpoch] = 0L
                preferences[Keys.lastPushAt] = 0L
            }
            preferences[Keys.serverUrl] = url
            preferences[Keys.serverApiKey] = settings.apiKey.trim()
            preferences[Keys.autoSyncEnabled] = settings.autoSyncEnabled
            preferences[Keys.autoSyncIntervalHours] = settings.effectiveIntervalHours
        }
    }

    suspend fun recordSyncResult(syncedAt: Long, error: String) {
        context.dataStore.edit { preferences ->
            preferences[Keys.lastSyncAt] = syncedAt
            preferences[Keys.lastSyncError] = error
        }
    }

    /**
     * 서버와 어디까지 맞췄는지 적어 둡니다.
     *
     * 0이면 아직 한 번도 못 맞춘 것이라, 다음 동기화는 전체를 주고받습니다.
     * 서버 주소를 바꾸면 다른 서버의 번호를 그대로 쓸 수 없으므로 [clearSyncCursor]로 지웁니다.
     */
    suspend fun getSyncCursor(): SyncCursor {
        val preferences = context.dataStore.data.first()
        return SyncCursor(
            serverRev = preferences[Keys.serverRev] ?: 0L,
            serverEpoch = preferences[Keys.serverEpoch] ?: 0L,
            lastPushAt = preferences[Keys.lastPushAt] ?: 0L,
            fullPushRequests = preferences[Keys.fullPushRequests] ?: 0L
        )
    }

    /**
     * [cursor]는 동기화를 시작할 때 읽은 [SyncCursor.fullPushRequests]를 들고 와야 합니다. 그 사이에 [requestFullPush]가
     * 불렸으면(동기화 도중 지난날 체크를 적음) 보낸 시각을 적지 않고 0으로 둡니다 — 그 체크는 이번 스냅샷에 없었을 수
     * 있고, 시각이 지난날이라 다음 "바뀐 것만"에도 잡히지 않습니다.
     */
    suspend fun updateSyncCursor(cursor: SyncCursor) {
        context.dataStore.edit { preferences ->
            preferences[Keys.serverRev] = cursor.serverRev
            preferences[Keys.serverEpoch] = cursor.serverEpoch
            val askedMeanwhile = (preferences[Keys.fullPushRequests] ?: 0L) != cursor.fullPushRequests
            preferences[Keys.lastPushAt] = if (askedMeanwhile) 0L else cursor.lastPushAt
        }
    }

    suspend fun clearSyncCursor() = updateSyncCursor(SyncCursor())

    /**
     * 다음 동기화에서 이 기기의 기록을 한 번 통째로 보내게 합니다. 받을 쪽 번호(serverRev)는 그대로 둡니다.
     *
     * 지난 시각으로 새로 적은 기록(루틴 합치기로 옮겨 적은 체크, 요일 알약으로 지난날에 적은 체크)은 "이 시각 뒤에 바뀐 것"에
     * 잡히지 않아 서버에 가지 않습니다. 동기화가 도는 중에 불려도 그 동기화가 부탁을 지우지 않습니다([updateSyncCursor]).
     */
    suspend fun requestFullPush() {
        context.dataStore.edit { preferences ->
            preferences[Keys.lastPushAt] = 0L
            preferences[Keys.fullPushRequests] = (preferences[Keys.fullPushRequests] ?: 0L) + 1
        }
    }
}

/** 서버와 어디까지 맞췄는지. */
data class SyncCursor(
    /** 서버에서 마지막으로 본 리비전 번호. */
    val serverRev: Long = 0L,
    /** 그 번호가 어느 세대의 것인지. 서버가 통째로 교체되면 세대가 올라 번호는 뜻을 잃습니다. */
    val serverEpoch: Long = 0L,
    /**
     * 이 시각까지의 변경은 이미 보냈습니다.
     *
     * 이 기기의 시계로만 재는 값입니다. 다른 기기의 시계와 비교하지 않으므로 시차가 있어도 안전합니다.
     */
    val lastPushAt: Long = 0L,
    /** 읽은 때의 [SettingsStore.requestFullPush] 횟수. 동기화가 끝날 때 그 사이에 부탁이 왔는지 봅니다. */
    val fullPushRequests: Long = 0L
) {
    val isFresh: Boolean
        get() = serverRev <= 0L
}
