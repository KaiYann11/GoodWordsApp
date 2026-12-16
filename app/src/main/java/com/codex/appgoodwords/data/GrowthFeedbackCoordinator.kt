package com.codex.appgoodwords.data

import java.time.LocalDate

/**
 * 기록을 추려 AI에게 묻고, 받은 글을 저장하기까지.
 *
 * 화면과 배경 작업이 같은 길을 쓰게 하려고 한곳에 모았습니다. 수동으로 누르든 주기가 돌아와
 * 저절로 돌든, 무엇이 나가고 무엇이 저장되는지가 같아야 합니다.
 */
class GrowthFeedbackCoordinator(
    private val database: AppDatabase,
    private val settingsStore: SettingsStore,
    private val client: AiFeedbackClient = AiFeedbackClient(),
    private val models: AiModelRepository = AiModelRepository(settingsStore, client)
) {
    /**
     * 보내기 전에 무엇이 나가는지 보여 주기 위한 미리 보기.
     *
     * 실제로 보내는 글과 **같은 함수**로 만듭니다. 미리 보기만 따로 만들면
     * 화면에 보이는 것과 나가는 것이 언젠가 어긋납니다.
     *
     * 이 글은 그대로 복사해 채팅창에 붙여넣을 수도 있습니다. 그래서 일러 주는 말까지
     * 함께 보여 줍니다. 답의 형식을 정하는 것이 그 말이라, 빠뜨리면 읽어 낼 수 없는 답이 옵니다.
     */
    suspend fun preview(period: ReportPeriod, today: LocalDate = LocalDate.now()): String {
        val aiSettings = settingsStore.getAiFeedbackSettings()
        return GrowthPrompt.chatPrompt(buildDigest(period, today, aiSettings.includeDiaryBody, aiSettings.includeGoals))
    }

    /**
     * 물음을 복사해 갔다고 적어 둡니다.
     *
     * 돌아와 답을 붙여넣을 때 어느 구간을 보고 쓴 글인지 알아야 합니다. 채팅 앱에 다녀오는
     * 사이 앱이 꺼질 수 있어 화면이 아니라 설정에 남깁니다.
     */
    suspend fun markPromptCopied(period: ReportPeriod, today: LocalDate = LocalDate.now()) {
        settingsStore.setPendingGrowthPrompt(period, today)
    }

    suspend fun pendingPrompt(): PendingGrowthPrompt? = settingsStore.getPendingGrowthPrompt()

    /**
     * 채팅창에서 받아 온 답을 그대로 받아 한 편으로 적습니다.
     *
     * AI에 연결하지 못하는 자리를 위한 길입니다. 앱이 못 부를 뿐이지 사용자는 자기 계정으로
     * 얼마든지 물어볼 수 있는데, 그렇게 받은 답을 앱에 남길 방법이 없었습니다.
     *
     * **형식이 어긋나도 버리지 않습니다.** 사람이 직접 옮겨 온 글입니다. 갈래를 나눠 읽지
     * 못하면 통째로 가이드에 담아 둡니다. 못 읽었다며 되돌려 주면 사용자가 받아 온 답이
     * 그 자리에서 사라집니다.
     *
     * @throws IllegalStateException 붙여넣은 글이 비어 있을 때
     */
    suspend fun saveManualAnswer(
        rawText: String,
        today: LocalDate = LocalDate.now()
    ): GrowthReportEntity {
        val trimmed = rawText.trim()
        check(trimmed.isNotBlank()) { "붙여넣은 답이 비어 있습니다." }

        val pending = settingsStore.getPendingGrowthPrompt()
        val period = pending?.period ?: ReportPeriod.MANUAL
        val from = pending?.from ?: today.minusDays((period.days - 1).toLong())
        val to = pending?.to ?: today

        val parsed = GrowthReportParser.parse(
            rawText = trimmed,
            period = period,
            periodStart = from.toString(),
            periodEnd = to.toString(),
            model = MANUAL_MODEL
        )
        val report = parsed ?: GrowthReportEntity(
            period = period.name,
            periodStart = from.toString(),
            periodEnd = to.toString(),
            model = MANUAL_MODEL,
            guide = trimmed.take(MANUAL_ANSWER_LIMIT)
        )

        val id = database.growthReportDao().insert(report)
        settingsStore.clearPendingGrowthPrompt()
        settingsStore.recordAiFeedbackResult(runAt = System.currentTimeMillis(), error = "")
        return report.copy(id = id)
    }

    /**
     * 피드백 한 편을 만들어 저장합니다.
     *
     * @throws IllegalStateException 돌아볼 기록이 없거나, 답을 읽어 내지 못했을 때
     */
    suspend fun generate(
        period: ReportPeriod,
        today: LocalDate = LocalDate.now()
    ): GrowthReportEntity {
        val aiSettings = settingsStore.getAiFeedbackSettings()
        val syncSettings = settingsStore.getServerSyncSettings()
        val digest = buildDigest(period, today, aiSettings.includeDiaryBody, aiSettings.includeGoals)
        check(!digest.isEmpty) {
            "돌아볼 기록이 아직 없습니다. 루틴을 밟거나 일기를 남긴 뒤에 다시 눌러 주세요."
        }

        val requested = models.requestModel(aiSettings)
        val answer = try {
            client.ask(
                system = GrowthPrompt.systemPrompt(),
                user = GrowthPrompt.userPrompt(digest),
                model = requested,
                aiSettings = aiSettings,
                syncSettings = syncSettings
            )
        } catch (failure: Exception) {
            settingsStore.recordAiFeedbackResult(
                runAt = settingsStore.getAiFeedbackSettings().lastRunAt,
                error = failure.message ?: "AI 피드백을 받지 못했습니다."
            )
            throw failure
        }

        models.recordAnswer(aiSettings, answer)
        val report = GrowthReportParser.parse(
            rawText = answer.text,
            period = period,
            periodStart = digest.from.toString(),
            periodEnd = digest.to.toString(),
            // "Sonnet 최신"·CLI 기본으로 물으면 보낸 이름에 세대가 없어, 답한 쪽이 알려 준 이름을 남깁니다.
            model = aiSettings.reportModel(answered = answer.model, requested = requested)
        )
        if (report == null) {
            val message = "AI가 보낸 답을 읽지 못했습니다. 잠시 뒤 다시 시도해 주세요."
            settingsStore.recordAiFeedbackResult(
                runAt = settingsStore.getAiFeedbackSettings().lastRunAt,
                error = message
            )
            error(message)
        }

        val id = database.growthReportDao().insert(report)
        settingsStore.recordAiFeedbackResult(runAt = System.currentTimeMillis(), error = "")
        return report.copy(id = id)
    }

    /** 주기가 돌아왔는지. 배경 작업이 하루에 여러 번 깨어나도 한 번만 만듭니다. */
    suspend fun isDue(today: LocalDate = LocalDate.now()): Boolean =
        settingsStore.getAiFeedbackSettings().isDue(System.currentTimeMillis(), today)

    /**
     * 'AI에게 말하기' 멘토가 볼 기록([MentorPrompt]). 돌아보기와 **같은 묶음 함수**로 최근 7일을 추립니다 — 무엇이 어떻게
     * 줄어 나가는지가 두 자리에서 같아야 합니다. 이상향·목표·롤모델과 일기 본문은 돌아보기 스위치를 따릅니다(사용자가 정함, 2026-12-16).
     */
    suspend fun mentorContext(today: LocalDate = LocalDate.now()): MentorContext {
        val ai = settingsStore.getAiFeedbackSettings()
        val items = database.contentItemDao().getAll()
        return MentorContext(today, buildDigest(ReportPeriod.WEEKLY, today, ai.includeDiaryBody, ai.includeGoals),
            MentorPrompt.ruleLines(items, ContentType.PRINCIPLE), MentorPrompt.ruleLines(items, ContentType.NOT_TO_DO),
            ai.includeGoals, ai.includeDiaryBody)
    }

    private suspend fun buildDigest(
        period: ReportPeriod,
        today: LocalDate,
        includeDiaryBody: Boolean,
        includeGoals: Boolean
    ): GrowthDigest = GrowthPrompt.digest(
        period = period,
        today = today,
        routines = database.routineDao().getAll(),
        routineChecks = database.routineCheckDao().getAll(),
        todos = database.todoDao().getAll(),
        diaries = database.diaryDao().getAll(),
        items = database.contentItemDao().getAll(),
        events = database.exposureEventDao().getAll(),
        books = database.bookDao().getAll(),
        moodLogs = database.moodLogDao().getAll(),
        includeDiaryBody = includeDiaryBody,
        // 지난번에 권한 것을 함께 실어야 고리가 닫힙니다. 이것이 없으면 매번 처음 만난 사람처럼
        // 말하고, 사용자는 같은 조언을 몇 번이고 다시 받습니다.
        previousReport = database.growthReportDao().getLatest(),
        includeGoals = includeGoals,
        // 걷기는 숫자만 갑니다(사용자가 정함, 2026-11-07). 걷는 중인 길은 아직 기록이 아닙니다.
        walkRecords = WalkRecords(
            stepCounts = database.stepCountDao().getAll(),
            walks = database.walkDao().getFinished(),
            goalSteps = settingsStore.getWalkGoalSteps()
        ),
        // 목표를 보내지 않으면 들인 시간도 읽지 않습니다.
        goalTimeLogs = if (includeGoals) database.goalTimeLogDao().getAll() else emptyList(),
        // 하루 돌아보기의 [어제와 견준 것]이 편 책의 수를 셉니다(하루 점수와 같은 셈).
        readingLogs = if (period == ReportPeriod.DAILY) database.bookReadingLogDao().getAll() else emptyList(),
        // 글귀에 적은 메모는 이 기간에 적은 것만 실립니다(사용자가 정함, 2026-12-11 — 하루 돌아보기는 그날 것만).
        contentMemos = database.contentMemoDao().getAll()
    )

    companion object {
        /** 손으로 옮겨 온 답. 어느 모델이 썼는지는 앱이 알 수 없어 이렇게 적어 둡니다. */
        const val MANUAL_MODEL = "직접 붙여넣음"

        /** 갈래를 나눠 읽지 못했을 때 통째로 담아 두는 글자 수. */
        const val MANUAL_ANSWER_LIMIT = 4000
    }
}
