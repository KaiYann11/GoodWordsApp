# AppGoodWords — 작업 지침

글귀를 모아 다시 만나게 하고, 하루를 쌓고 돌아보는 Android 앱(`app/` — Kotlin·Compose·Room·WorkManager·Glance)과,
여러 기기가 같은 데이터를 쓰게 하는 Node 서버·웹(`server/` — 표준 라이브러리만)입니다.

**여기에는 코드를 읽어도 알 수 없는 것만 둡니다** — 명령, 일하는 자리, 어겼을 때 **조용히** 망가지는 제약.
규칙의 이유는 그 규칙을 지키는 코드의 주석에 있습니다.

| 문서 | 담는 것 |
|---|---|
| `AGENTS.md` | 명령·환경·제약 (`CLAUDE.md`는 이 파일을 가리키기만 합니다) |
| `MANUAL.md` | 사람이 앱과 서버를 쓰는 법 |
| `server/README.md` | 서버 운용, 동기화 규약, REST API |
| `BACKLOG.md` | 남은 일과 미룬 이유 |

**지금 상태는 문서가 아니라 저장소에서 봅니다** — 앱 버전은 `app/build.gradle.kts`, 동기화 형식은 `AppDataJson.schemaVersion`과
서버 `/api/health`의 `schemaVersion`, 무엇을 언제 올렸는지는 `git log`(게시 커밋 제목 `X.Y.Z / versionCode N 게시`),
**무엇을 어떻게 검증했는지는 커밋 메시지**입니다. `captures/`는 커밋되지 않습니다.

## 일하는 자리

- **운영 서버는 맥미니입니다.** launchd(`~/Library/LaunchAgents/com.appgoodwords.server.plist`)가 **이 저장소 폴더의**
  `server/`를 띄우고, DB·첨부는 `~/Library/Application Support/AppGoodWordsServer`에 있습니다. 휴대폰은 Tailscale Serve
  HTTPS(443 → 127.0.0.1:8765)로 붙습니다.
  - **이 폴더에서 브랜치를 바꾸거나 서버 코드를 고친 채로 두지 마세요.** launchd가 서버를 다시 띄우는 순간 그 코드가
    운영에 올라갑니다. 서버를 고칠 때는 `git worktree`로 옆 폴더에서 합니다.
  - 스키마를 바꿔 게시했으면 서버를 새 코드로 다시 띄웁니다: `launchctl kickstart -k gui/$(id -u)/com.appgoodwords.server`.
    `schemaVersion`이 다르면 앱이 동기화를 막습니다. 띄우기 전에 DB를 같은 폴더 `backups/`(700)에
    `app-good-words.db.json.before-<판>-<시각>`으로 떠 두고, 뒤에 `/api/health`의 `schemaVersion`과 종류별 레코드 수를 대조합니다.
- **빌드와 에뮬레이터는 윈도우 데스크톱입니다.** 맥에는 JDK·Android SDK와 디버그 서명 열쇠가 없습니다(맥에서 빌드한
  APK는 덮어 설치되지 않습니다). worktree `C:/coding/ChatGPT/AppGoodWords-ollama`, AVD `AppGoodWords_API_35`.
  - 원격 실행은 Orca(`orca terminal create --environment win-desktop`), 보낼 파일은 `tailscale file cp … <윈도우 기기 이름>:`
    (윈도우의 Downloads로 갑니다). 맥으로 돌려받을 파일은 맥의 Downloads를 읽을 수 없으니 일회용 받는 곳(토큰을 보는 PUT
    서버를 127.0.0.1에 띄우고 `tailscale serve --bg --https=8444`)으로 받고, 끝나면 내립니다.
  - PowerShell에서 Gradle은 `Start-Process cmd.exe … -PassThru` + `WaitForExit`로 부릅니다. 감싸 부르면 데몬이 출력 관을
    물고 있어 끝나지 않습니다. ADB 첫 실행의 daemon 시작 안내는 PowerShell 5.1의 `ErrorActionPreference=Stop`에서 오류로 처리될 수 있습니다.
    에뮬레이터 대기 전에 ADB를 시작하고, 준비 확인은 종료 코드와 `sys.boot_completed` 값으로 판단합니다.
- **GitHub 쓰기(푸시·PR·머지)는 윈도우 저장소** `C:/coding/ChatGPT/AppGoodWords`의 `gh api`로 합니다. 맥의 `gh`는
  로그인되어 있지 않고, 맥은 `git fetch`(읽기)만 됩니다.

## 빌드와 테스트

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug assembleDebugAndroidTest   # 게시하는 것은 디버그 APK
.\gradlew.bat assembleRelease                                            # R8·lintVital 확인
node --test server/tests/server.test.mjs server/tests/transport.test.mjs server/tests/web.test.mjs server/tests/publish.test.mjs
```

새 서버 시험 파일을 만들면 위 줄에 더합니다. **실패·건너뜀이 0인지** 봅니다.

## 계측 테스트 (에뮬레이터)

- **실기기가 붙어 있으면 `connectedDebugAndroidTest`를 쓰지 마세요** — 붙은 기기 전부에서 돌고 끝난 뒤 앱을 지웁니다
  (사용자 DB가 사라집니다). `adb -s emulator-5554`로 두 APK를 설치하고 `am instrument -w -e class …`로 부릅니다.
  `assembleDebugAndroidTest`는 앱 APK를 다시 싸지 않으니 **둘 다 빌드해 둘 다 설치합니다.**
- 종류별로 나눠 부릅니다(한 번에 돌리면 에뮬레이터가 죽습니다). **묶음 사이에 `pm clear`**, 그 뒤 **알림 권한을 도로 줍니다**
  (`pm grant com.codex.appgoodwords android.permission.POST_NOTIFICATIONS` — 없으면 권한 창이 덮어 "No compose hierarchies found").
- **앱↔서버 시험은 운영과 분리된 HTTPS 시험 서버로** — `-e testServerUrl https://<맥>.ts.net:8443 -e testServerApiKey <가짜 키>`.
  주소를 빼면 그 시험이 건너뜁니다. 시험 서버는 고친 서버 코드로 띄웁니다:
  `node server/app_good_words_server.mjs --host 127.0.0.1 --port 18875 --db <임시 파일>` + `tailscale serve --bg --https=8443 18875`
  (끝나면 `--https=8443 off`. 운영 443은 그대로). AI는 `APP_GOOD_WORDS_OLLAMA_URL`로 답 시간을 정한 가짜 Ollama를 붙이면 됩니다.
- 에뮬레이터는 **`-dns-server 100.100.100.100`**으로 띄웁니다(`*.ts.net`을 풀려면). 그러면 바깥 이름이 안 풀려 망 검증이
  실패하고 망을 조건으로 건 일꾼이 영영 돌지 않으니, `settings put global captive_portal_mode 0`·`captive_portal_detection_enabled 0`
  뒤 와이파이·데이터를 껐다 켭니다. 인증서 검증을 끄거나 평문·시험 CA 예외를 넣지 않습니다.
- 자판으로 한글을 칠 수 없습니다(`adb shell input text`). 눌러 보기에서 적는 내용은 영어로 씁니다.
- 눌러 보기 스크립트는 **누르기 전마다 좌표를 다시 읽습니다.** 하나를 고르면 안내 줄이 사라지는 식으로 화면이 움직여, 옛 좌표는
  빈 곳을 누르고 화면은 그대로입니다. 밀어 넘긴 직후의 누름은 넘김만 멈추니 2~3초 기다립니다. 보내기·저장은 누른 뒤 칸이 비었는지나
  저장된 상태로 확인합니다(자판에 깔린 단추를 누르면 자판이 받습니다).
- **서버와 병합**은 확인 창(**병합**)을 한 번 더 누릅니다. 누르지 않아도 스크립트는 그냥 지나가니, 병합했는지는 시험 서버의 DB로 봅니다.
- 에뮬레이터 시간대는 UTC입니다(맥·서버는 KST). 한마디가 낮에도 "새벽"이라 말할 수 있고, 한국 시각 오전 9시 전에는 앱의 "오늘"이
  서버의 어제라 날짜를 견주는 확인이 어긋납니다.
- `*AiIntegrationTest`는 시험 서버를 거쳐 그 PC의 진짜 `claude`·`codex`를 부릅니다. 사용 한도에 걸리면 "usage limit"으로
  떨어집니다(계정 전체라 모든 모델이 막힙니다) — 코드 탓이 아니니 커밋 메시지에 그대로 적고, 풀린 뒤 그 클래스만 다시 돌립니다.

## 게시

1. 게시할 사용자 변경 내용은 `ui/screen/UpdateHistoryScreen.kt`의 `releaseNotes`에 버전별로 추가합니다. 앱 설정의 업데이트 이력에서 오프라인으로 읽습니다.
2. 기능 커밋 뒤에 `versionCode`·`versionName`만 올린 **게시 커밋**(`X.Y.Z / versionCode N 게시`)을 둡니다.
3. 윈도우에서 그 커밋으로 `assembleDebug` — 서명 인증서 SHA-256이 지난 판과 같아야 덮어 설치됩니다(`apksigner verify --print-certs`).
4. PR을 머지하고, 맥 `main`의 파일 트리가 빌드한 트리와 같은지 본 뒤 `node server/publish_update.mjs --apk <app-debug.apk>`
   (`output-metadata.json`이 APK 옆에 있어야 합니다). 게시 규칙은 이 파일 한 곳에 있습니다(`publish_update.ps1`은 부르기만).
5. 휴대폰이 받는 길 그대로 `/update/latest.json`과 APK를 받아 **해시를 맞춰 보는 것까지**가 게시입니다.

- **운영 서버에는 시험 데이터를 넣지 않습니다.** 서버 프로세스를 작업 세션의 자식으로 띄우지 않습니다(세션과 함께 죽습니다).
- launchd는 PATH를 거의 비워 넘깁니다 — plist의 `PATH`·`run_server.sh`의 찾기·서버 `extraCliDirs`가 `node`와 CLI를 찾습니다.
  서버는 윈도우(`run_server.cmd`·`%LOCALAPPDATA%\AppGoodWordsServer` 설치본)에서도 돌아야 하니 새 도구는 Node로 씁니다.

## 실기기를 건드릴 때

**설치하기 전에 DB를 빼 둡니다**(`adb exec-out run-as com.codex.appgoodwords cat databases/app-good-words.db > backup.db`).
마이그레이션이 틀리면 `fallbackToDestructiveMigration()`이 조용히 전부 지웁니다. 설치 뒤 `user_version`과 레코드 수를 대조합니다
(기기에 `sqlite3`가 없어 에뮬레이터에서 셉니다. Git Bash는 `MSYS_NO_PATHCONV=1`).

## 윈도우에서 조심할 것

- **PowerShell로 소스를 일괄 치환하지 마세요** — 5.1은 UTF-8을 ANSI로 읽어 한글이 전부 깨집니다. 편집 도구로 고칩니다.
- **한글이 든 `.ps1`은 UTF-8 BOM**으로 저장합니다(없으면 파싱부터 어긋납니다).
- **`Invoke-RestMethod -Body`에 한글을 쓰지 마세요**(ANSI로 나갑니다). 확인용 요청은 ASCII로.

## 비밀

- 서명 정보(`keystore.properties`·`*.jks`), AI 열쇠, 서버 접속 키, 페어링 링크, Tailscale 이름·IP는 커밋·PR·문서·로그에
  넣지 않습니다. 열쇠는 기기(`SettingsStore`)나 서버 환경 변수에만 둡니다.
- **AI에게도 보이지 않게 합니다**(사용자가 정함, 2026-11-12). 이 저장소에서 일하는 Claude·Codex 같은 도구가 읽는 명령 출력도
  기록입니다 — 한 번 찍히면 거둘 수 없습니다. 위의 것은 화면에 찍거나 파일을 열어 읽지 않고, 열쇠·토큰은 파일에서 파일로만
  넘깁니다(경로로 넘기고, 스크립트는 바이트 수·예/아니요·해시만 찍음). `tailscale`·`orca`·원격 로그처럼 이름(`*.ts.net`)이나
  IP(`100.x`)가 섞일 수 있는 출력은 가린 뒤에 봅니다 — `tailscale serve status`는 기기 이름을, 꺼진 PC에 닿지 못한 `orca` 오류는
  그 PC의 IP를 그대로 찍습니다. 원격에서 올려 보내는 로그도 보내기 전에 가립니다. (`100.100.100.100`은 Tailscale의 공용 DNS
  주소라 비밀이 아닙니다.)
- **CLI 공급자는 서버가 돌립니다(`askCli`).** 물음을 명령줄 인자로 넘기지 않고(표준 입력·임시 파일), **도구 없이·빈 임시
  폴더에서·대화를 남기지 않고** 돌립니다. 하나라도 풀면 기록 속 문장이 서버 파일을 읽게 하거나 일기가 디스크에 쌓입니다.
- **AI에 무엇이 나가는지는 사용자가 정합니다** — 일기 본문(`includeDiaryBody`)·목표 탭(`includeGoals`) 모두 **기본 꺼짐,
  기본값을 바꾸지 마세요.** 물음은 앱만 짓고 서버 `/api/growth-feedback`은 전달만 합니다.

## Room 스키마

바꾸면 **`Migration`과 `Migration{N}To{M}Test`를 함께** 더합니다(없거나 틀리면 DB가 오류 없이 지워집니다). 동기화 JSON을
바꾸면 앱 `AppDataJson`과 서버를 함께 바꾸고 `schemaVersion`을 올립니다.
**지금 판까지 잇는 마이그레이션 시험**(`Migration22To23Test`부터)도 판을 올릴 때마다 고칩니다 — 새 `Migration`을 사슬에 더하고 판
숫자를 맞춥니다. 이 시험들은 지금 모양으로 만든 DB를 옛 모양으로 되돌려 쓰므로 **새로 생긴 칸도 지워 둡니다** — `ADD COLUMN`은
같은 칸이 있으면 실패합니다(`CREATE TABLE IF NOT EXISTS`는 괜찮습니다).
`Migration17To18Test`~`Migration21To22Test`는 사슬과 지울 칸을 **`MigrationChain`**(androidTest) 한 곳에서 받습니다(1.37.1) —
새 판을 내면 거기 `all`에 마이그레이션을, `addedColumns`에 `ADD COLUMN`한 칸을, `LATEST`를 올립니다. 22→23부터의 시험은 아직
저마다 사슬과 지울 칸을 적어 두므로 그것도 함께 고칩니다.

## 한 곳에서만 정하는 것

새 화면이 같은 셈을 필요로 하면 **여기 있는 것을 부르고, 없으면 여기에 더합니다.** 따로 세면 두 화면이 다른 숫자를 말합니다.

| 무엇 | 자리 |
|---|---|
| 이어 온 날수 · 하루 점수·오늘 한 것 · 하루의 걸음 | `DayStreak` · `DayScoreCalculator.digest` · `DailyLoopCalculator` |
| 그날의 기분·하루 안의 흐름·기록 시각 | `DayMood` (`byDate`·`settledByDate`·`logsOn`·`recordedAt`) |
| 되새김 알림(1.43.0 — 원칙·금지·행복한 순간·목표 가운데 하나를 시작 시각부터 간격마다, 갈래 먼저 고르고 방금 온 갈래·최근 40개는 건너뜀 · 잠겨 있을 때 온 알림은 무엇인지만(`AppNotifications.lockScreenShowing` — 올리는 때 잠겼으면 처음부터 글 없이, 풀어도 그대로 — 휴대폰 기본 설정이 VISIBILITY_PRIVATE를 이기기 때문, 사용자가 정함) · 읽음·노출로 안 셈 · 누르면 원칙·금지 칸의 그 줄/행복·목표 화면 — 사용자가 정함, 2026-12-17: 네 갈래 모두·간격마다·잠금 화면 숨김) | 고르기·글 `data/Recall.kt`(`Recall.pick`·`message`, `RecallKind`) · 설정 `RecallSettings`(이 기기에만 — `SettingsStore.recall*`, 동기화·백업에 안 감) · 다음 차례 `ReminderSchedule.nextRecallDelay` · 알람 `work/RecallAlarm`·`RecallAlarmReceiver`(`showNext`, 설정의 "지금 하나 받아 보기"도 씀) · 알림 `AppNotifications.showRecallNotification`(채널 `good_words_recall`, 태그 `recall`) · 여는 길 `extraOpenRecallId` → `MainViewModel.openRecallRequest` → `AppGoodWordsApp`. "내가 적은 것은 글귀 알림·위젯에 안 온다"(`isPersonalRecord`)는 그대로입니다 — 이 알림만 예외입니다 |
| 하루 마무리(마무리 시각 — 설정의 하루 마무리 알림 시·분, 예전 일일 집계 — 이 지났고 그날 안 마쳤으면 홈 카드 · 오늘 한 것 한 줄 · 감사 한 줄은 그날 감사 일기 · 내일 할 일 하나 — 사용자가 정함, 2026-11-19) | `DayClose`(배경에서 셀 때 `digestOf`) · 마친 날은 이 기기에만 `SettingsStore.dayClosedDateFlow` · 알림 `AppNotifications.showDayCloseNotification`(마친 날은 `DailyAlarmReceiver`가 띄우지 않음) |
| 어제의 나와 비교(오늘 지금까지와 어제 하루 전체 · 카드는 오늘이 많거나 같은 것만, 앞선 것이 없으면 "어제처럼 오늘도" · 기분·점수는 견주지 않음 — 사용자가 정함, 2026-11-19) · AI 하루 돌아보기의 [어제와 견준 것](두 날 숫자만) | `DayComparisons`(셈은 두 날 모두 `DayScoreCalculator.digest`) · `GrowthPrompt.digest`의 `comparisonLines`(하루 돌아보기만) · 웹 `dayDigestOf`·`compareStripText` |
| 루틴 하나의 횟수·연속·요일 · 오늘 안 밟은 루틴(오늘 요일의 것만) · 루틴 차례 | `RoutineStatsCalculator` · `RoutineNudgeCalculator.restOfToday` · `RoutineOrder` |
| 루틴의 요일·시각(비트·ISO 번호·`HH:mm`·매일/평일/주말 이름, 없으면 매일·상시) · 시각 루틴을 알릴 때(30분 전, 지나도 체크가 없으면 1시간마다 세 번 — 사용자가 정함, 2026-11-17) | `RoutineSchedule` · `RoutineAlarms`. 연속은 하는 요일만 셉니다(`DayStreak`의 `isActive`) |
| 요일 알약이 가리키는 날(오늘을 가운데 둔 이레 — 오늘 앞 사흘·오늘·뒤 사흘을 날짜 차례로 놓아 요일 차례가 날마다 돎 · ‹ ›로 줄 전체를 이레씩, 오늘 가운데 줄보다 뒤로는 안 감 · 오늘 뒤 날은 회수 0·수행 +1과 메모 막힘, 지난주 기록이 비치지 않음 · 전체는 오늘 — 사용자가 정함, 2026-11-23, 1.25.1의 월~일 한 주를 바꿈) · 줄의 첫날과 이름("오늘 앞뒤 · 11월 19일 ~ 25일", "1주 전 · 11월 12일 ~ 18일") · 지난날에 적는 체크의 시각(그날의 지금 시각) · 그날을 부르는 말("16일(월)") — 2026-11-18 | `RoutineDays`(`rowStart`·`rowDays`·`dateIn`·`rowLabel`, 앞뒤 `DAYS_AROUND` 3) · 루틴의 요일 차례는 `RoutineStatsCalculator.WEEK_ORDER`(월요일부터) 하나 — 고치기 창·카드 글자·기록 화면·루틴 달력이 함께 씀(요일 줄은 날짜 차례라 안 씀), 웹 `routineScheduleLabel`도 같은 차례(AI 돌아보기 달력은 일요일부터) · 체크 한 번은 `AppRepository.checkRoutineOn`(되돌리기 `undoRoutineCheck`) · 웹은 `routineRowStart`·`routineRowLabel`·`routineDayView`·서버 `routineDayTime`(지난날 시각, 오늘 뒤 400) |
| 할 일의 반복(꼴 `WEEKLY`·`BIWEEKLY`·`MONTHLY:31`·`YEARLY:02-29` · 다음 회차의 날 — 날짜 다음 회차 가운데 오늘이나 그 뒤의 첫 날, 매달·매년은 처음 고른 날 · 알람은 같은 날 차이·같은 시각 · 고칠 때 날짜가 그대로면 규칙을 지킴 · 끝낸 날이 지난 회차는 목록에서 접음 — 사용자가 정함, 2026-11-19) | 앱 `TodoRepeats` · 서버 `todoRepeatRule`·`nextRepeatDate`·`shiftTodoReminder`·`reanchorTodoRepeat` · 웹 `todoRepeatLabel`. 끝내는 것은 `AppRepository.toggleTodoDone`(되돌리기 `undoTodoRepeat`) |
| 목표가 어떻게 따라가지는지(되새김·이어 둔 루틴·롤모델 글귀·홈 한 줄·들인 시간) | `GoalTracking` |
| AI 모델 고르기(계열 칸 "Sonnet 최신" — 이름의 세대 번호로 가장 새 것, 날짜 꼬리 없는 이름이 먼저 · 칸은 공급자 차례 뒤에 새 계열, 두 세대 넘게 뒤진 계열은 뺌 · 빈 값은 열쇠 공급자면 기본 계열, CLI·Ollama면 서버 쪽 기본 · 1.25.x가 적은 이름은 같은 계열의 최신으로 — 사용자가 정함, 2026-11-25) · 보낼 이름과 목록이 묵었는지(화면 6시간·부르기 전 하루) · 돌아보기·한마디에 남길 "누가 썼는지"(답한 쪽이 알려 준 이름 먼저) | `AiModels`(`familyOf`·`newestIn`·`families`·`migrateLegacy`) · `AiFeedbackSettings.requestModel`·`reportModel` · `AiModelRepository`(`refresh`·`requestModel`·`recordAnswer`). 옮겼는지는 `SettingsStore`의 `ai_model_scheme`이 적어 둡니다 — 없이 다시 옮기면 "다른 모델…"에서 고른 이름이 계열로 바뀝니다 |
| 목표에 들인 시간(분 표시·누적·최근 4주·직접 적은 시간·타이머로 잰 분 — 사용자가 정함, 2026-11-08) | 앱 `GoalTime` · 웹 `formatMinutes`·`recentGoalMinutes` |
| 날짜별 독서 진행 · 언제 돌아봤는지(날짜 차) | `BookProgressCalculator` · `GrowthCadence` |
| 담기 전 다듬기 · 읽음으로 세지 않는 종류 · AI 추천 글귀의 갈래 | `ContentNormalizer` · `ContentType.personalTypes` · `AI_CATEGORY` |
| 공유 글 AI 정리의 물음·답 읽기·책/갈래 맞추기(종류별 갈래 `categoryChoices` — 좋아하는 것은 좋아하는 것의 갈래와만)·담기 계획 | `AiSort` · 승인 저장 `AppRepository.applyAiSort` · 기기 상태 `SettingsStore.updateAiSortStates` · 예약/승인 `AiSortCoordinator` |
| 'AI에게 말하기'의 물음(입력·날짜·요일만)·답 읽기·이름 맞추기(`AiTalk.match` — 담기는 `AiSort.match`를 거침)·질문 셈(`AiTalkQuestions` — 위 계산기만 부름, 못 한 것을 세지 않음)·실행과 묶음 되돌리기(`AiTalkExecutor` — 실행 앞뒤 스냅숏 차이를 기록해 되돌림)·상태 치우기(`AiTalk.prune`) | `AiTalk` · `AiTalkQuestions` · `AiTalkExecutor` · 예약/실행 `AiTalkCoordinator` · 기기 상태 `SettingsStore.updateAiTalkStates` |
| 'AI에게 말하기' 멘토 답(1.41.0): 분류는 그대로 문장·날짜만 보내고 `mentor` 표시만 받음 → [멘토 답 받기]를 눌러야 `MentorPrompt`가 원칙·금지·최근 7일 기록을 실음(이상향·목표·롤모델·일기 본문은 돌아보기 스위치 `includeGoals`·`includeDiaryBody`를 따름 — 사용자가 정함, 2026-12-16). 기록 묶음은 돌아보기와 같은 `GrowthFeedbackCoordinator.mentorContext`(→ `buildDigest(WEEKLY)`), 미리 보기는 같은 `MentorPrompt.chatPrompt`. 권한 걸음 담기는 한 묶음짜리 요청을 만들어 `AiTalkExecutor`로 실행(되돌리기 그대로) | `data/AiTalkMentor.kt` · 받기 `work/AiTalkMentorWorker` · 화면 `ui/screen/AiTalkMentor.kt` · 나눈 말은 `AiTalkState.mentor`(기기에만, 6번까지) |
| 앱·일기·AI 창의 잠금을 다시 묻는 때(한 번 인증하면 3분 동안 누르지 않기 전까지 모두 함께 씀, 나가 있던 시간도 셈, 프로세스 안에만 — 사용자가 정함, 2026-12-16) | `ui/screen/AuthSession.kt`(`AuthWindow` 순수 · `AuthSession` · 시트용 `countsAsActivity`). 인증 성공은 `AppLock.authenticate` 한 곳이 적고, 누름은 `MainActivity.dispatchTouchEvent`와 AI 시트의 `countsAsActivity`가 셉니다. 묻는 곳: `MainViewModel.shouldLock`(시작·돌아올 때) · `AppGoodWordsApp`의 `diaryUnlocked`(화면을 옮길 때·ON_START) · `AiSortActivity.onStart` · `AiTalkActivity`(창을 열 때·일기 덧붙이기). 일기 잠금을 **끄는** 것은 늘 묻습니다(`unlockDiary`는 세션을 보지 않음) |
| 처음 열 때의 장면(1.43.0 — 새벽에 런처 아이콘의 웃는 해가 왼쪽 언덕 너머로 떠올라 오른쪽으로 지고, 노을·밤이 되며 별과 잠든 달이 떠오르고 이름이 나타남, 약 2.5초, 누르면 건너뜀 — 사용자가 정함, 2026-12-17; 1.42.x의 청록 + 따옴표를 바꿈) | 해는 `ic_launcher_foreground` 그대로(아이콘을 바꾸면 장면의 해도 바뀜), 달·하늘·언덕·별은 `AppSplash.kt`가 그림(`SkyKeys` 새벽→낮→노을→밤) · 휴대폰 시작 화면은 그림 없이(`drawable/splash_blank`) 색 `splash_background`(= 첫 하늘 위쪽 색, 장면이 같은 색 막을 걷으며 이어받음) · 휴대폰 시작 화면 `res/values-v31/themes.xml` `Theme.AppGoodWords.Starting`(MainActivity만) → 앱 안 `ui/screen/AppSplash.kt`(`MainActivity`가 `AppGoodWordsApp` 위에 겹쳐 둠, 잠금 읽기 `CHECKING`이 끝나고 장면도 끝나면 걷힘). 기록 내용은 싣지 않습니다(잠금 전에 보임) |
| AI에 일기·목표가 어디까지 나가는지(목표에 들인 시간은 숫자만, 글은 안 감) | `GrowthPrompt.diaryLine` · `GrowthPrompt.directionLines` (돌아보기·한마디 공용) |
| AI 돌아보기에 가는 글귀 메모(1.38.0 — **그 기간에 적은 것만**, 하루 돌아보기는 그날 것만 · 글귀·링크·영상에 적은 것만, 목표의 되새긴 기록·개념의 AI 설명은 안 감 — 사용자가 정함, 2026-12-11) | `GrowthPrompt.memoLines` → `GrowthDigest.memoLines`(`isEmpty`에 셈). 한마디(`DailyCoachPrompt`)에는 싣지 않습니다 |
| 공부 카드 — 다음 볼 날(상자 5칸: 알았다 1→3→7→14→30일, 헷갈렸다는 1칸·내일 · 새 카드 하루 10장 · 밀린 것 먼저 — 사용자가 정함, 2026-12-11)·노트 상세의 다음 볼 날 한 줄·AI 설명으로 만드는 카드 | `StudyCards`(`review`·`today`·`scheduleLine`·`fromExplanation`) → 홈 `MainViewModel.studyToday` → `HomeStudyCard`/`HomeStudyDone`(오늘 칸, 목표 카드 아래) · 상세 `StudyCardsHost`/`StudyCardSectionBody` |
| 공부 노트에서 AI가 뽑는 핵심 카드 후보(많아야 6장 · 노트 본문만 · 이미 있는 물음 빼고 · 골라 담기) | `StudyCardExtraction`(물음·답 읽기) → `MainViewModel.extractStudyCards` → 고르는 창 `StudyCandidatesDialog` → `AppRepository.addStudyCards`(같은 노트의 같은 물음은 건너뜀) |
| 노트에서 글귀 뽑기(1.39.1 메모 → 1.40.0 아이디어·공부까지 — 문장 골라 새 글귀로, 지은이 비움, 노트는 그대로 + 이은 줄 — 사용자가 정함, 2026-12-14) | 상세 `DetailScreen(onMakeQuote)` "글귀로"(`NoteQuoteSources.accepts`, 본문 없는 노트엔 없음) → `MemoQuoteDialog(sourceName)`(독후감과 같은 `ReviewQuotes.pieces`·`quoteText`·`PickSentences`) → `MainViewModel.makeQuoteFromNote` → `AppRepository.quoteFromNote`(같은 글귀는 **글귀끼리만** 견줌 — 노트 자신과 견주면 통째로 고를 때 늘 걸림) |
| 원문 링크는 http·https만 엶(1.40.1 보안 점검 — 사용자가 정함, 2026-12-16) | 규칙 `data/SourceLinks.openableUrl`(정규식 — `java.net.URI`로 읽으면 한글 든 https가 막힘), 열기 `ui/screen/SourceLinkOpener.openSourceLink`(BROWSABLE). 보관함 카드 `ContentItemCard`·상세 `DetailScreen`(원본 링크·영상 썸네일)이 씀. 웹은 `web/app.js sourceLink`, 서버 CSP·CORS 없음은 `server/README.md` 보안 장치 |
| 열리지 않는 첨부의 까닭 + 사진 점검(1.40.0 — 사용자가 정함, 2026-12-14; 사본 두기는 고르지 않음) | 까닭 `data/AttachmentProblem.kt`(`classify` — 서버 답 번호·Coil 오류로), 칸 `ui/screen/AttachmentImage.kt`(일기 `AttachmentThumbnails`·`AttachmentGalleryScreen`·`AttachmentViewerDialog(detailed)`·`PhotoThumbnail`이 함께 씀), 바꾸기 `PickedPhotos`(일기 고치기 창에도), 점검 `AttachmentCheck.run`(순수) ← `AttachmentProber`(HEAD·열어 보기) ← `MainViewModel.checkAttachments` → 설정 서버·동기화 `AttachmentCheckCard`(줄 → `openAttachmentSource`) |
| 홈 글귀 카드의 최근 메모 한 줄(1.38.0) | `ContentMemos.latestByItem`(적은 날, 빈 메모 건너뜀) → `HomeScreen(latestQuoteMemos)` → `TodayQuoteCard(latestMemoOf)`의 `LatestMemoLine`. 글귀 누르기와 같은 자리라 누르면 상세 |
| 오늘 나눈 말·앞서 받은 말을 AI에 다시 싣는 범위 | `DailyCoachPrompt.talkLines`·`givenTipLines`·`givenQuoteLines` (공통 `sharedTalk`·`DailyCoachSharing` — 받을 때 허용했던 범위를 지금 끄면 제외) |
| 지금의 글귀(홈 맨 위·위젯·알림이 함께 보는 것) | `SettingsStore.widgetContentIdFlow` · 고르기 `QuoteWidget.pickNextItem` · 홈 카드를 밀어 넘기기(안 읽었으면 읽음까지 — 사용자가 정함, 2026-11-18) `MainViewModel.swipeHomeQuote`(되돌리기 `undoHomeQuoteSwipe`) |
| 읽기 콤보(오늘 읽은 글귀 수 · 이정표 5·10·20·30·50·100)와 그 알약·잔물결 | `ReadingCombo` · `ui/screen/ReadingFeedback.kt`(`ComboBanner`·`CelebrationPulse`·`COMBO_PILL_MILLIS`). 보관함은 목록 위에, 홈은 스낵바로 띄웁니다(`ComboSnackbarVisuals`·`AppSnackbar` — 밀었을 때의 되돌리기와 한 자리, 사용자가 고름 2026-11-18). 수는 어디서나 `confirmedTodayIds` |
| 오늘의 한마디를 물을 때인지 · 다음에 깨울 때 | `DailyCoachState.needsAsk` · `DailyCoachSchedule` (기준은 `lastActiveAt` — 내가 말한 때도 셈) |
| 색·글자·모서리·움직임·진동 | `ui/theme`(`Color`·`Type`·`Theme`·`Motion`) · `ui/screen/Feedback.kt` |
| 테마의 색(1.43.1 — 기본 파랑·해, 밝기와 따로, 이 기기에만 — 사용자가 정함, 2026-12-17) | `ThemePalette` + `AppThemeState.palette`(`ThemeMode.kt`) · 저장 `SettingsStore.themePaletteFlow`(`theme_palette`) · 색 묶음 `colorSchemeOf` · 테마 이름에 없는 꾸밈(카드 빛·코치 테두리·글귀 카드 오로라·어제와 견줌 띠)은 `LocalBrand`(`Theme.kt`). **화면에서 `Indigo`를 바로 쓰지 않습니다** — 단추·글자는 `MaterialTheme.colorScheme`, 꾸밈은 `LocalBrand.current`를 써야 해 테마에서도 바뀝니다. 걸음 색(`StepPalette`): 글귀 걸음 = 얼굴색, 해 테마의 일기 걸음 = 분홍(`Pink`), 나머지는 테마와 상관없이 그대로 |
| 걸은 날(정한 걸음 수 이상 **또는** 걷기를 기록한 날 — 사용자가 정함, 2026-11-07) | `Walking`(`walkedDays`·`stepsByDate`·AI에 가는 한 줄 `factLine`). 하루의 걸음·점수·연속·홈 카드·AI가 모두 여기서 셉니다 |
| 지나온 길의 꼴(구글 polyline, 소수 다섯째 자리) | 앱 `WalkPath` · 웹 `decodePolyline` · 서버 `normalizeWalk`(글자만 확인) |
| 이어진 기록 — 직접 이은 것·이름이 나온 곳(좋아하는 것·롤모델·책·루틴의 이름만, 두 글자 이상 — 사용자가 정함, 2026-11-12) | `RecordIndex.connectionsOf` · 줄 셈 `RecordLinks` · 이름 견주기 앱 `Mentions`·웹 `mentions` · 웹 지도 탭 `webRecordIndex`·`webConnectionsOf`·`webGraphEdges`. 화면마다 칸·단추·창은 `RecordConnectionsHost`(앱 한 곳 `AppGoodWordsApp`에서 만들어 넘김 — 1.36.0) — 새 기록 화면에 붙일 때도 그것을 받습니다. 상세가 없는 목록(일기·할 일·책)은 고치기 창이 아니라 카드 단추 → `RecordConnectionsDialog`(창 안에 두면 이어진 기록을 열 때 고치던 글이 사라집니다) |
| 기분 지도(그런 날 — 행복한 순간을 남긴 날, 또는 그 기분이 **한 번이라도** 있었던 날 `DayMood.feltByDate` · 평소 — 기분이나 순간을 남긴 모든 날 · 한 것만 셈 · 3일 미만이면 견주지 않음 · 차이 10%p · 좋아하는 것은 순간에서만, 일기 글은 훑지 않음 — 사용자가 고름, 2026-12-09) | 앱 `MoodMap`(`days`·`report`·`counts`) · 웹 `moodMapDays`·`moodMapReport`(같은 수를 말해야 합니다 — `MoodMapTest`와 web.test.mjs "기분 지도"가 같은 예를 씁니다) · AI에게 묻기 `MoodMapPrompt`(지도에 보이는 이름·숫자만, 날짜 없음) · 스위치 `AiFeedbackSettings.moodMapAi`(기본 꺼짐) |
| 기분 달력 칸의 기분(그날 **가장 많이 찍은** 기분, 같으면 늦은 것, 찍은 것이 없으면 일기 — 사용자가 고름, 2026-12-10) | `DayMood.mostFeltByDate` → `MoodMapDays.calendar` · 화면 `MoodCalendar`. 그날의 기분 하나(`DayMood.byDate`, 마지막 것)와 다른 규칙이라 그래프·점수에는 쓰지 않습니다 |
| 올해 돌아보기(한 해 숫자 · 1월에는 지난해 · 12월·1월에만 홈 카드 — 2026-12-10) | 앱 `YearReview`(`of`·`years`·`defaultYear`·`isSeason`) · 화면 `YearReviewScreen` · 한 해 편지 `YearReviewPrompt`(숫자와 이름만) · 스위치 `AiFeedbackSettings.yearReviewAi`(기본 꺼짐). 연속 날수는 `DayStreak.best`, 걸은 날은 `Walking.walkedDays`, 좋아하는 것은 `MoodMapDays.likesByDay`를 그대로 씁니다. 웹에는 없습니다 |
| 기분 위젯(1.37.0) | `widget/MoodWidget.kt` — 찍기는 `AppRepository.saveMoodLog` 한 길(홈 카드와 같음) |
| 위젯 다시 그리기(1.37.2) | `widget/WidgetRefresher.kt` — `AppGoodWordsApplication`이 띄워 기분(`mood_logs`)·루틴(`routines`·오늘 `routine_checks`) 표를 지켜보다 바뀌면 그 위젯을 `updateAll`합니다. 앱·AI에게 말하기·알림·동기화 어느 길로 바뀌어도 한자리에서 잡으니, 기록을 바꾸는 곳에서 위젯을 따로 부르지 않습니다. 글귀 위젯은 여기 없습니다(지금의 글귀를 바꾸는 곳이 직접 부름). 앱 프로세스가 없을 때는 위젯의 30분 갱신뿐입니다 |
| 행복한 순간의 날짜·이름 · 좋아하는 것의 갈래 차례·있었던 순간 수 | 앱 `Happy`(`momentTime`·`titleOf`·`groupLikes`·`momentCounts`) · 웹 `likeGroups`. 순간 화면의 "같은 날"은 그날 요약과 같은 `DayScoreCalculator.digest`입니다 |

## 함께 고쳐야 하는 것

하나만 빠뜨리면 오류 없이 어긋납니다(괄호는 서버·웹 이름).

| 바꾸는 것 | 함께 고치는 곳 |
|---|---|
| 새 레코드 종류 | `AppDataJson` · `SyncMerger` · `SyncDeduplicator` · `SnapshotReindexer` · `AppDataImporter` · 서버 `normalizeDb`/`mergeSnapshot`/`replaceSnapshot`/`reindex`/`deduplicate` · 웹(탭·화면·`emptySnapshot`) · 삭제 표식 종류(`SyncEntityType`·`deletionEntityTypes`) · `AppDataSnapshotCountTest` |
| 보관함 종류 `ContentType` | 서버 `contentTypes`(모르는 종류는 글귀로 바뀝니다) · 웹 `app.js` 이름표 · 내가 쓴 것이면 `personalTypes`/`personalContentTypes` · 제 탭에서만 보는 것이면 웹 `ownTabTypes` · `ContentType`을 `when`으로 가르는 이름표들 · 읽음을 세는 종류는 앱 `readingTypes` = 서버 `readingContentTypes` = 웹 `readingTypes`(아이디어 빠짐, 1.33.4) |
| 보관함 기록의 칸(`ContentItemEntity`) | `AppDataJson` · 편집 저장이 칸을 지키는지(`saveContent`·서버 `saveContent`) · 서버 `normalizeContent`(빠뜨리면 병합 때마다 사라집니다) |
| 글귀 빈도(`rotation` — 보통·더 자주·덜 자주·그만 보기, 1.34.0) | 무게는 `QuoteRotation.weight`와 `ContentItemDao.pickLeastRecentlySurfaced`의 `CASE`(MORE 4·LESS 1·나머지 2)가 같아야 하고, 그만 보기는 그 쿼리의 `rotation != 'OFF'` 한 곳에서 빠집니다(홈·위젯·알림이 모두 이 쿼리) · 오늘 읽은 글귀는 뒤로(1.36.1 — `AppRepository.pickCandidate`가 `getTodayConfirmedIds`를 `skippedIds`로 넘기고, 남는 것이 없으면 예전 고르기) · 편집 저장이 값을 지킴(`saveContentRecord`) · 서버 `quoteRotations`·`normalizeContent` · 웹 `rotationLabels` |
| AI 생각 깊이(effort) | 앱 `AiEffort`(이름·`wire`·`timeoutFactor`·`ollamaThinks`)와 서버 `aiEfforts`·`aiTimeoutFor`·`ollamaThinks`·Claude `max_tokens` 배수가 같아야 합니다(`AiRequestBodyTest`가 앱 쪽 값을 못 박음). 공급자를 더하면 서버 `aiProviders`의 `body`/`invocation`에 `effort`를 싣고 `server.test.mjs` "생각 깊이" 시험에 한 줄 더합니다 |
| AI가 권하는 글귀(돌아보기·한마디·새 자리) | 이미 보관함에 있는지는 `SuggestedQuotes`(띄어쓰기·대소문자·따옴표 무시) 하나로 봅니다 — 화면은 `isQuoteOwned`로 담기 단추 대신 "이미 보관함에 있음 ✓", 담는 자리(`MainViewModel.keepSuggestedQuote`·`DailyCoachCoordinator.keepQuote`)는 `AppRepository.isQuoteOwned`로 한 번 더 막습니다. 권하는 자리를 더하면 둘 다 붙입니다 |
| 목표에 이어 둔 루틴(`linkedRoutineSyncIds`) | 같은 내용 합치기로 루틴이 줄 때 앱 `SyncDeduplicator`·서버 `deduplicate`가 같이 옮깁니다 |
| 첨부 주소 형식 | 앱 `AttachmentUris.SCHEME` · 서버·웹 `attachmentScheme` |
| 첨부를 붙이는 기록(일기·보관함·할 일) | 앱 `AttachmentUploader`(빠지면 다른 기기·웹에서 "기기 안 파일")·`AttachmentGallery` · 같은 내용 합치기의 지문(앱·서버 모두 첨부까지) · 서버 `normalize…`(빠뜨리면 병합 때마다 사라짐)·`referencedAttachmentIds`(빠지면 쓰는 사진을 안 쓰는 것으로 셈) · 웹 카드와 `hydrateAttachments` |
| 날씨·기분·일기 종류와 **물음 문구·순서** | 앱 `DiaryTags.kt` · 웹 `weatherOptions`·`moodOptions`·`diaryKinds` |
| 루틴 차례 옮기기 · 루틴 통계 · 날짜별 독서 | 앱 `RoutineOrder`·`RoutineStatsCalculator`·`BookProgressCalculator` · 서버·웹의 같은 이름 함수 |
| 루틴의 요일·시각(`weekdays`·`timeOfDay`) | 앱 `AppDataJson`(ISO 번호·`HH:mm`) · `RoutineDraft`와 고치기 창(저장은 루틴을 통째로 새로 적어서, 빠지면 이름만 고쳐도 매일·상시로 돌아갑니다) · 서버 `normalizeRoutine`(빠뜨리면 병합 때마다 사라짐) · 같은 루틴 판정(앱 `SyncDeduplicator`·서버 `routineFingerprint`) · 웹 `routineStatsOf`·`routineScheduleLabel` · 오늘 요일로 거르는 곳(`restOfToday`·`RoutineWidget`·`RoutineDao.getRandomReminderRoutine`·루틴 탭의 오늘 진행) |
| 할 일의 반복(`repeatRule`·`repeatedAt`) | 앱 `AppDataJson` · `TodoDraft`와 적는 줄·고치기 창(저장은 할 일을 통째로 새로 적어서, 빠지면 이름만 고쳐도 반복이 풀립니다 — `repeatedAt`도 지켜야 끝냄을 거뒀다 다시 끝낼 때 회차가 또 생기지 않습니다) · 서버 `normalizeTodo`(빠뜨리면 병합 때마다 사라짐)·`toggle-done`(웹에서 끝내면 서버가 다음 회차를 만듦)·`saveTodo`(웹 고치기는 반복 칸 없이 와서 있던 것을 지킴) · 같은 할 일 판정(앱 `SyncDeduplicator`·서버 `todoFingerprint`) · 웹 `todoCard` · 다음 회차의 날은 앱 `TodoRepeats.nextDate`와 서버 `nextRepeatDate`가 같아야 합니다 |
| 루틴 합치기(사용자가 고른 두 루틴) | `AppRepository.mergeRoutines` — 체크는 바뀌지 않는 기록이라 남는 루틴 앞에 **같은 시각으로 새로 적고 옛 것은 삭제 표식**, 메모·목표 잇기는 고쳐 씁니다. 옮겨 적은 체크는 지난 시각이라 `SyncDelta`에 안 잡히므로 `SettingsStore.requestFullPush`로 다음 동기화를 통째로 보냅니다 |
| **지난 시각으로 새로 적는 기록**(합치기로 옮긴 체크, 요일 알약으로 지난날에 적은 체크·메모의 체크) | 체크는 생긴 시각(`checkedAt`)으로 "바뀐 것만" 고르므로(`SyncDelta`) 적은 쪽이 `SettingsStore.requestFullPush`를 불러야 서버에 갑니다(`MainViewModel.checkRoutine`·`saveRoutineMemo`). 동기화 도중에 온 부탁은 `SyncCursor.fullPushRequests`로 알아보고 끝난 동기화가 지우지 않습니다 — `SyncCoordinator`가 시작할 때 읽은 번호를 `updateSyncCursor`에 넘겨야 합니다 |
| 같은 내용 합치기(기분 `moodLogFingerprint` 포함, 행복한 순간은 `itemFingerprint`에 `createdAt`까지) | 앱 `SyncDeduplicator` · 서버 `deduplicate()` (판정·승자가 어긋나면 두 기기가 끝없이 서로를 고칩니다). **판정을 바꾸면 `schemaVersion`도 올립니다** — 옛 앱이 새 기록을 옛 판정으로 합쳐 지웁니다(1.15.0 기분) |
| 삭제 표식 보관 기간 | `SyncCoordinator.DELETION_RETENTION_DAYS` · 서버 `deletionRetentionDays` |
| AI 공급자 · 모델 | **모델 이름은 앱에 박지 않습니다**(사용자가 정함, 2026-11-25) — 앱은 계열(`latest:sonnet`)을 저장하고 받아 온 목록에서 가장 새 것을 셉니다. 공급자를 더하면 앱 `AiProvider`(받지 못할 때의 `builtInModels`·칸 차례 `familyChoices`·기본 계열 `defaultFamily`·별칭 `familyAliases`) · 서버 `aiProviders`(`listModels`·CLI는 `answeredModel`) · 목록을 받는 길(앱 `AiFeedbackClient.listModels`·서버 `listAiModels`). OpenAI 글 모델 고르기는 앱 `AiModels.isOpenAiChatModel`과 서버 `isOpenAiChatModel`이 같아야 합니다(둘 다 열쇠로 목록을 받습니다). `builtInModels`를 고칠 때 이름은 Codex `~/.codex/models_cache.json`·공급자 문서에서 보고 시험 서버 `/api/growth-feedback`로 불러 확인합니다(구독에서 막힌 계열은 CLI 칸에 넣지 않습니다) |
| 진도 머리 줄 `11월 9일 · 120쪽` | `BookNotes.entry`가 독후감에 쓰고 `ReviewQuotes`가 읽어 글귀의 쪽을 미리 채웁니다 — 꼴을 바꾸면 둘을 함께 · 웹 `reviewHeader`·`reviewQuoteCandidates`, 서버 `bookReviewEntry`(임시저장소→독후감) |
| 업데이트 매니페스트 꼴 | `server/publish_update.mjs` · 앱 `AppUpdateJson` |
| 하루의 걸음 추가 | `DailyLoopCalculator.daysByStep` · `DayScoreCalculator`(`digest`·`trend`) · 홈 `onOpenStep` · `stepColors` · 설정 |
| 걸음 수·걷기 합치기 | 같은 날 걸음 수는 **걸음이 많은 쪽**이 남습니다(앱 `SyncDeduplicator`의 `winner` · 서버 `moreSteps`). 걷기는 시작한 밀리초가 같으면 같은 것입니다(`walkFingerprint`) |
| 이은 줄(`recordLinks`) | 같은 두 기록이면 한 줄(방향 없음 — 앱 `RecordLinks.fingerprint`·서버 `recordLinkFingerprint`), 합치기로 기록이 줄면 끝을 남은 쪽으로 옮기고 제 자신을 잇게 된 줄은 버림(앱 `SyncDeduplicator`·서버 `deduplicate`, 같은 차례), 루틴 합치기(`AppRepository.mergeRoutines`), 이을 수 있는 종류(앱 `RecordKind`·서버 `recordKinds`) |
| 목표에 들인 시간(`goalTimeLogs`) | 같은 목표·같은 밀리초면 같은 것(앱·서버 `goalTimeLogFingerprint`), 목표가 합쳐지면 남은 목표로 옮김(앱 `SyncDeduplicator`·서버 `deduplicate`), 목표를 지우면 함께 지우고 표식(앱 `AppRepository.deleteContent`·서버 `DELETE /api/content/{id}`) |
| 글 쌓이는 새 자리 | `AppSearch`에 찾을 길(딸린 글은 부모에 얹기) |
| `routineChecks`를 "실천했다"로 세는 곳 | `DailyLoop` · `StatsSummary` · `FeedbackWriter` · `MoodPractice` · `GrowthPrompt` · `DailyCoachPrompt` · `RoutineNudge` |
| 홈 목록의 줄(`HomeScreen`) | `QUOTE_ITEM_INDEX`·`TAB_ROW_ITEM_INDEX`·`PAGES_ITEM_INDEX` — 글귀 아래 어제보다 띠는 없는 날에도 빈 줄로 자리를 지킵니다 |
| 어제와 오늘(띠·카드·화면) | 같은 두 날은 `MainViewModel.dayPair` 하나에서 나눕니다 — 띠(`DayComparisons.strip`)·돌아보기 카드(`dayComparison`)·화면(`DayCompareDetails`)이 따로 세면 서로 다른 수를 말합니다. 칸을 더하면 `CompareSection`·`DayCompareDetails`(수·줄·요약)와 화면의 빛깔(`sectionColors`). 기분은 견주지 않습니다(빛 칩·차이 없음). 잠긴 일기는 제목 대신 편 수 · 웹은 `compareCards`가 같은 칸·같은 셈을 따로 갖고 있어 칸을 바꾸면 함께 고칩니다 |
| 빛과 움직임 | `ui/screen/Glow.kt`(`softShadow`·`aurora`·`riseIn`·`burst`)와 `Motion`. 흐르는 빛은 `rememberInfiniteTransition`으로만(Compose 시험이 기다리지 않음, 값은 그리기 단계에서만 읽음). 움직임을 끈 기기(`animationsEnabled`)에서는 멈춥니다. 감싼 상자는 카드가 그려질 때만 — 빈 상자도 칸 간격을 차지합니다 |

## 조용히 망가지는 것들

- **기기 간 식별자는 `syncId`뿐입니다.** 숫자 id는 기기마다 다르고 저장 직전에 다시 매겨집니다. syncId가 있는 기록은 숫자 id를
  같이 보지 않습니다. 부모를 지워도 뽑아 둔 것은 남기고(책↛글귀·독서 기록, 글귀↛루틴), 합치기로 부모가 줄면 남은 쪽으로 옮깁니다.
- **일부만 실어 보내는 편집은 기존 값을 지킵니다**(앱 `saveContent`·`saveGoal`·`saveBook`·`saveRoutine`, 서버 `{...existing, ...payload}`).
- **웹에서 저장·삭제할 때 `updatedAt`을 올리고 한 편마다 삭제 표식을 남깁니다**(`deleteWithTombstone`). 빠지면 기기의 옛 사본이 되살립니다.
- **앱에서 덧붙기만 하는 기록(읽음·체크)을 지울 때도 한 편마다 표식을 남깁니다**(`recordDeletion` — 읽음 거두기
  `withdrawTodayConfirmed`, 체크 되돌리기 `undoRoutineCheck`). 합집합으로 합치므로 표식 없이 지우면 이미 올라간 것이 서버와 웹에
  남습니다(1.24.1까지 읽음 단추로 거둔 읽음이 그랬습니다).
- **할 일을 끝내는 길은 `AppRepository.toggleTodoDone` 하나입니다**(웹은 서버 `toggle-done`). 반복하는 할 일의 다음 회차가 거기서
  생깁니다(사용자가 정함, 2026-11-19). 알림 단추처럼 끝내는 길을 새로 내면서 `doneAt`만 고쳐 쓰면 반복이 조용히 끊깁니다.
- 서버는 바뀐 레코드에만 새 리비전을 붙이고, 앱은 부분 응답을 `applyDelta`로 얹기만 합니다(없는 것은 지운 것이 아니라 안 바뀐 것).
- **일기 답(`answers`)은 물음 자리에 맞춘 목록이라 가운데 빈칸을 버리지 않습니다**(`DiaryAnswers.normalize`·`normalizeAnswers`·
  `DiaryAnswerConverters`).
- 공유로 들어온 글(`ShareTargetActivity`)은 `documentLaunchMode="always"`와 `onNewIntent` 저장을 지키고, 토스트는 메인 스레드에서만.
- **AI 정리 공유도 PROCESS_TEXT에 결과를 돌려주지 않습니다**(`AiSortActivity`) — 결과를 주면 상대 앱이 고른 글을 바꿉니다.
  외부에는 공유 글만 받으며, 기존 기록을 여는 `AiSortReviewActivity`는 비공개입니다. 앱 잠금을 풀기 전에는 제안을 보여 주거나 담지 않습니다.
- **AI 정리의 첫 보관함 제안은 원문을 이어받습니다**(`AiSort.plan`·`AppRepository.applyAiSort`) — syncId·첨부·덧메모를 지킵니다.
  보관함 제안이 없고 원문 남기기도 끄면 삭제 표식을 남깁니다. 새 기록의 식별자는 요청별로 고정합니다 — Room 저장 직후 앱이 꺼져
  DataStore에 승인 상태만 남아도 두 번 담기지 않아야 합니다. 상태는 기기에만 두며 동기화/내보내기에 넣지 않습니다.
- **'AI에게 말하기'는 실행 앞뒤 스냅숏의 차이로 되돌립니다**(`AiTalkExecutor`·`AiTalkJournal`). 새로 쓰는 일을 더하면 그 기록의 표가
  `AiTalkJournal.changed`·`matches`·`restore`에 모두 들어 있는지 보세요 — 빠지면 되돌리기가 그 기록만 남깁니다. 실행 뒤에는
  `requestFullPush`(지난 날짜 체크·시간 기록)와 할 일 알람 다시 걸기를 합니다(`AiTalkCoordinator.afterChange`).
- **AI 정리는 WorkManager가 묻습니다**(`AiSortWorker`, syncId별 KEEP·인터넷 조건). 실패와 중단은 성공 종료하고 실패 상태로 둡니다.
  사용자의 다시 묻기 없이 유료 요청을 재전송하지 않습니다. `RUNNING`을 다시 받은 일꾼도 중단으로 처리합니다.
  끝났을 때 시트가 앞에 있으면 알리지 않는데, **앞에 있는지는 onResume·onPause로 표시합니다**(`AiSortCoordinator.visible`) —
  닫은 반투명 창의 onStop은 10초쯤 늦게 오기도 해서, onStop에 두면 [나중에] 뒤에 끝난 분석의 알림이 빠집니다. 답이 온 뒤에
  창을 닫으면(`AiSortActivity.later`) 창이 같은 알림을 남깁니다 — 그때는 일꾼이 이미 알리지 않고 지나갔습니다.
- **방금 저장한 기록은 번호나 syncId로 다시 읽습니다** — 칸 값으로 찾지 마세요. 저장은 칸을 다듬어(trim) 넣어서, 본문 앞 24자로
  만든 제목이 빈칸으로 끝나면 못 찾습니다(1.29.0 검토 때 그런 글의 공유가 통째로 되돌려졌음 — `saveSharedContent`).
- **시트(`ModalBottomSheet`) 안의 `LocalContext`는 액티비티가 아닙니다**(따로 창에 그려짐). 잠금 확인(`AppLockScreen` — BiometricPrompt)처럼
  `FragmentActivity`가 있어야 하는 것은 액티비티를 넘겨 줍니다(`AiSortActivity`). 빠지면 잠금 화면이 아무것도 묻지 않고 멈춥니다.
  시트에 `fillMaxHeight(…)`를 주지 마세요 — 시트가 제 높이를 화면 높이로 알고 위에 붙어, 아래 단추가 잘리고 밑으로 뒤 화면이 비칩니다.
- 분류·설명은 같은 기록의 종류만 바꿉니다(새로 만들면 첨부·덧메모·syncId가 끊깁니다).
- **붙여 둔 사진은 `attachmentImageRequest`로 그립니다**(`AttachmentThumbnails`·`PhotoThumbnail`·`AttachmentViewerDialog`).
  동기화가 주소를 서버 것(`appgoodwords://attachment/…`)으로 바꾸므로, 주소를 Coil에 그대로 넘기면 올리기 전에만 보이고
  올린 뒤에는 오류 없이 빈칸이 됩니다(1.22.0까지 보관함 상세가 그랬습니다). 상세의 영상은 아직 주소를 그대로 씁니다(`BACKLOG.md`).
- **탭 번호는 이름표일 뿐입니다** — 보관함 `LibraryTab`(메모·공부(`CONCEPT`)·임시저장소 번호는 노트 칸 알약, 행복한 순간·좋아하는 것은 행복
  칸 알약), 홈 `HomeTab`. 검색이 번호로 짚어 오므로 차례에 맞춰 번호를 바꾸지 않습니다.
- **지운 기록을 가리키는 이은 줄은 지우지 않습니다**(`RecordIndex.resolve`가 없는 기록을 화면에서만 뺍니다 — 목표에 이어 둔 루틴과
  같은 규칙). 줄이 사라지는 것은 사용자가 풀 때뿐이고 그때는 표식(`RECORD_LINK`)을 남깁니다. 행복한 순간을 고칠 때 칩이 다루는 것은
  좋아하는 것과의 줄뿐입니다(`AppRepository.saveHappyMoment`) — 상세의 "기록 잇기"로 이은 일기·책 줄을 칩이 지우면 안 됩니다.
- **좋아하는 것의 갈래는 글귀의 카테고리가 아닙니다.** 알림에 보낼 카테고리 목록(`MainViewModel.categories`)과 카테고리 지우기
  (`ContentItemDao.clearCategory`의 `kept`)가 행복 칸을 뺍니다 — 섞이면 "음식"이 알림 카테고리에 끼고, 글귀 카테고리를 지울 때
  같은 이름의 갈래가 함께 지워집니다.
- **잠금 화면에 글을 숨기려면 VISIBILITY_PRIVATE에 기대지 않습니다** — 휴대폰 기본 설정("잠금 화면에 민감한 내용 표시" 켜짐)이 이겨서
  PIN 잠금 화면에도 글이 그대로 보였습니다(1.43.0 에뮬레이터, 채널에 정한 잠금 화면 표시도 안 쓰임). 올리는 때에 잠겼는지 보고
  (`AppNotifications.lockScreenShowing`) 글 없는 알림으로 올립니다(`concealed`) — 되새김은 늘, 글귀·루틴·한마디는 "잠금화면 알림 내용 공개"를 껐을 때.
- **정한 때에 오는 것은 알람이 깨웁니다** — 오늘의 한마디(`DailyCoachAlarm`), 되새김 알림(`RecallAlarm` — 1.43.0, 설정 흐름을
  `AppGoodWordsApplication`이 지켜보다 다시 겁니다), 하루 마무리(예전 일일 집계)·AI 돌아보기 자동 실행·뜸할 때 알림
  (`DailyAlarm`), 할 일(`TodoAlarmScheduler`), 시각을 정한 루틴(`RoutineAlarm` — 모든 루틴을 통틀어 알람 하나, 울리면 그때까지
  지난 것을 알리고 다음 것을 겁니다). 루틴 알람은 앱이 떠 있는 동안 루틴·체크가 바뀔 때마다 다시 겁니다(`RoutineAlarm.watch`,
  `AppGoodWordsApplication`) — 고치는 자리마다 부르면 하나를 빠뜨려 이미 한 루틴이 한 시간 뒤에 또 울립니다. 루틴 알람은 태그
  (`routine_alarm:<id>:<그날>`)로 가리므로 거둘 때도 태그와 번호를 함께 줍니다(`NotificationActionReceiver`). 오래 걸리거나 인터넷이 드는 일은 울린 참에 곧바로 도는 일꾼에게 넘깁니다.
  WorkManager에 "주기 뒤"로 미루면 휴대폰을 내려놓은 동안 몇 시간씩 밀려 앱을 열 때만 왔습니다. **WorkManager 반복 예약을
  `UPDATE`로 다시 걸면 정한 시각을 못 지킵니다** — 처음 건 시각은 그대로 두고 시작 지연만 새로 받아 다시 걸 때마다 앞당겨지고,
  한 번 돈 뒤로는 시작 지연을 아예 보지 않습니다(1.18.0까지 일일 집계가 그래서 엉뚱한 때 왔습니다). 알람은 재부팅·업데이트로
  사라지니 `DailyCoachAlarmReceiver`·`DailyAlarmReceiver`·`RoutineAlarmReceiver`가 다시 겁니다(루틴은 시계·시간대가 바뀔 때도). 홈의 물음은 앱이 화면에 있을 때만 나갑니다(Android 15는
  화면 밖 앱의 통신을 끊습니다).
- **오늘의 한마디 상태는 `SettingsStore.updateDailyCoachState`로만 고칩니다**(읽고 고치고 쓰기를 한 번에). 따로 읽고 쓰면
  묻는 몇 분 사이에 보낸 내 말·담기 표시를 묻기 전 상태로 덮습니다. 코치의 말은 물은 때의 차례에 끼웁니다(`withCoachLine`).
- **목록 화면에서 다른 경로로 넘어갈 때 대화상자를 먼저 닫습니다** — 열린 채로 넘어가면 그 경로의 상태와 함께 저장되어,
  돌아왔을 때 창이 다시 뜨고 앞서 친 글이 다음 창에 남습니다(`GoalTabsScreen`).
- **새로 여는 담는 칸·고치는 칸은 그 경로의 저장 상태를 먼저 버립니다**(`saveableStateHolder.removeState` — `openFreshAddForm`·
  편집). 경로를 빼도 저장 상태는 남고, `rememberSaveable`은 되살릴 값이 있으면 열쇠(`addFormVersion`)가 바뀌어도 그 값을 씁니다 —
  1.22.0까지 메모를 저장하고 "직접 쓰기"를 다시 누르면 방금 쓴 글이 그대로 떴습니다(`FreshFormFlowTest`).
- 앱 업데이트는 서버가 준 파일 이름을 그대로 믿지 않고, 해시가 다르면 지우고, 접속 키를 보내지 않습니다(`AppUpdateJson`).
  **받기는 DownloadManager에 맡깁니다**(`AppUpdateDownloads` — 화면 쪽 코루틴으로 받으면 다른 앱으로 간 사이 Android 15가
  통신을 끊습니다). 다 받으면 앱 안쪽 캐시로 옮겨 담으며 맞춰 본 것만 설치합니다(`AppUpdateFiles.verifyInto`). 시스템의
  "다 받음" 알림은 켜지 마세요 — 누르면 해시를 보기 전에 설치 화면이 열립니다. 끊긴 데서 이어 받는 것은 서버 정적 파일의
  ETag·Range에 기댑니다(`sendFile`).
- **걸음 수는 Health Connect `connect-client:1.1.0-alpha12`로 읽습니다.** 1.1.0 정식판은 AGP 8.9.1·compileSdk 36·Kotlin 2(표준
  라이브러리 2.0)를 요구해 지금 도구(AGP 8.5.2·compileSdk 35·Kotlin 1.9.24)로는 빌드되지 않습니다 — 도구를 올리는 일과 함께 바꿉니다.
  Health Connect 권한 창은 **권한 안내 화면이 없으면 아예 뜨지 않습니다**(`HealthPermissionsActivity`와 Android 14+의
  `ViewPermissionUsageActivity` 별칭, 매니페스트). Health Connect는 허락받기 30일 전보다 오래된 걸음을 주지 않으므로 하루치를
  받아 적어 둡니다(`StepCountEntity`) — 그날 것은 **늘기만** 고칩니다(다른 기기가 더 많이 본 기록을 덮지 않게).
- **걷기 기록 서비스는 번호가 아니라 syncId로 이어 적습니다**(`WalkDao.updateProgress`). 걷는 사이에 통째로 가져오기·병합이 오면
  번호가 다시 매겨지고, `AppDataImporter.importSnapshot`은 **걷는 중인 걷기를 남겨 두었다가 다시 넣습니다.** 걷는 중인 걷기는
  동기화·내보내기에 싣지 않고(`WalkDao.getFinished`), 서비스가 죽어 남은 것은 다음에 앱이 켜질 때 마지막으로 적은 때로 마무리합니다.
- **지도는 OpenStreetMap 타일을 앱이 직접 받습니다**(`AppContainer.mapTileImageLoader` — 앱을 밝히는 User-Agent, 한 서버에 동시에
  둘, 디스크 캐시, 보이는 칸만). 지도 귀퉁이의 "© OpenStreetMap"은 쓰는 조건이라 지우지 않습니다. **웹은 타일을 부르지 않고 길의
  모양만 그립니다** — 브라우저가 바깥 타일 서버에 청하면 이 서버의 주소(Tailscale 이름)가 함께 갑니다.
- **목표 타이머는 이 기기에만 있습니다**(`SettingsStore.goalTimerFlow` — 시작한 때만 적어 두고 그때그때 빼서 셉니다). 남기기를
  눌러야 기록(`GoalTimeLogEntity`)이 되어 동기화됩니다. 한 번에 하나이고, 끝낸 뒤에도 남기기 전까지 잰 시간을 들고 있습니다. 타이머의
  목표가 (다른 기기에서) 지워지면 없는 것으로 봅니다 — 남길 곳 없는 타이머가 새 타이머를 막지 않게(`AppGoodWordsApp`).
- **위치는 AI에 가지 않습니다**(사용자가 정함, 2026-11-07). AI가 보는 하루(`DayDigest`)에는 길을 뺀 `WalkSummary`만 담기고, AI에
  가는 걷기는 `Walking.factLine`의 숫자뿐입니다(`WalkPromptTest`가 길·좌표가 섞이지 않는지 봅니다).
- **자판이 올라와도 창은 줄지 않습니다**(가장자리까지 그리는 창 — Android 15 에뮬레이터에서 확인, `adjustResize`는 자판 높이만
  알려 줍니다). **1.37.2부터 모든 화면을 감싼 상자**(`AppGoodWordsApp`의 Scaffold 안 `Box`)가
  `consumeWindowInsets(innerPadding).imePadding()`으로 한 번에 비킵니다 — 새 화면은 따로 달 것이 없습니다. `consumeWindowInsets` 없이
  붙이면 아래 시스템 막대 몫이 겹쳐 입력 칸과 자판 사이에 빈 줄이 생깁니다. 화면 안의 `imePadding`(독후감·마무리)은 자판 몫이 이미
  쓰여 0이 됩니다. 대화상자(`AlertDialog`)는 제 창이라 이 상자 밖입니다(시스템이 자판 위로 올려 줍니다). 긴 글 화면의 버튼은 글 위에 둡니다.
- **여러 줄 글 칸에는 `Modifier.longTextBox()`**(키 240dp에서 멈춤, `LongTextBox.kt`)를 답니다. 칸이 끝없이 자라면 바깥 스크롤(목록·
  대화상자)은 쓰는 줄을 따라가지 않아, 스무 줄쯤부터 쓰는 줄이 자판 밑·창 아래로 사라졌습니다(1.37.1까지, 담기 화면과 일기 쓰기 창에서
  확인). 키를 멈추면 칸 안에서 스크롤되고, 칸 안 스크롤은 커서를 따라갑니다. 화면을 채우는 칸(독후감 `weight(1f)`)은 이미 그렇습니다.
  화면 높이를 채우는 글 칸(`weight(1f)`, 독후감)도 같습니다 — 1.33.0까지 독후감 화면은 "창이 준다"고 보고 비키지 않아 글 칸
  아래쪽이 자판에 깔렸습니다(1.33.1에서 고침). 글 칸을 새로 만들면 자판을 띄워 칸 아래 끝이 자판 위에 있는지 눈으로 봅니다.

## 이 앱이 지키는 원칙

어기면 기능이 아니라 잔소리가 됩니다.

- **못 한 것을 세지 않습니다.** "0일 연속"·빠진 날·남은 개수 대신 **다음 하나**와 한 것만 말합니다.
- **셈한 것은 저장하지 않고 기록에서 다시 셉니다**(연속·점수·통계·목표의 실천·목표에 들인 시간).
- **목표에 들인 시간은 쌓은 것만 말합니다**(사용자가 정함, 2026-11-08) — 목표치·%·"부족"이 없습니다. 목표 탭은 기한이나 목표치로
  재지 않습니다.
- 하루 점수에 기분을 넣지 않습니다. 걷기는 넣되 **걸음 수가 아니라 걸은 날인지로** 셉니다(덤도 하나) — 많이 걸은 날 하나로
  덤이 차지 않고, 모자란 걸음을 세지 않습니다.
- **값이 드는 일은 사용자가 정하고 몰래 돌지 않습니다** — 횟수·주기·배경 스위치가 설정에 보입니다. 알리기만 하는 것은 아무것도
  만들지 않고, 가벼운 쪽은 AI를 부르지 않습니다.
- AI에 못 붙어도 막다른 길이 아닙니다 — 미리 보기와 복사되는 글은 같고, 붙여넣은 답은 형식이 어긋나도 버리지 않습니다.
- 추천은 이미 가진 것을 되돌려 주지 않습니다(`ownedQuoteLines`). 지난 조언의 `strengths`·`guide`는 다시 싣지 않습니다.
- **내가 쓴 것은 남의 좋은 말인 척 돌아오지 않습니다**(`personalTypes` — 메모·개념·원칙·이상향·목표·롤모델·행복한 순간·좋아하는
  것 등은 알림·위젯·읽음·AI 추천 원문에서 빠집니다). 원칙에는 수행 버튼이 없습니다. 이은 줄과 이름이 나온 곳도 AI에
  가지 않습니다. 지난해 오늘(`OnThisDay`)은 따로 거릅니다 — 늘 거기 있는 것(기준·개념·목표 탭·좋아하는 것)은 빼고, 행복한
  순간은 그날로 적은 것이라 그 순간의 화면으로 돌아옵니다(글귀 상세가 아니라 — 사용자가 정함, 2026-11-13).
- 끈 기능을 켜 보라고 홈에 매일 띄우지 않습니다(한마디 칸·목표 한 줄은 켰거나 적었을 때만).
- 진동은 무게 셋(`tap`·`commit`·`celebrate`)뿐이고 한 동작에 한 번입니다.

## 작업을 마칠 때

1. 유닛·서버 시험(필요하면 계측)의 **실패·건너뜀이 0**인지 봅니다. 화면이 바뀌었으면 **에뮬레이터에서 실제로 눌러 봅니다.**
2. 커밋 메시지에 **무엇을 왜 바꿨는지와 검증 결과**를 적습니다. 다음 세션이 보는 것은 이것입니다.
3. **시키지 않아도 매번**, 새 세션·다른 도구가 저장소만 읽고 이어받을 수 있는지 봅니다(사용자가 정함, 2026-10-30). 겪은 함정·새
   제약·바뀐 명령은 이 파일에, 들어간 것·남긴 일·사용자와 일하는 방식은 `BACKLOG.md` "이어서 할 사람에게"에, 쓰는 법은
   `MANUAL.md`·`server/README.md`에 **그 작업의 커밋과 함께** 넣습니다. 맞지 않게 된 문서도 고치고, 문서를 새로 늘리지 않습니다.
4. 게시·배포·푸시는 **사용자가 말했을 때만** 합니다.
