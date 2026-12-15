#!/usr/bin/env node
import { spawn } from "node:child_process";
import { createHash, randomUUID, timingSafeEqual } from "node:crypto";
import { createServer } from "node:http";
import { mkdir, mkdtemp, readFile, readdir, rename, rm, stat, writeFile } from "node:fs/promises";
import { createReadStream, statSync } from "node:fs";
import { homedir, tmpdir } from "node:os";
import { delimiter, dirname, extname, join, normalize, resolve, sep } from "node:path";
import { fileURLToPath } from "node:url";

const appName = "오늘의 글귀";
// 할 일에 반복(repeatRule)과 다음 회차를 만든 때(repeatedAt)가 생겼습니다(사용자가 정함, 2026-11-19). 옛 서버는 할 일의 모르는
// 칸을 버리고, 옛 앱은 받은 반복을 버린 채 할 일을 고쳐 올려 여기 것까지 한 번뿐인 할 일로 되돌리므로 형식을 올립니다. 같은 할 일
// 판정에도 반복이 들어갑니다. 29는 루틴의 요일·시각(2026-11-17), 28은 할 일의 사진(2026-11-15), 27은 행복한 순간·좋아하는 것과
// 기록끼리 이은 줄(2026-11-12), 26은 목표에 들인 시간(2026-11-08), 25는 걸음 수·걷기(2026-11-07), 24는 같은 날 기분을 합쳐
// 지우는 옛 앱과 가르려고 올렸습니다(2026-10-29).
// 32는 공부 노트의 핵심 카드(studyCards, 2026-12-11): 옛 앱은 받은 카드를 버린 채 통째로 올려 여기 카드까지 지울 수 있다.
// 31은 글귀가 돌아오는 빈도(rotation, 2026-12-09).
const schemaVersion = 32;
/** 핵심 카드의 상자 수와 물음·답 길이. 앱 `StudyCards`와 같다. */
const maxStudyCardBox = 5;
const maxStudyCardQuestionLength = 200;
const maxStudyCardAnswerLength = 500;
/** 한 번에 남길 수 있는 들인 시간(분). 앱 `GoalTime.MAX_MINUTES`와 같다 — 타이머를 잊어도 하루를 넘겨 쌓이지 않게. */
const maxGoalTimeMinutes = 24 * 60;
/** 시간 기록에 적은 글(과정)의 길이 한도. 하루치 일기보다 길 까닭이 없다. */
const maxGoalTimeNoteLength = 10_000;
/** 이 기간보다 오래 꺼져 있던 기기가 다시 붙으면, 그 사이 지운 항목이 되살아날 수 있다. */
const deletionRetentionDays = 90;
/** 걷기의 지나온 길(polyline)이 이보다 길면 버린다. 몇 시간을 걸어도 수십 KB다. */
const maxWalkPathLength = 500_000;
/**
 * 일기 물음의 답을 이어 붙일 때 쓰는 구분자.
 * 답에는 쉼표도 줄바꿈도 들어가므로 글자가 아닌 것을 쓴다.
 * 앱 `SyncDeduplicator.ANSWER_SEPARATOR`와 같은 값이어야 지문이 어긋나지 않는다.
 */
const answerSeparator = "\u001F";
const here = dirname(fileURLToPath(import.meta.url));
const defaultWebRoot = join(here, "web");
const defaultDbPath = join(here, "app-good-words.db.json");

/**
 * 첨부 파일 규칙.
 *
 * 파일은 내용 해시로 이름 짓습니다. 같은 사진을 여러 번 올려도 한 벌만 남고, 한 번 올라간 파일은
 * 내용이 바뀌지 않아 캐시가 안전합니다. 기기와 웹이 가리키는 주소는
 * `appgoodwords://attachment/{sha256}.{확장자}`이고, 실제 파일은 DB 옆 `attachments/`에 있습니다.
 *
 * 사진·동영상·소리만 받습니다. 아무 파일이나 받으면 서버가 파일 창고가 되고,
 * 브라우저에서 열리는 형식(SVG·HTML)은 스크립트를 품을 수 있어 막습니다.
 */
const attachmentScheme = "appgoodwords://attachment/";
const attachmentIdPattern = /^[a-f0-9]{64}\.[a-z0-9]{1,5}$/;
const attachmentMaxBytes = Number(process.env.APP_GOOD_WORDS_MAX_UPLOAD || 100 * 1024 * 1024);
/**
 * JSON 요청 몸의 상한(보안 점검, 2026-12-16). 상한이 없으면 끝없이 보내는 요청 하나로 서버 메모리가 바닥납니다.
 * 동기화는 기록 전체(첨부 제외)를 한 번에 보낼 수 있어 넉넉히 잡습니다 — 그날 운영 DB가 4.6MB였습니다.
 */
const jsonMaxBytes = Number(process.env.APP_GOOD_WORDS_MAX_JSON || 64 * 1024 * 1024);
const attachmentExtensions = new Map([
  ["image/jpeg", "jpg"],
  ["image/png", "png"],
  ["image/gif", "gif"],
  ["image/webp", "webp"],
  ["image/heic", "heic"],
  ["image/heif", "heif"],
  ["video/mp4", "mp4"],
  ["video/webm", "webm"],
  ["video/quicktime", "mov"],
  ["video/3gpp", "3gp"],
  ["audio/mpeg", "mp3"],
  ["audio/mp4", "m4a"],
  ["audio/aac", "aac"],
  ["audio/ogg", "ogg"],
  ["audio/wav", "wav"],
  ["audio/x-wav", "wav"],
  ["audio/webm", "weba"],
  ["audio/amr", "amr"],
]);
// 확장자 하나에 형식이 여럿인 경우(wav)에는 먼저 적은 것을 씁니다.
const attachmentMimes = new Map();
for (const [mime, ext] of attachmentExtensions) {
  if (!attachmentMimes.has(ext)) attachmentMimes.set(ext, mime);
}

/** 보관함에 담기는 종류. 앱 `ContentType`과 같은 이름이어야 한다. */
// 이상향·목표·롤모델(VISION·GOAL·ROLE_MODEL)은 목표 탭의 기록입니다. 23부터 들어왔습니다.
// 행복한 순간·좋아하는 것(HAPPY_MOMENT·LIKE)은 보관함 행복 칸의 기록입니다. 27부터 들어왔습니다.
const contentTypes = new Set([
  "QUOTE", "LINK", "VIDEO", "IDEA", "INBOX", "MEMO", "NOT_TO_DO", "CONCEPT", "PRINCIPLE", "VISION", "GOAL", "ROLE_MODEL",
  "HAPPY_MOMENT", "LIKE",
]);
/** 읽음으로 세지 않는 종류. 앱 `ContentType.personalTypes`와 같아야 한다. */
const personalContentTypes = new Set([
  "INBOX", "MEMO", "NOT_TO_DO", "CONCEPT", "PRINCIPLE", "VISION", "GOAL", "ROLE_MODEL", "HAPPY_MOMENT", "LIKE",
]);
/**
 * 읽음으로 세는 종류(앱 `ContentType.readingTypes`와 같아야 한다). 아이디어는 1.33.4부터 읽음을 세지 않는다(사용자가 정함,
 * 2026-12-07 — 아이디어 목록에서 읽음 기능 제거). 지난 읽음 기록은 지우지 않는다.
 */
const readingContentTypes = new Set(["QUOTE", "LINK", "VIDEO"]);
// 글귀가 홈·위젯·알림에 돌아오는 빈도(앱 QuoteRotation, 사용자가 정함 2026-12-09). 모르는 값은 보통으로 둡니다.
const quoteRotations = new Set(["NORMAL", "MORE", "LESS", "OFF"]);
/**
 * 이을 수 있는 기록의 종류(앱 `RecordKind`와 같아야 한다). 이름은 삭제 표식의 종류 이름과 같다.
 * 모르는 종류의 줄은 버린다.
 */
const recordKinds = new Set(["CONTENT_ITEM", "DIARY", "BOOK", "ROUTINE", "TODO", "WALK"]);
/** 목표 탭의 기록. 제목만 있으면 되고, 이어 둔 루틴(linkedRoutineSyncIds)을 들고 다닙니다. */
const goalContentTypes = new Set(["VISION", "GOAL", "ROLE_MODEL"]);
const eventTypes = new Set(["SURFACED", "SHOWN", "CONFIRMED"]);
const triggers = new Set([
  "APP_LAUNCH",
  "MANUAL_REFRESH",
  "REMINDER_NOTIFICATION",
  "DETAIL_OPEN",
  "NOTIFICATION_TAP",
  "DETAIL_CHECK",
  "TEST_NOTIFICATION",
  "WIDGET_REFRESH",
]);
const deletionEntityTypes = new Set([
  "CONTENT_ITEM",
  "EXPOSURE_EVENT",
  "ROUTINE",
  "ROUTINE_CHECK",
  "ROUTINE_MEMO",
  "CONTENT_MEMO",
  "DIARY",
  "TODO",
  "BOOK",
  "GROWTH_REPORT",
  "MOOD_LOG",
  "BOOK_READING_LOG",
  "STEP_COUNT",
  "WALK",
  "GOAL_TIME_LOG",
  "RECORD_LINK",
  "STUDY_CARD",
]);

const bookStatuses = new Set(["READING", "FINISHED"]);
/** 성장 피드백을 돌리는 주기. 앱 `ReportPeriod`와 같은 이름이어야 한다. */
const reportPeriods = new Set(["DAILY", "WEEKLY", "MONTHLY", "MANUAL"]);
/** 책에서 뽑은 글귀에 붙는 카테고리. 앱 AppRepository.BOOK_CATEGORY와 같아야 한다. */
const bookCategory = "독서";
/** 글귀에서 뽑은 루틴에 붙는 카테고리. 앱 AppRepository.PRACTICE_CATEGORY와 같아야 한다. */
const practiceCategory = "글귀에서";

const defaultSettings = {
  remindersEnabled: true,
  intervalMinutes: 360,
  preferredHour: 9,
  preferredMinute: 0,
  repeatEndHour: 22,
  repeatEndMinute: 0,
  categoryFilter: "",
  showOnLaunch: true,
  lockScreenVisible: true,
  notificationSoundEnabled: true,
  dailySummaryEnabled: true,
  summaryHour: 21,
  summaryMinute: 0,
};

const config = parseArgs(process.argv.slice(2));
let writeQueue = Promise.resolve();

const server = createServer((request, response) => {
  route(request, response).catch((error) => {
    const statusCode = error instanceof HttpError ? error.statusCode : 500;
    sendJson(response, statusCode, { error: error.message || "서버 오류가 발생했습니다." });
  });
});
server.listen(config.port, config.host, async () => {
  if (config.seed) {
    await withDb((db) => {
      if (db.items.length > 0) return { seeded: false };
      const item = saveContent(db, {
        type: "QUOTE",
        title: "시작",
        body: "작게 남긴 문장이 하루의 방향을 바꿀 수 있습니다.",
        author: "AppGoodWords",
        category: "동기부여",
        tags: ["시작", "기록"],
        isFavorite: true,
      });
      saveContent(db, {
        type: "LINK",
        title: "Atomic Habits Summary",
        body: "작은 습관을 시스템으로 만드는 방법",
        author: "James Clear",
        sourceUrl: "https://jamesclear.com/atomic-habits",
        category: "습관",
        tags: ["습관", "시스템"],
      });
      saveRoutine(db, {
        title: "오늘 읽은 글귀 정리",
        note: "읽음으로 표시한 항목 중 하나를 메모로 남깁니다.",
        category: "기록",
        reminderEnabled: true,
      });
      recordContentEvent(db, item.id, "SURFACED", "MANUAL_REFRESH", false);
      return { seeded: true };
    });
  }
  // `--port 0`으로 띄우면 OS가 빈 포트를 고릅니다. 실제 붙은 포트를 적어야 시험이 찾아옵니다.
  console.log(`AppGoodWords server running at http://${config.host}:${server.address().port}`);
  console.log(`DB file: ${config.dbPath}`);
  console.log(`Attachments: ${config.attachmentsDir}`);
  if (config.apiKey) console.log("API key protection is enabled.");
  if (config.openAiKey) console.log("AI growth feedback is enabled (OPENAI_API_KEY).");
  if (config.anthropicKey) console.log("AI growth feedback is enabled (ANTHROPIC_API_KEY).");
  for (const plan of Object.values(aiProviders)) {
    if (!plan.cli) continue;
    const executable = resolveCli(plan);
    if (executable) console.log(`AI growth feedback is enabled (${plan.label}: ${executable}).`);
  }
  // 로그인 직후에는 Ollama가 이 서버보다 늦게 뜰 수 있어, 못 찾아도 적지 않습니다. 요청마다 다시 찾습니다.
  ollamaModels().then(
    (models) => {
      const model = ollamaDefaultModel || models[0];
      if (model) console.log(`AI growth feedback is enabled (Ollama: ${ollamaUrl}, ${model}).`);
    },
    () => {},
  );
});

async function route(request, response) {
  const url = new URL(request.url, `http://${request.headers.host || "localhost"}`);
  if (request.method === "OPTIONS") {
    sendNoContent(response);
    return;
  }
  if (!url.pathname.startsWith("/api")) {
    await serveStatic(request, response, url.pathname);
    return;
  }
  if (!isAuthorized(request, url.pathname)) {
    sendJson(response, 401, { error: "API key가 필요합니다." });
    return;
  }

  const parts = url.pathname.split("/").filter(Boolean);
  const method = request.method || "GET";

  if (method === "GET" && url.pathname === "/api/health") {
    sendJson(response, 200, { ok: true, schemaVersion });
    return;
  }
  if (method === "GET" && url.pathname === "/api/snapshot") {
    sendJson(
      response,
      200,
      snapshot(await loadDb(), url.searchParams.get("since"), url.searchParams.get("epoch"))
    );
    return;
  }
  if (method === "PUT" && url.pathname === "/api/snapshot") {
    const payload = await readJson(request);
    const saved = await withDb((db) => replaceSnapshot(db, payload));
    sendJson(response, 200, snapshot(saved));
    return;
  }
  // 교체가 아니라 합치기. 여러 기기에서 각각 편집해도 한쪽이 사라지지 않는다.
  if (method === "POST" && url.pathname === "/api/sync") {
    const payload = await readJson(request);
    // `since`를 주면 그 뒤에 바뀐 것만 돌려줍니다. 보내는 쪽도 바뀐 것만 보내면 됩니다.
    const since = url.searchParams.get("since") ?? payload.since;
    const epoch = url.searchParams.get("epoch") ?? payload.epoch;
    const merged = await withDb((db) => mergeSnapshot(db, payload));
    sendJson(response, 200, snapshot(merged, since, epoch ?? null));
    return;
  }
  if (method === "GET" && url.pathname === "/api/content") {
    sendJson(response, 200, { items: sortDesc((await loadDb()).items, "createdAt") });
    return;
  }
  if (method === "POST" && url.pathname === "/api/content") {
    const payload = await readJson(request);
    const item = await withDb((db) => saveContent(db, payload));
    sendJson(response, 201, item);
    return;
  }
  if (method === "GET" && url.pathname === "/api/events") {
    sendJson(response, 200, { events: sortDesc((await loadDb()).exposureEvents, "occurredAt") });
    return;
  }
  if (method === "DELETE" && url.pathname === "/api/events") {
    const ids = parseIds(url.searchParams.get("ids"));
    const result = await withDb((db) => deleteWithTombstone(db, db.exposureEvents, ids, "EXPOSURE_EVENT"));
    sendJson(response, 200, { deleted: result.deleted });
    return;
  }
  if (method === "POST" && url.pathname === "/api/growth-feedback") {
    const payload = await readJson(request);
    const result = await askAi(payload);
    sendJson(response, 200, result);
    return;
  }
  if (method === "GET" && url.pathname === "/api/ai-models") {
    sendJson(response, 200, await listAiModels(url.searchParams.get("provider")));
    return;
  }
  if (method === "POST" && url.pathname === "/api/ai-models/resolve") {
    const payload = await readJson(request);
    sendJson(response, 200, await resolveAiModels(payload));
    return;
  }
  if (method === "GET" && url.pathname === "/api/routines") {
    sendJson(response, 200, { routines: sortedRoutines((await loadDb()).routines) });
    return;
  }
  if (method === "POST" && url.pathname === "/api/routines") {
    const payload = await readJson(request);
    const routine = await withDb((db) => saveRoutine(db, payload));
    sendJson(response, 201, routine);
    return;
  }
  if (method === "GET" && url.pathname === "/api/diaries") {
    sendJson(response, 200, { diaries: sortDiaries((await loadDb()).diaries) });
    return;
  }
  if (method === "POST" && url.pathname === "/api/diaries") {
    const payload = await readJson(request);
    const diary = await withDb((db) => saveDiary(db, payload));
    sendJson(response, 201, diary);
    return;
  }
  if (method === "GET" && url.pathname === "/api/todos") {
    sendJson(response, 200, { todos: sortTodos((await loadDb()).todos) });
    return;
  }
  if (method === "POST" && url.pathname === "/api/todos") {
    const payload = await readJson(request);
    const todo = await withDb((db) => saveTodo(db, payload));
    sendJson(response, 201, todo);
    return;
  }
  if (method === "GET" && url.pathname === "/api/books") {
    sendJson(response, 200, { books: sortDesc((await loadDb()).books, "updatedAt") });
    return;
  }
  if (method === "POST" && url.pathname === "/api/books") {
    const payload = await readJson(request);
    const book = await withDb((db) => saveBook(db, payload));
    sendJson(response, 201, book);
    return;
  }
  if (method === "POST" && url.pathname === "/api/attachments") {
    sendJson(response, 201, await saveAttachment(request));
    return;
  }
  if (method === "GET" && url.pathname === "/api/attachments") {
    sendJson(response, 200, await attachmentUsage(await loadDb()));
    return;
  }
  if (method === "GET" && url.pathname === "/api/summary/today") {
    sendJson(response, 200, todaySummary(await loadDb()));
    return;
  }
  if (method === "GET" && url.pathname === "/api/categories") {
    const categories = [...new Set((await loadDb()).items.map((item) => item.category).filter(Boolean))].sort();
    sendJson(response, 200, { categories });
    return;
  }

  if (parts[0] === "api" && parts[1] === "content" && parts[2]) {
    await routeContentMember(method, parts, request, response);
    return;
  }
  if (parts[0] === "api" && parts[1] === "routines" && parts[2]) {
    await routeRoutineMember(method, parts, request, response);
    return;
  }
  if (parts[0] === "api" && parts[1] === "routine-memos" && parts[2]) {
    await routeMemoMember(method, parts, response);
    return;
  }
  if (parts[0] === "api" && parts[1] === "routine-checks" && parts[2]) {
    await routeCheckMember(method, parts, response);
    return;
  }
  if (parts[0] === "api" && parts[1] === "content-memos" && parts[2]) {
    await routeContentMemoMember(method, parts, response);
    return;
  }
  if (parts[0] === "api" && parts[1] === "diaries" && parts[2]) {
    await routeDiaryMember(method, parts, request, response);
    return;
  }
  if (parts[0] === "api" && parts[1] === "todos" && parts[2]) {
    await routeTodoMember(method, parts, request, response);
    return;
  }
  if (parts[0] === "api" && parts[1] === "books" && parts[2]) {
    await routeBookMember(method, parts, request, response);
    return;
  }
  if (parts[0] === "api" && parts[1] === "attachments" && parts[2]) {
    await sendAttachment(request, method, parts[2], response);
    return;
  }

  sendJson(response, 404, { error: "엔드포인트를 찾을 수 없습니다." });
}

async function routeContentMember(method, parts, request, response) {
  const itemId = Number(parts[2]);
  const action = parts[3] || "";
  if (!Number.isFinite(itemId) || itemId <= 0) {
    sendJson(response, 400, { error: "항목 ID가 올바르지 않습니다." });
    return;
  }

  if (method === "GET" && !action) {
    const item = (await loadDb()).items.find((candidate) => candidate.id === itemId);
    sendJson(response, item ? 200 : 404, item || { error: "항목을 찾을 수 없습니다." });
    return;
  }
  if (method === "PUT" && !action) {
    const payload = await readJson(request);
    const item = await withDb((db) => saveContent(db, payload, itemId));
    sendJson(response, 200, item);
    return;
  }
  if (method === "DELETE" && !action) {
    const result = await withDb((db) => {
      const goal = db.items.find((item) => item.id === itemId);
      const deleted = deleteWithTombstone(db, db.items, [itemId], "CONTENT_ITEM").deleted;
      // 표식을 안 남기면 지운 메모가 다음 병합에 되살아나 주인 없는 메모로 떠돈다.
      deleteWithTombstone(
        db,
        db.contentMemos,
        db.contentMemos.filter((memo) => memo.contentItemId === itemId).map((memo) => memo.id),
        "CONTENT_MEMO",
      );
      // 목표면 들인 시간도 같다(앱 AppRepository.deleteContent와 같게).
      if (goal?.syncId) {
        deleteWithTombstone(
          db,
          db.goalTimeLogs,
          db.goalTimeLogs.filter((log) => log.goalSyncId === goal.syncId).map((log) => log.id),
          "GOAL_TIME_LOG",
        );
        // 공부 노트면 핵심 카드도 같다(앱 AppRepository.deleteContent와 같게).
        deleteWithTombstone(
          db,
          db.studyCards,
          db.studyCards.filter((card) => card.noteSyncId === goal.syncId).map((card) => card.id),
          "STUDY_CARD",
        );
      }
      return { deleted };
    });
    sendJson(response, 200, { deleted: result.deleted });
    return;
  }
  if (method === "POST" && action === "routines") {
    const payload = await readJson(request, true);
    const routine = await withDb((db) => {
      const item = requireItem(db, itemId);
      return extractRoutineFromContent(db, item, payload);
    });
    sendJson(response, 201, routine);
    return;
  }
  if (method === "POST" && action === "book-review") {
    const payload = await readJson(request);
    const result = await withDb((db) => classifyInboxAsBookReview(db, itemId, payload));
    sendJson(response, 200, result);
    return;
  }
  if (method === "POST" && action === "memos") {
    const payload = await readJson(request);
    const memo = await withDb((db) => {
      const item = requireItem(db, itemId);
      return saveContentMemo(db, {
        ...payload,
        contentItemId: item.id,
        contentTitle: item.title || item.body.slice(0, 24),
      });
    });
    sendJson(response, 201, memo);
    return;
  }
  if (method === "POST" && action === "favorite") {
    const payload = await readJson(request);
    const item = await withDb((db) => {
      const found = requireItem(db, itemId);
      found.isFavorite = Boolean(payload.isFavorite);
      return found;
    });
    sendJson(response, 200, item);
    return;
  }
  if (method === "POST" && action === "surface") {
    const payload = await readJson(request, true);
    const event = await withDb((db) =>
      recordContentEvent(db, itemId, "SURFACED", normalizeEnum(payload.trigger, triggers, "MANUAL_REFRESH"), false),
    );
    sendJson(response, 201, event);
    return;
  }
  if (method === "POST" && action === "view") {
    const payload = await readJson(request, true);
    const event = await withDb((db) =>
      recordContentEvent(db, itemId, "SHOWN", normalizeEnum(payload.trigger, triggers, "DETAIL_OPEN"), false),
    );
    sendJson(response, 201, event);
    return;
  }
  if (method === "POST" && action === "confirm") {
    const payload = await readJson(request, true);
    const result = await withDb((db) => ({
      confirmed: markConfirmedOnce(db, itemId, normalizeEnum(payload.trigger, triggers, "DETAIL_CHECK")),
      confirmedTodayIds: todayConfirmedIds(db),
    }));
    sendJson(response, 200, result);
    return;
  }
  if (method === "POST" && action === "toggle-confirm") {
    const payload = await readJson(request, true);
    const result = await withDb((db) => ({
      confirmed: toggleConfirmed(db, itemId, normalizeEnum(payload.trigger, triggers, "DETAIL_CHECK")),
      confirmedTodayIds: todayConfirmedIds(db),
    }));
    sendJson(response, 200, result);
    return;
  }
  sendJson(response, 404, { error: "엔드포인트를 찾을 수 없습니다." });
}

/**
 * 기기 대신 AI에게 물어봐 줍니다.
 *
 * 열쇠를 서버 한 곳에만 두려는 것입니다. 기기를 새로 붙일 때마다 다시 넣지 않아도 되고,
 * 폰을 잃어버려도 열쇠가 함께 나가지 않습니다.
 *
 * **서버는 물음을 만들지 않습니다.** 무엇이 나가는지는 기기가 정하고, 여기서는 그대로 전달만
 * 합니다. 서버가 기록을 다시 읽어 물음을 짜면, 사용자가 앱에서 "일기 본문은 빼고" 정해 둔 것이
 * 서버 쪽에서 조용히 뒤집힐 수 있습니다.
 *
 * 어디에 물어볼지도 기기가 정합니다(`provider`). 서버는 그에 맞는 열쇠를 골라 쓸 뿐입니다.
 * 옛 앱은 이 값을 보내지 않으므로, 없으면 OpenAI로 읽습니다.
 *
 * 길이 셋입니다. 열쇠로 HTTP API를 부르는 길(`askHttp`), 이 서버에 로그인해 둔
 * Claude Code·Codex CLI를 그대로 돌리는 길(`askCli`), 이 PC에서 도는 Ollama에 묻는 길
 * (`askOllama`)입니다. 뒤의 둘은 열쇠가 없어도 됩니다. 어느 길이든 돌려주는 모양은 같습니다 — `{ text, model }`.
 *
 * `model`은 **실제로 답한 모델**입니다. 앱은 "Sonnet 최신"(`sonnet`)이나 "CLI 기본"(빈 값)처럼 세대를 적지 않고
 * 물을 수 있어서, 돌아보기에 무엇이 썼는지 남기려면 답한 쪽이 알려 줘야 합니다. 알 수 없으면 물은 이름을 그대로
 * 돌려줍니다(빈 값일 수 있음). 옛 앱은 이 칸을 읽지 않습니다.
 */
async function askAi(payload) {
  const system = text(payload?.system);
  const user = text(payload?.user);
  if (!user) throw new HttpError(400, "물어볼 내용이 비어 있습니다.");

  const provider = text(payload?.provider).toLowerCase() || "openai";
  const plan = aiProviders[provider];
  if (!plan) throw new HttpError(400, `모르는 AI 공급자입니다: ${provider}`);

  const model = text(payload?.model);
  const effort = aiEffort(payload?.effort);
  const ask = plan.cli ? askCli : plan.local ? askOllama : askHttp;
  return ask(plan, system, user, model, effort);
}

/**
 * 생각 깊이(effort, 앱 1.35.0 설정 → AI). 공급자 넷(OpenAI·Claude API·Claude CLI·Codex CLI)이 모두 받는 다섯 단계만
 * 받습니다. 빈 값·모르는 값은 "기본" — 아무것도 보내지 않고 공급자 기본을 따릅니다. 옛 앱은 보내지 않아 지금과 같습니다.
 */
const aiEfforts = ["low", "medium", "high", "xhigh", "max"];

function aiEffort(value) {
  const effort = text(value).toLowerCase();
  return aiEfforts.includes(effort) ? effort : "";
}

/** Ollama는 단계가 없어 켜고 끄기만 합니다. 보통 이상이면 켭니다. */
function ollamaThinks(effort) {
  return aiEfforts.indexOf(effort) >= aiEfforts.indexOf("medium");
}

/**
 * 생각 깊이에 따라 기다리는 시간. 더 높게는 두 배, 최대는 세 배를 기다립니다 — 깊이 생각하라 해 놓고 평소 시간에 끊으면
 * 고른 보람이 없습니다. 앱도 같은 배수만큼 더 기다립니다(`AiEffort.timeoutFactor`).
 */
function aiTimeoutFor(effort) {
  return aiTimeoutMs * (effort === "max" ? 3 : effort === "xhigh" ? 2 : 1);
}

async function askHttp(plan, system, user, model, effort = "") {
  const key = plan.key();
  if (!key) {
    throw new HttpError(
      503,
      `서버에 ${plan.label} 열쇠가 없습니다. ${plan.envName}을 넣고 서버를 다시 띄우거나, 앱 설정에 열쇠를 넣어 주세요.`,
    );
  }

  let response;
  try {
    response = await fetch(plan.url, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...plan.headers(key) },
      body: JSON.stringify(plan.body(system, user, model, effort)),
      // 글을 쓰는 데 시간이 걸립니다. 그래도 영영 붙들고 있지는 않습니다.
      signal: AbortSignal.timeout(aiTimeoutFor(effort)),
    });
  } catch (error) {
    throw new HttpError(502, `AI에 연결하지 못했습니다: ${error.message}`);
  }

  const raw = await response.text();
  if (!response.ok) {
    // 응답 본문을 그대로 넘기면 열쇠 조각이 섞여 나올 수 있어 message만 뽑습니다.
    let detail = "";
    try {
      detail = JSON.parse(raw)?.error?.message || "";
    } catch {
      detail = "";
    }
    throw new HttpError(502, `AI 요청이 실패했습니다(${response.status})${detail ? `: ${detail}` : ""}`);
  }

  let parsed;
  try {
    parsed = JSON.parse(raw);
  } catch {
    throw new HttpError(502, "AI 응답을 읽지 못했습니다.");
  }
  // 두 API 모두 답에 `model`을 싣습니다. 거절을 다른 모델이 이어받았으면 그 이름일 수 있습니다.
  return { text: plan.read(parsed), model: text(parsed?.model) || model };
}

/**
 * 이 PC에서 도는 Ollama에 묻습니다.
 *
 * 열쇠도 구독도 없고, 기록이 이 PC 밖으로 나가지 않습니다. 주소는 서버를 띄울 때의
 * `APP_GOOD_WORDS_OLLAMA_URL`에서만 읽습니다 — 기기가 보낸 주소로 부르면, 서버가 남이 시키는
 * 아무 곳에나 요청을 대신 보내 주는 꼴이 됩니다.
 *
 * 앱은 이 PC에 어떤 모델을 받아 두었는지 모릅니다. 모델을 비워 보내면 서버가 고릅니다(`ollamaModel`).
 */
async function askOllama(plan, system, user, model, effort = "") {
  const chosen = model || (await ollamaModel());
  let response;
  let raw;
  try {
    response = await fetch(`${ollamaUrl}/api/chat`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(plan.body(system, user, chosen, effort)),
      signal: AbortSignal.timeout(aiTimeoutFor(effort)),
    });
    // 스트리밍을 끄면 다 쓴 뒤에야 본문이 옵니다. 기다리는 시간도 여기까지 셉니다.
    raw = await response.text();
  } catch (error) {
    if (error?.name === "TimeoutError") {
      throw new HttpError(
        504,
        `Ollama(${chosen})가 ${Math.round(aiTimeoutFor(effort) / 1000)}초 안에 답하지 않았습니다. 더 작은 모델을 받아 쓰거나 APP_GOOD_WORDS_AI_TIMEOUT_MS를 늘려 주세요.`,
      );
    }
    throw ollamaUnreachable();
  }

  // Ollama는 사유를 `{"error":"..."}`에 글 한 줄로 싣습니다. OpenAI·Claude처럼 객체가 아닙니다.
  let parsed;
  try {
    parsed = JSON.parse(raw);
  } catch {
    throw new HttpError(502, `Ollama 응답을 읽지 못했습니다(${response.status}).`);
  }
  if (!response.ok) {
    throw new HttpError(502, `Ollama 요청이 실패했습니다(${response.status})${parsed?.error ? `: ${text(parsed.error)}` : ""}`);
  }
  const answer = plan.read(parsed);
  if (!answer) throw new HttpError(502, `Ollama(${chosen})가 빈 답을 돌려주었습니다.`);
  return { text: answer, model: text(parsed?.model) || chosen };
}

/**
 * 기기가 모델을 고르지 않았을 때 쓸 모델.
 *
 * `APP_GOOD_WORDS_OLLAMA_MODEL`로 정해 두었으면 그것이고, 아니면 받아 둔 모델 가운데 가장 최근에
 * 받은 것입니다. 요청마다 다시 묻습니다 — 새 모델을 받아도 서버를 다시 띄울 필요가 없습니다.
 */
async function ollamaModel() {
  if (ollamaDefaultModel) return ollamaDefaultModel;
  const [latest] = await ollamaModels();
  if (!latest) throw new HttpError(503, "Ollama에 받아 둔 모델이 없습니다. 서버 PC에서 `ollama pull <모델>`로 받아 주세요.");
  return latest;
}

/**
 * 글을 쓸 수 있는 모델 이름을 최근에 받은 것부터 늘어놓습니다.
 *
 * 임베딩 모델은 대화를 못 해서 고르면 오류만 돌아옵니다. 할 수 있는 일(`capabilities`)을 적어
 * 주지 않는 옛 Ollama에서는 거르지 않습니다.
 */
async function ollamaModels() {
  let parsed;
  try {
    const response = await fetch(`${ollamaUrl}/api/tags`, { signal: AbortSignal.timeout(10_000) });
    parsed = await response.json();
  } catch {
    throw ollamaUnreachable();
  }
  return (Array.isArray(parsed?.models) ? parsed.models : [])
    .filter((model) => !Array.isArray(model?.capabilities) || model.capabilities.includes("completion"))
    .sort((a, b) => (Date.parse(b?.modified_at) || 0) - (Date.parse(a?.modified_at) || 0))
    .map((model) => text(model?.name))
    .filter(Boolean);
}

function ollamaUnreachable() {
  return new HttpError(
    503,
    `Ollama(${ollamaUrl})에 연결하지 못했습니다. 서버 PC에서 Ollama가 떠 있는지 확인하고, 다른 주소에 띄웠으면 APP_GOOD_WORDS_OLLAMA_URL로 짚어 주세요.`,
  );
}

/**
 * 이 서버에 깔린 CLI(Claude Code·Codex)를 돌려 답을 받습니다.
 *
 * 열쇠 대신 CLI에 로그인해 둔 계정(구독)을 씁니다. 물음은 **명령줄 인자로 넘기지 않습니다.**
 * 인자는 `ps`로 남에게 보이고, 따옴표·`%`·줄바꿈이 섞이면 셸이 다르게 읽습니다. 사용자 글은
 * 표준 입력으로, 일러 주는 말은 임시 파일로 건넵니다. 인자로 나가는 것은 고정된 옵션과
 * 글자를 검사한 모델 이름, 우리가 지은 임시 경로뿐입니다.
 *
 * CLI는 도구 없이 글만 쓰게 돌립니다. 기록 속 문장이 "파일을 읽어라"고 해도 읽을 도구가 없고,
 * 작업 폴더도 빈 임시 폴더라 서버의 다른 것에 손댈 수 없습니다. 대화도 남기지 않습니다 —
 * 일기가 CLI 세션 기록으로 서버 디스크에 쌓이면 안 됩니다.
 */
async function askCli(plan, system, user, model, effort = "") {
  const { answer, answered } = await runCli(plan, system, user, model, effort);
  return { text: answer, model: answered || model };
}

/**
 * CLI를 한 번 돌려 답 글(`answer`)과, CLI가 알려 준 답한 모델(`answered`, 알려 주지 않으면 빈 값)을 돌려줍니다.
 * 물은 이름으로 메우지 않습니다 — 모델 이름 알아보기(`resolveAiModels`)는 알아낸 것과 모르는 것을 갈라야 합니다.
 */
async function runCli(plan, system, user, model, effort = "") {
  if (!aiModelPattern.test(model)) throw new HttpError(400, `모델 이름이 올바르지 않습니다: ${model}`);
  const executable = resolveCli(plan);
  if (!executable) {
    throw new HttpError(
      503,
      `서버에서 ${plan.label}(${plan.command})를 찾지 못했습니다. PATH에 넣거나 ${plan.envName}에 실행 파일 경로를 지정하고 서버를 다시 띄워 주세요.`,
    );
  }

  const workDir = await mkdtemp(join(tmpdir(), "appgoodwords-ai-"));
  try {
    const invocation = await plan.invocation({ system, user, model, effort, workDir });
    const timeoutMs = aiTimeoutFor(effort);
    const run = await runProcess(executable, invocation.args, { cwd: workDir, input: invocation.input, timeoutMs });
    if (run.timedOut) throw new HttpError(504, `${plan.label}가 ${Math.round(timeoutMs / 1000)}초 안에 답하지 않았습니다.`);
    const answer = await plan.read(run, workDir);
    if (!answer) throw new HttpError(502, `${plan.label}가 빈 답을 돌려주었습니다.`);
    return { answer, answered: plan.answeredModel(run) };
  } finally {
    await rm(workDir, { recursive: true, force: true });
  }
}

/**
 * CLI 실행 파일을 찾습니다. 환경 변수로 지정한 경로가 먼저고, 없으면 PATH를 뒤집니다.
 *
 * `spawn`은 Windows에서 `claude.cmd` 같은 확장자를 알아서 붙여 주지 않아 직접 찾습니다.
 * Windows에서는 확장자 없는 파일(Git Bash용 스크립트)은 건너뜁니다 — 실행할 수 없습니다.
 *
 * macOS에서 launchd로 띄우면 PATH가 `/usr/bin:/bin:/usr/sbin:/sbin`뿐이라, Homebrew나
 * npm으로 깐 CLI가 PATH에 없습니다. 흔히 깔리는 자리를 뒤에 붙여 한 번 더 봅니다 —
 * 그래도 못 찾으면 `APP_GOOD_WORDS_CLAUDE_CLI`·`APP_GOOD_WORDS_CODEX_CLI`로 짚어 줍니다.
 */
function resolveCli(plan) {
  const override = text(process.env[plan.envName]);
  if (override) return isFile(override) ? override : null;
  const extensions = process.platform === "win32" ? [".exe", ".cmd", ".bat", ".com"] : [""];
  for (const dir of [...(process.env.PATH || "").split(delimiter), ...extraCliDirs]) {
    if (!dir) continue;
    for (const extension of extensions) {
      const candidate = join(dir, plan.command + extension);
      if (isFile(candidate)) return candidate;
    }
  }
  return null;
}

/** PATH가 비어 있다시피 한 자리(launchd)에서 한 번 더 보는 곳. Windows에는 해당 없습니다. */
const extraCliDirs =
  process.platform === "win32"
    ? []
    : ["/opt/homebrew/bin", "/usr/local/bin", join(homedir(), ".local", "bin"), join(homedir(), ".bun", "bin")];

function isFile(path) {
  try {
    return statSync(path).isFile();
  } catch {
    return false;
  }
}

/**
 * 프로세스를 돌리고 끝나기를 기다립니다. 표준 입력으로 `input`을 넣고 표준 출력·오류를 모읍니다.
 *
 * `.cmd`·`.bat`는 `cmd.exe`를 거쳐야 돕니다. 그때는 인자를 우리가 직접 따옴표로 감쌉니다 —
 * `cmd.exe`는 인자 배열을 모르고 한 줄로만 받습니다. 여기 오는 인자는 고정 옵션과 검사한
 * 모델 이름, 임시 경로뿐이라 따옴표만으로 충분합니다. 시간을 넘기면 죽입니다.
 */
function runProcess(executable, args, { cwd, input, timeoutMs = aiTimeoutMs }) {
  return new Promise((resolvePromise, rejectPromise) => {
    const viaCmd = process.platform === "win32" && /\.(cmd|bat)$/i.test(executable);
    const child = viaCmd
      ? spawn(
          process.env.ComSpec || "cmd.exe",
          ["/d", "/s", "/c", `"${[executable, ...args].map(quoteForCmd).join(" ")}"`],
          { cwd, windowsVerbatimArguments: true, windowsHide: true, stdio: ["pipe", "pipe", "pipe"] },
        )
      : spawn(executable, args, { cwd, windowsHide: true, stdio: ["pipe", "pipe", "pipe"] });

    let stdout = "";
    let stderr = "";
    let timedOut = false;
    const timer = setTimeout(() => {
      timedOut = true;
      // Windows에서 `kill()`은 cmd.exe만 끝내고 그 밑의 CLI는 남깁니다. 나무째 끝냅니다.
      if (process.platform === "win32") {
        spawn("taskkill", ["/pid", String(child.pid), "/t", "/f"], { windowsHide: true, stdio: "ignore" });
      } else {
        child.kill();
      }
    }, timeoutMs);

    child.stdout.setEncoding("utf8").on("data", (chunk) => (stdout += chunk));
    child.stderr.setEncoding("utf8").on("data", (chunk) => (stderr += chunk));
    child.on("error", (error) => {
      clearTimeout(timer);
      rejectPromise(new HttpError(502, `AI CLI를 실행하지 못했습니다: ${error.message}`));
    });
    child.on("close", (code) => {
      clearTimeout(timer);
      resolvePromise({ code, stdout, stderr, timedOut });
    });
    child.stdin.on("error", () => {
      // CLI가 입력을 다 읽기 전에 끝나면 EPIPE가 납니다. 그 사유는 종료 코드와 stderr에 있습니다.
    });
    child.stdin.end(input, "utf8");
  });
}

function quoteForCmd(arg) {
  return `"${String(arg).replace(/"/g, "")}"`;
}

/** stderr 끝자락만 남깁니다. CLI가 배너를 길게 찍어서 통째로 돌려주면 사유가 묻힙니다. */
function tailLines(output, count = 3) {
  return String(output || "")
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter(Boolean)
    .slice(-count)
    .join(" ");
}

/**
 * 글을 쓰는 데 시간이 걸립니다. 그래도 영영 붙들고 있지는 않습니다.
 * 앱은 이보다 조금 더 기다리므로, 늘릴 때는 앱 `AiFeedbackClient`의 `readTimeout`도 함께 봅니다.
 */
const aiTimeoutMs = Number(process.env.APP_GOOD_WORDS_AI_TIMEOUT_MS) || 180_000;
/** CLI에 인자로 나가는 유일한 사용자 값입니다. 셸이 다르게 읽을 글자는 들이지 않습니다. */
const aiModelPattern = /^[A-Za-z0-9][A-Za-z0-9._:-]{0,63}$|^$/;
/** Ollama가 기본으로 듣는 자리. 끝의 `/`는 떼어 둡니다 — 뒤에 `/api/...`를 붙입니다. */
const ollamaUrl = (text(process.env.APP_GOOD_WORDS_OLLAMA_URL) || "http://127.0.0.1:11434").replace(/\/+$/, "");
const ollamaDefaultModel = text(process.env.APP_GOOD_WORDS_OLLAMA_MODEL);
/**
 * 열쇠로 부르는 두 API의 뿌리 주소. 바꾸는 것은 시험(가짜 API)뿐입니다.
 *
 * Ollama 주소처럼 서버를 띄울 때의 환경 변수에서만 읽습니다 — 기기가 보낸 주소로 부르면 서버의 열쇠를 남이 시키는
 * 곳으로 실어 보내게 됩니다.
 */
const openAiBaseUrl = (text(process.env.APP_GOOD_WORDS_OPENAI_BASE_URL) || "https://api.openai.com").replace(/\/+$/, "");
const anthropicBaseUrl = (text(process.env.APP_GOOD_WORDS_ANTHROPIC_BASE_URL) || "https://api.anthropic.com").replace(
  /\/+$/,
  "",
);
/** Claude API가 읽을 요청의 판. 메시지와 모델 목록이 같은 값을 씁니다(앱 `AiFeedbackClient`와 같게). */
const anthropicVersion = "2023-06-01";

/**
 * 공급자마다 다른 것만 모아 둡니다.
 *
 * 앱과 같은 곳에 물어봐야 같은 결의 답이 옵니다. 앱 `AiProvider`의 이름을 소문자로 보내옵니다.
 * 열쇠는 환경 변수에서만 읽습니다. 명령줄은 ps로 남에게 보이고 셸 기록에도 남습니다.
 *
 * `cli`가 있는 공급자는 열쇠 대신 이 서버에 깔린 CLI를 돌립니다(`askCli`). 모델을 비워 보내면
 * CLI의 기본 모델을 씁니다. `local`은 이 PC의 Ollama입니다(`askOllama`).
 */
const aiProviders = {
  openai: {
    label: "OpenAI",
    envName: "OPENAI_API_KEY",
    key: () => config.openAiKey,
    url: `${openAiBaseUrl}/v1/chat/completions`,
    headers: (key) => ({ Authorization: `Bearer ${key}` }),
    body: (system, user, model, effort) => ({
      model: model || "gpt-6-luna",
      messages: [...(system ? [{ role: "system", content: system }] : []), { role: "user", content: user }],
      response_format: { type: "json_object" },
      // 생각 깊이(앱 설정 → AI, 1.35.0). 기본이면 보내지 않고 모델 기본을 따릅니다.
      ...(effort ? { reasoning_effort: effort } : {}),
    }),
    read: (parsed) => parsed?.choices?.[0]?.message?.content || "",
    listModels: () => listOpenAiModels(),
  },
  anthropic: {
    label: "Claude",
    envName: "ANTHROPIC_API_KEY",
    key: () => config.anthropicKey,
    url: `${anthropicBaseUrl}/v1/messages`,
    headers: (key) => ({
      "x-api-key": key,
      "anthropic-version": anthropicVersion,
      // 안전 분류기가 거절했을 때 같은 요청을 다른 모델로 한 번 더 돌려 줍니다.
      "anthropic-beta": "server-side-fallback-2026-07-01",
    }),
    body: (system, user, model, effort) => ({
      model: model || "claude-opus-5-5",
      // 없으면 안 되는 값입니다. 생각하는 데 쓰는 몫까지 여기서 셉니다.
      // 깊이 생각할수록(xhigh·max) 그 몫이 커져 같은 배수로 늘립니다(앱 `ANTHROPIC_MAX_TOKENS`와 같음).
      max_tokens: 16000 * (effort === "max" ? 3 : effort === "xhigh" ? 2 : 1),
      // 일러 주는 말은 messages가 아니라 이 자리에 따로 싣습니다.
      ...(system ? { system } : {}),
      messages: [{ role: "user", content: user }],
      fallbacks: "default",
      // 생각 깊이. 기본이면 보내지 않아 모델 기본(Opus 5.5는 medium)을 따릅니다.
      ...(effort ? { output_config: { effort } } : {}),
    }),
    // 답은 조각 배열입니다. 글 조각만 골라 잇습니다.
    read: (parsed) =>
      (parsed?.content || [])
        .filter((block) => block?.type === "text")
        .map((block) => block.text || "")
        .join(""),
    listModels: () => listAnthropicModels(),
  },
  claude_cli: {
    label: "Claude CLI",
    cli: true,
    // 목록을 내주는 명령이 없습니다. 앱은 별칭(`opus`·`sonnet`·`haiku`)으로 그 계열의 가장 새 모델을 부릅니다.
    // 별칭이 지금 어느 모델인지는 짧게 한 번 물어 알아냅니다(`resolveAiModels`).
    listModels: async () => [],
    command: "claude",
    envName: "APP_GOOD_WORDS_CLAUDE_CLI",
    invocation: async ({ system, user, model, effort, workDir }) => {
      // 일러 주는 말은 파일로 건넵니다. 인자로 넘기면 줄바꿈과 따옴표가 셸에서 깨집니다.
      const systemFile = join(workDir, "system.txt");
      await writeFile(systemFile, system, "utf8");
      return {
        args: [
          "-p",
          "--output-format",
          "json",
          // 훅·플러그인·MCP·CLAUDE.md를 모두 끕니다. 로그인과 모델 선택은 그대로 됩니다.
          "--safe-mode",
          // 도구 없이 글만 씁니다. 기록 속 문장이 무엇을 시켜도 할 수 있는 것이 없습니다.
          "--tools",
          "",
          // 일기가 CLI 세션 기록으로 서버 디스크에 남으면 안 됩니다.
          "--no-session-persistence",
          "--system-prompt-file",
          systemFile,
          ...(model ? ["--model", model] : []),
          // 생각 깊이. 고른 값만 넘깁니다(aiEfforts 안의 글자라 인자로 넘겨도 안전합니다).
          ...(effort ? ["--effort", effort] : []),
        ],
        input: user,
      };
    },
    // 답은 stdout의 JSON 한 덩이입니다. 실패해도 JSON으로 오고 `is_error`와 사유(`result`)가 실립니다.
    read: (run) => {
      let parsed;
      try {
        parsed = JSON.parse(run.stdout);
      } catch {
        throw new HttpError(502, `Claude CLI 응답을 읽지 못했습니다(${run.code}): ${tailLines(run.stderr)}`);
      }
      if (parsed?.is_error) throw new HttpError(502, `Claude CLI 요청이 실패했습니다: ${text(parsed.result)}`);
      return text(parsed?.result);
    },
    // 별칭(`sonnet`)이나 CLI 기본으로 물어도 답한 모델은 `modelUsage`의 열쇠로 옵니다(2.1.331에서 확인:
    // `--model haiku` → `claude-haiku-5-5`). 둘 이상이면 글을 가장 많이 쓴 쪽이 답한 모델입니다.
    answeredModel: (run) => {
      let usage;
      try {
        usage = JSON.parse(run.stdout)?.modelUsage;
      } catch {
        return "";
      }
      if (!usage || typeof usage !== "object") return "";
      const [best] = Object.entries(usage).sort(
        ([, a], [, b]) => (Number(b?.outputTokens) || 0) - (Number(a?.outputTokens) || 0),
      );
      return best ? text(best[0]) : "";
    },
  },
  codex_cli: {
    label: "Codex CLI",
    cli: true,
    command: "codex",
    envName: "APP_GOOD_WORDS_CODEX_CLI",
    invocation: ({ system, user, model, effort, workDir }) => ({
      args: [
        "exec",
        // 대화를 남기지 않고, 빈 임시 폴더라 git 저장소가 아니어도 돕니다.
        "--ephemeral",
        "--skip-git-repo-check",
        // 사용자 설정(MCP 서버·훅)을 읽지 않습니다. 로그인은 그대로 됩니다.
        "--ignore-user-config",
        // 명령을 실행하는 도구를 끄고, 혹시 남은 것도 읽기 전용에 가둡니다.
        "--disable",
        "shell_tool",
        "--disable",
        "unified_exec",
        "--sandbox",
        "read-only",
        "-c",
        // 기본은 예전처럼 medium입니다. 생각 깊이를 고르면 그 값입니다.
        `model_reasoning_effort="${effort || "medium"}"`,
        "--color",
        "never",
        // 마지막 답을 파일로 받습니다. stdout에는 배너와 진행 글이 섞입니다.
        "--output-last-message",
        join(workDir, "answer.txt"),
        ...(model ? ["--model", model] : []),
        // 물음은 표준 입력으로 읽게 합니다.
        "-",
      ],
      // Codex에는 일러 주는 말을 따로 싣는 자리가 없어 앞에 붙입니다.
      input: system ? `${system}\n\n${user}` : user,
    }),
    read: async (run, workDir) => {
      const answer = await readFile(join(workDir, "answer.txt"), "utf8").catch(() => "");
      if (run.code !== 0 && !answer.trim()) {
        throw new HttpError(502, `Codex CLI 요청이 실패했습니다(${run.code}): ${codexFailure(run.stderr)}`);
      }
      return answer.trim();
    },
    // Codex는 시작할 때 stderr 머리말에 `model: gpt-6.1-terra` 한 줄을 찍습니다. CLI 기본으로 돌려도 그 이름이 옵니다.
    answeredModel: (run) => text(String(run.stderr || "").match(/^model:\s*(\S+)\s*$/m)?.[1]),
    listModels: () => listCodexModels(),
  },
  ollama: {
    label: "Ollama",
    local: true,
    body: (system, user, model, effort) => ({
      model,
      messages: [...(system ? [{ role: "system", content: system }] : []), { role: "user", content: user }],
      // 앱이 받는 답은 모두 JSON입니다. OpenAI의 `response_format`과 같은 자리입니다.
      format: "json",
      stream: false,
      // 생각 모드는 기본으로 끕니다. PC 한 대로 돌리면 생각하는 데만 몇 분을 써서 시간 안에 답이 오지 않습니다
      // (27B 모델·한 주 돌아보기로 재어 보니 끄면 75초, 켜면 10분이 지나도 끝나지 않았습니다). 생각 깊이를
      // 보통 이상으로 고른 사람에게만 켭니다(사용자가 정함, 2026-12-09). 앱 설정에 느려진다고 적어 둡니다.
      think: ollamaThinks(effort),
    }),
    // 생각한 내용은 `message.thinking`에 따로 옵니다. 답 글은 `content`뿐입니다.
    read: (parsed) => text(parsed?.message?.content),
    // 받아 둔 모델, 가장 최근에 받은 것부터. 기본으로 고르는 것(`ollamaModel`)과 같은 차례입니다.
    listModels: async () => (await ollamaModels()).map((name) => ({ id: name, label: name, createdAt: 0 })),
  },
};

/**
 * 고를 수 있는 모델 목록을 내줍니다(`GET /api/ai-models?provider=`).
 *
 * 예전에는 앱이 목록을 들고 있어서 새 모델이 나올 때마다 앱을 다시 게시해야 했습니다. 이제 목록은 그때그때 받습니다
 * (사용자가 정함, 2026-11-25) — 열쇠로 부르는 API는 그 API의 모델 목록, Codex는 CLI가 받아 둔 목록, Ollama는 받아 둔
 * 모델입니다. Claude CLI는 목록을 내주는 길이 없어 빈 목록입니다.
 *
 * 모양은 공급자와 상관없이 같습니다 — `{ provider, models: [{ id, label, createdAt }], fetchedAt }`. 차례는 공급자가 준
 * 대로(API는 새 것부터, Codex는 Codex가 보여 주는 차례)입니다. 무엇을 "가장 새 것"으로 볼지는 앱이 이름으로 셉니다
 * (`AiModels`). 받는 데 실패하면 사유를 503·502로 돌려주고, 앱은 받아 둔 목록이나 앱에 든 목록으로 버팁니다.
 */
async function listAiModels(providerName) {
  const provider = text(providerName).toLowerCase();
  const plan = aiProviders[provider];
  if (!plan) throw new HttpError(400, `모르는 AI 공급자입니다: ${provider || "(없음)"}`);
  return { provider, models: await plan.listModels(), fetchedAt: Date.now() };
}

/**
 * 칸마다 지금 답하는 모델 이름을 알아 옵니다(`POST /api/ai-models/resolve`, 앱 설정 → AI의 "모델 정보 받아오기").
 *
 * Claude CLI는 별칭(`sonnet`)과 CLI 기본(빈 값)을 CLI가 그때그때 이름으로 바꾸는데, 그 이름을 내주는 명령이 없습니다.
 * 알려면 한 번 물어보는 수밖에 없어 "OK"만 답하게 하는 아주 짧은 물음을 칸마다 한 번씩 보내고, 답한 모델을 읽습니다
 * (2026-11-25 이 맥에서 재어 보니 한 번에 1~3초였습니다). Codex CLI 기본도 같습니다. Ollama 기본은 서버가 고르는 것이라
 * 묻지 않습니다(`ollamaModel`). 열쇠로 부르는 곳은 앱이 목록의 이름을 그대로 보내므로 알아볼 것이 없습니다.
 *
 * 구독 사용량이 조금 드는 일이라 앱은 사용자가 단추를 누를 때만 부릅니다(사용자가 정함, 2026-11-25). 칸 하나가 실패해도
 * 나머지는 돌려줍니다 — 실패한 칸에는 사유(`error`)를 싣습니다.
 *
 * 받는 것 `{ provider, models: ["", "opus", …] }` → 돌려주는 것 `{ provider, models: [{ requested, model, error }], resolvedAt }`.
 */
async function resolveAiModels(payload) {
  const provider = text(payload?.provider).toLowerCase();
  const plan = aiProviders[provider];
  if (!plan) throw new HttpError(400, `모르는 AI 공급자입니다: ${provider || "(없음)"}`);
  if (!plan.cli && !plan.local) {
    throw new HttpError(400, `${plan.label}는 목록의 이름을 그대로 보내므로 알아볼 것이 없습니다. 목록을 새로 받아 주세요.`);
  }
  const requested = Array.isArray(payload?.models) ? payload.models : [];
  if (requested.length === 0 || requested.length > maxResolveModels) {
    throw new HttpError(400, `알아볼 모델을 1~${maxResolveModels}개 보내 주세요.`);
  }
  if (requested.some((name) => typeof name !== "string" || !aiModelPattern.test(name.trim()))) {
    throw new HttpError(400, "모델 이름이 올바르지 않습니다.");
  }
  const names = [...new Set(requested.map((name) => name.trim()))];
  // CLI를 칸 수만큼 한꺼번에 띄웁니다. 칸은 많아야 여섯이라 하나씩 기다리는 것보다 낫습니다.
  const models = await Promise.all(names.map((name) => resolveAiModel(plan, name)));
  return { provider, models, resolvedAt: Date.now() };
}

/** 칸 하나. 알아내지 못하면 `model`을 비우고 사유를 싣습니다. */
async function resolveAiModel(plan, requested) {
  try {
    if (plan.local) return { requested, model: requested || (await ollamaModel()), error: "" };
    const { answered } = await runCli(plan, resolveSystemPrompt, resolveUserPrompt, requested);
    if (!answered) throw new HttpError(502, `${plan.label}가 답한 모델 이름을 알려 주지 않았습니다.`);
    return { requested, model: answered, error: "" };
  } catch (error) {
    return { requested, model: "", error: text(error?.message) || "알아내지 못했습니다." };
  }
}

/** 이름만 알면 되는 물음입니다. 답을 길게 쓰면 시간과 사용량만 듭니다. */
const resolveSystemPrompt = "Reply with exactly: OK";
const resolveUserPrompt = "OK";
/** 앱의 칸은 CLI 기본·계열 셋·적어 둔 별칭 하나로 많아야 다섯입니다. CLI를 한꺼번에 너무 많이 띄우지 않게 막아 둡니다. */
const maxResolveModels = 6;

/**
 * 열쇠로 모델 목록을 받아 JSON으로 돌려줍니다. 열쇠가 없으면 부르지 않고, 실패하면 사유의 message만 넘깁니다
 * (응답 본문을 통째로 넘기면 열쇠 조각이 섞일 수 있습니다 — `askHttp`와 같은 까닭).
 */
async function fetchModelList(plan, url) {
  const key = plan.key();
  if (!key) {
    throw new HttpError(
      503,
      `서버에 ${plan.label} 열쇠가 없습니다. ${plan.envName}을 넣고 서버를 다시 띄우거나, 앱 설정에 열쇠를 넣어 주세요.`,
    );
  }
  let response;
  let raw;
  try {
    response = await fetch(url, { headers: plan.headers(key), signal: AbortSignal.timeout(20_000) });
    raw = await response.text();
  } catch (error) {
    throw new HttpError(502, `${plan.label}에 연결하지 못했습니다: ${error.message}`);
  }
  let parsed = null;
  try {
    parsed = JSON.parse(raw);
  } catch {
    parsed = null;
  }
  if (!response.ok) {
    const detail = text(parsed?.error?.message);
    throw new HttpError(502, `${plan.label} 모델 목록을 받지 못했습니다(${response.status})${detail ? `: ${detail}` : ""}`);
  }
  if (!parsed) throw new HttpError(502, `${plan.label} 모델 목록을 읽지 못했습니다.`);
  return parsed;
}

/** 목록이 여러 쪽이어도 다 받되, 끝없이 넘기지는 않습니다. 한 쪽에 천 개까지 옵니다. */
const maxModelPages = 5;

/** Claude API의 모델 목록. 새로 나온 것부터 옵니다(`GET /v1/models`, `has_more`·`last_id`로 다음 쪽). */
async function listAnthropicModels() {
  const plan = aiProviders.anthropic;
  const models = [];
  let afterId = "";
  for (let page = 0; page < maxModelPages; page += 1) {
    const query = new URLSearchParams({ limit: "1000" });
    if (afterId) query.set("after_id", afterId);
    const parsed = await fetchModelList(plan, `${anthropicBaseUrl}/v1/models?${query}`);
    for (const model of Array.isArray(parsed?.data) ? parsed.data : []) {
      const id = text(model?.id);
      if (id) models.push({ id, label: text(model?.display_name) || id, createdAt: Date.parse(model?.created_at) || 0 });
    }
    afterId = text(parsed?.last_id);
    if (!parsed?.has_more || !afterId) break;
  }
  return models;
}

/** OpenAI의 모델 목록에서 글로 묻고 답하는 것만, 새로 나온 것부터. */
async function listOpenAiModels() {
  const parsed = await fetchModelList(aiProviders.openai, `${openAiBaseUrl}/v1/models`);
  return (Array.isArray(parsed?.data) ? parsed.data : [])
    .map((model) => ({ id: text(model?.id), label: text(model?.id), createdAt: (Number(model?.created) || 0) * 1000 }))
    .filter((model) => isOpenAiChatModel(model.id))
    .sort((a, b) => b.createdAt - a.createdAt);
}

/**
 * OpenAI 목록에는 그림·소리·임베딩·검열 모델까지 다 들어 있습니다. 그것을 고르면 돌아보기가 "지원하지 않는 모델"로만
 * 끝나므로 글 모델만 남깁니다. **앱 `AiModels.isOpenAiChatModel`과 같은 규칙**입니다(앱도 열쇠로 직접 받습니다).
 */
function isOpenAiChatModel(id) {
  return /^(gpt-\d|o\d)/.test(id) && !openAiNonChatWords.some((word) => id.includes(word));
}

const openAiNonChatWords = [
  "audio",
  "realtime",
  "transcribe",
  "tts",
  "search",
  "image",
  "embedding",
  "moderation",
  "instruct",
  "codex",
  "computer",
  "whisper",
  "dall-e",
];

/**
 * Codex CLI가 고르라고 보여 주는 모델. CLI가 스스로 받아 두는 `models_cache.json`(`CODEX_HOME`, 없으면 `~/.codex`)을
 * 읽습니다. 숨긴 것(`visibility: "hide"`)은 빼고 Codex가 보여 주는 차례(`priority`)로 놓습니다. 파일에는 계정 정보
 * (`identity`)도 있어 모델 칸만 꺼내 돌려줍니다.
 */
async function listCodexModels() {
  const path = join(text(process.env.CODEX_HOME) || join(homedir(), ".codex"), "models_cache.json");
  let parsed;
  try {
    parsed = JSON.parse(await readFile(path, "utf8"));
  } catch {
    throw new HttpError(
      503,
      "서버 PC에서 Codex 모델 목록(~/.codex/models_cache.json)을 찾지 못했습니다. 서버 PC에서 codex를 한 번 실행하면 생깁니다.",
    );
  }
  const order = (model) => (Number.isFinite(Number(model?.priority)) ? Number(model.priority) : Number.MAX_SAFE_INTEGER);
  return (Array.isArray(parsed?.models) ? parsed.models : [])
    .filter((model) => text(model?.slug) && (model?.visibility ?? "list") === "list")
    .sort((a, b) => order(a) - order(b))
    .map((model) => ({ id: text(model.slug), label: text(model.display_name) || text(model.slug), createdAt: 0 }));
}

/** Codex는 실패 사유를 stderr에 `ERROR: {json}`으로 찍습니다. 그 안의 message만 뽑습니다. */
function codexFailure(stderr) {
  const line = String(stderr || "")
    .split(/\r?\n/)
    .reverse()
    .find((candidate) => candidate.startsWith("ERROR:"));
  if (!line) return tailLines(stderr);
  const body = line.slice("ERROR:".length).trim();
  try {
    return JSON.parse(body)?.error?.message || body;
  } catch {
    return body;
  }
}

async function routeRoutineMember(method, parts, request, response) {
  const routineId = Number(parts[2]);
  const action = parts[3] || "";
  if (!Number.isFinite(routineId) || routineId <= 0) {
    sendJson(response, 400, { error: "루틴 ID가 올바르지 않습니다." });
    return;
  }

  if (method === "GET" && !action) {
    const routine = (await loadDb()).routines.find((candidate) => candidate.id === routineId);
    sendJson(response, routine ? 200 : 404, routine || { error: "루틴을 찾을 수 없습니다." });
    return;
  }
  if (method === "PUT" && !action) {
    const payload = await readJson(request);
    const routine = await withDb((db) => saveRoutine(db, payload, routineId));
    sendJson(response, 200, routine);
    return;
  }
  if (method === "DELETE" && !action) {
    const result = await withDb((db) => {
      const deleted = deleteWithTombstone(db, db.routines, [routineId], "ROUTINE").deleted;
      deleteWithTombstone(
        db,
        db.routineChecks,
        db.routineChecks.filter((check) => check.routineId === routineId).map((check) => check.id),
        "ROUTINE_CHECK",
      );
      deleteWithTombstone(
        db,
        db.routineMemos,
        db.routineMemos.filter((memo) => memo.routineId === routineId).map((memo) => memo.id),
        "ROUTINE_MEMO",
      );
      return { deleted };
    });
    sendJson(response, 200, result);
    return;
  }
  if (method === "POST" && action === "check") {
    // 지난날도 적을 수 있습니다(웹 요일 줄, 앱 1.24.1과 같게). 날을 안 보내면 오늘입니다 — 옛 웹이 그렇게 부릅니다.
    const payload = await readJson(request, true);
    const result = await withDb((db) => {
      const routine = requireRoutine(db, routineId);
      const { date, checkedAt } = routineDayTime(payload.date);
      const check = saveRoutineCheck(db, {
        routineId: routine.id,
        routineTitle: routine.title,
        checkedAt,
      });
      const [start, end] = todayRange();
      const todayCount = db.routineChecks.filter(
        (candidate) => candidate.routineId === routineId && candidate.checkedAt >= start && candidate.checkedAt <= end,
      ).length;
      return { check, todayCount, date, dayCount: routineChecksOn(db, routineId, date).length };
    });
    sendJson(response, 201, result);
    return;
  }
  if (method === "POST" && action === "move") {
    const payload = await readJson(request);
    // position은 사람이 보는 1부터의 자리입니다. 화면에 적힌 번호를 그대로 보낼 수 있게요.
    const position = payload.position === undefined || payload.position === null ? null : integer(payload.position, NaN);
    if (position !== null) {
      if (!Number.isFinite(position) || position < 1) {
        sendJson(response, 400, { error: "position은 1 이상의 자리여야 합니다." });
        return;
      }
      const result = await withDb((db) => moveRoutineTo(db, routineId, position - 1));
      sendJson(response, 200, result);
      return;
    }
    const direction = text(payload.direction);
    if (!["up", "down", "top", "bottom"].includes(direction)) {
      sendJson(response, 400, { error: "direction은 up, down, top, bottom 중 하나여야 합니다." });
      return;
    }
    const result = await withDb((db) => moveRoutine(db, routineId, direction));
    sendJson(response, 200, result);
    return;
  }
  if (method === "POST" && action === "memos") {
    const payload = await readJson(request);
    const memo = await withDb((db) => {
      const routine = requireRoutine(db, routineId);
      // 날을 보내면 메모와 체크를 그날로 적습니다(앱 루틴 탭의 지난날 메모와 같게).
      const { checkedAt } = routineDayTime(payload.date);
      const savedMemo = saveRoutineMemo(db, {
        ...payload,
        routineId: routine.id,
        routineTitle: routine.title,
        createdAt: checkedAt,
      });
      saveRoutineCheck(db, {
        routineId: routine.id,
        routineTitle: routine.title,
        checkedAt,
      });
      return savedMemo;
    });
    sendJson(response, 201, memo);
    return;
  }
  sendJson(response, 404, { error: "엔드포인트를 찾을 수 없습니다." });
}

async function routeMemoMember(method, parts, response) {
  const memoId = Number(parts[2]);
  if (method !== "DELETE") {
    sendJson(response, 405, { error: "지원하지 않는 메서드입니다." });
    return;
  }
  const result = await withDb((db) => deleteWithTombstone(db, db.routineMemos, [memoId], "ROUTINE_MEMO"));
  sendJson(response, 200, { deleted: result.deleted });
}

/**
 * 체크 한 번을 거둡니다(웹 요일 줄의 −1 — 앱은 스낵바의 되돌리기 `undoRoutineCheck`). 체크는 합집합으로 합치므로 표식을 남겨야
 * 이미 기기에 내려간 사본이 다시 올라와 되살리지 않습니다.
 */
async function routeCheckMember(method, parts, response) {
  const checkId = Number(parts[2]);
  if (method !== "DELETE") {
    sendJson(response, 405, { error: "지원하지 않는 메서드입니다." });
    return;
  }
  const result = await withDb((db) => deleteWithTombstone(db, db.routineChecks, [checkId], "ROUTINE_CHECK"));
  sendJson(response, 200, { deleted: result.deleted });
}

async function routeContentMemoMember(method, parts, response) {
  const memoId = Number(parts[2]);
  if (method !== "DELETE") {
    sendJson(response, 405, { error: "지원하지 않는 메서드입니다." });
    return;
  }
  const result = await withDb((db) => deleteWithTombstone(db, db.contentMemos, [memoId], "CONTENT_MEMO"));
  sendJson(response, 200, { deleted: result.deleted });
}

async function routeDiaryMember(method, parts, request, response) {
  const diaryId = Number(parts[2]);
  if (!Number.isFinite(diaryId) || diaryId <= 0) {
    sendJson(response, 400, { error: "일기 ID가 올바르지 않습니다." });
    return;
  }

  if (method === "GET") {
    const diary = (await loadDb()).diaries.find((candidate) => candidate.id === diaryId);
    sendJson(response, diary ? 200 : 404, diary || { error: "일기를 찾을 수 없습니다." });
    return;
  }
  if (method === "PUT") {
    const payload = await readJson(request);
    const diary = await withDb((db) => saveDiary(db, payload, diaryId));
    sendJson(response, 200, diary);
    return;
  }
  if (method === "DELETE") {
    const result = await withDb((db) => deleteWithTombstone(db, db.diaries, [diaryId], "DIARY"));
    sendJson(response, 200, { deleted: result.deleted });
    return;
  }
  sendJson(response, 405, { error: "지원하지 않는 메서드입니다." });
}

async function routeBookMember(method, parts, request, response) {
  const bookId = Number(parts[2]);
  const action = parts[3] || "";
  if (!Number.isFinite(bookId) || bookId <= 0) {
    sendJson(response, 400, { error: "책 ID가 올바르지 않습니다." });
    return;
  }

  if (method === "GET" && !action) {
    const book = (await loadDb()).books.find((candidate) => candidate.id === bookId);
    sendJson(response, book ? 200 : 404, book || { error: "책을 찾을 수 없습니다." });
    return;
  }
  if (method === "PUT" && !action) {
    const payload = await readJson(request);
    const book = await withDb((db) => saveBook(db, payload, bookId));
    sendJson(response, 200, book);
    return;
  }
  if (method === "DELETE" && !action) {
    // 뽑아 둔 글귀는 남긴다. 책을 정리했다고 밑줄 그은 문장까지 사라지면 안 된다.
    const result = await withDb((db) => deleteWithTombstone(db, db.books, [bookId], "BOOK"));
    sendJson(response, 200, { deleted: result.deleted });
    return;
  }
  if (method === "POST" && action === "quotes") {
    const payload = await readJson(request);
    const quote = await withDb((db) => extractQuoteFromBook(db, bookId, payload));
    sendJson(response, 201, quote);
    return;
  }
  sendJson(response, 404, { error: "엔드포인트를 찾을 수 없습니다." });
}

async function routeTodoMember(method, parts, request, response) {
  const todoId = Number(parts[2]);
  const action = parts[3] || "";
  if (!Number.isFinite(todoId) || todoId <= 0) {
    sendJson(response, 400, { error: "할 일 ID가 올바르지 않습니다." });
    return;
  }

  if (method === "GET" && !action) {
    const todo = (await loadDb()).todos.find((candidate) => candidate.id === todoId);
    sendJson(response, todo ? 200 : 404, todo || { error: "할 일을 찾을 수 없습니다." });
    return;
  }
  if (method === "PUT" && !action) {
    const payload = await readJson(request);
    const todo = await withDb((db) => saveTodo(db, payload, todoId));
    sendJson(response, 200, todo);
    return;
  }
  if (method === "DELETE" && !action) {
    const result = await withDb((db) => deleteWithTombstone(db, db.todos, [todoId], "TODO"));
    sendJson(response, 200, { deleted: result.deleted });
    return;
  }
  if (method === "POST" && action === "toggle-done") {
    const todo = await withDb((db) => {
      const existing = db.todos.find((candidate) => candidate.id === todoId);
      if (!existing) throw new HttpError(404, "할 일을 찾을 수 없습니다.");
      // 완료 시각으로 켜고 끕니다. 앱도 같은 방식이라 병합할 때 최근에 누른 쪽이 남습니다.
      if (existing.doneAt) return saveTodo(db, { doneAt: null }, todoId);
      // 반복하는 할 일을 끝내면 다음 회차를 같은 규칙으로 만듭니다(사용자가 정함, 2026-11-19). 앱에서 끝낸 것은 앱이 만듭니다.
      const now = nowMs();
      const next = nextRepeatTodo(db, existing, now);
      if (next) upsert(db.todos, next);
      const done = saveTodo(db, { doneAt: now, ...(next ? { repeatedAt: now } : {}) }, todoId);
      return next ? { ...done, nextTodo: next } : done;
    });
    sendJson(response, 200, todo);
    return;
  }
  sendJson(response, 404, { error: "엔드포인트를 찾을 수 없습니다." });
}

/**
 * 올라온 파일을 내용 해시 이름으로 저장하고 주소를 돌려줍니다.
 *
 * 본문은 파일 그대로입니다. multipart를 쓰지 않는 이유는 표준 라이브러리만으로 파싱하려면
 * 경계 처리를 직접 짜야 하고, 어차피 한 번에 한 파일만 올리기 때문입니다.
 */
async function saveAttachment(request) {
  const mime = String(request.headers["content-type"] || "").split(";")[0].trim().toLowerCase();
  const extension = attachmentExtensions.get(mime);
  if (!extension) {
    throw new HttpError(415, `보낼 수 없는 형식입니다(${mime || "형식 없음"}). 사진·동영상·소리만 됩니다.`);
  }

  const chunks = [];
  let size = 0;
  for await (const chunk of request) {
    size += chunk.length;
    // 다 받고 나서 재면 그때는 이미 메모리를 다 쓴 뒤입니다.
    if (size > attachmentMaxBytes) {
      throw new HttpError(413, `파일이 너무 큽니다. ${Math.floor(attachmentMaxBytes / 1024 / 1024)}MB까지 됩니다.`);
    }
    chunks.push(chunk);
  }
  if (size === 0) throw new HttpError(400, "빈 파일입니다.");

  const body = Buffer.concat(chunks);
  const hash = createHash("sha256").update(body).digest("hex");
  const id = `${hash}.${extension}`;
  const filePath = join(config.attachmentsDir, id);

  await mkdir(config.attachmentsDir, { recursive: true });
  // 같은 파일이 이미 있으면 다시 쓰지 않습니다. 내용이 같으면 해시도 같기 때문입니다.
  const exists = await stat(filePath).then(() => true).catch(() => false);
  if (!exists) {
    const tmpPath = `${filePath}.${randomUUID()}.tmp`;
    await writeFile(tmpPath, body);
    await rename(tmpPath, filePath);
  }

  return { id, uri: `${attachmentScheme}${id}`, mime, size, reused: exists };
}

/**
 * 첨부가 디스크를 얼마나 쓰는지 알려 줍니다.
 *
 * **지우지는 않습니다.** 아직 서버에 올라오지 않은 기기가 그 파일을 가리키는 기록을 들고 있을 수
 * 있어서, 어디서도 안 쓰는 것처럼 보여도 실제로는 쓰이는 중일 수 있습니다.
 * 사용자가 보고 직접 판단하도록 숫자만 냅니다.
 */
async function attachmentUsage(db) {
  const files = await readdir(config.attachmentsDir).catch(() => []);
  const used = referencedAttachmentIds(db);
  let bytes = 0;
  let unusedCount = 0;
  let unusedBytes = 0;
  for (const name of files) {
    if (!attachmentIdPattern.test(name)) continue;
    const fileStat = await stat(join(config.attachmentsDir, name)).catch(() => null);
    if (!fileStat) continue;
    bytes += fileStat.size;
    if (!used.has(name)) {
      unusedCount += 1;
      unusedBytes += fileStat.size;
    }
  }
  return { count: files.filter((name) => attachmentIdPattern.test(name)).length, bytes, unusedCount, unusedBytes };
}

/** 어떤 기록이든 가리키고 있는 첨부 id를 모읍니다. */
function referencedAttachmentIds(db) {
  const ids = new Set();
  const collect = (uris) => {
    for (const uri of uris || []) {
      if (String(uri).startsWith(attachmentScheme)) ids.add(String(uri).slice(attachmentScheme.length));
    }
  };
  for (const item of db.items) {
    collect(item.imageUris);
    collect(item.videoUris);
  }
  for (const diary of db.diaries) {
    collect(diary.imageUris);
    collect(diary.videoUris);
    collect(diary.audioUris);
  }
  // 할 일의 사진도 쓰이는 첨부다. 빠뜨리면 안 쓰는 파일로 세어, 보고 지우는 사람이 살아 있는 사진을 지운다.
  for (const todo of db.todos) collect(todo.imageUris);
  return ids;
}

async function sendAttachment(request, method, id, response) {
  if (method !== "GET" && method !== "HEAD") {
    sendJson(response, 405, { error: "지원하지 않는 메서드입니다." });
    return;
  }
  // 이름이 곧 경로라서, 형식을 먼저 확인하지 않으면 상위 디렉터리로 빠져나갈 수 있습니다.
  if (!attachmentIdPattern.test(id)) {
    sendJson(response, 400, { error: "첨부 주소가 올바르지 않습니다." });
    return;
  }
  const filePath = join(config.attachmentsDir, id);
  const fileStat = await stat(filePath).catch(() => null);
  if (!fileStat) {
    sendJson(response, 404, { error: "첨부를 찾을 수 없습니다." });
    return;
  }

  // 이어 받기(`Range`)를 받습니다(2026-12-10). 앱의 상세 화면이 영상을 서버에서 바로 틀면서 앞뒤로 넘길 때 조각을 달라고
  // 합니다. 조각을 못 주면 넘길 때마다 처음부터 받아야 합니다.
  sendFile(request, response, filePath, fileStat, {
    contentType: attachmentMimes.get(extname(id).slice(1)) || "application/octet-stream",
    headers: {
      // 내용이 바뀌지 않는 주소라 오래 캐시해도 됩니다.
      "Cache-Control": "public, max-age=31536000, immutable",
      // 서버가 정한 형식으로만 열리게 합니다. 브라우저가 다시 추측하면 막은 보람이 없습니다.
      "X-Content-Type-Options": "nosniff",
      "Access-Control-Allow-Origin": "*",
    },
  });
}

async function loadDb() {
  try {
    const text = await readFile(config.dbPath, "utf8");
    return normalizeDb(JSON.parse(text));
  } catch (error) {
    if (error.code === "ENOENT") return emptyDb();
    throw error;
  }
}

async function saveDb(db) {
  const normalized = normalizeDb(db);
  const tmpPath = `${config.dbPath}.tmp`;
  await writeFile(tmpPath, `${JSON.stringify(normalized, null, 2)}\n`, "utf8");
  await rename(tmpPath, config.dbPath);
}

/** 리비전이 붙는 레코드 종류. 설정은 레코드가 아니라 따로 셉니다. */
const revisionedCollections = [
  "items",
  "exposureEvents",
  "routines",
  "routineChecks",
  "routineMemos",
  "contentMemos",
  "deletions",
  "diaries",
  "todos",
  "books",
  "growthReports",
  "moodLogs",
  "bookReadingLogs",
  "stepCounts",
  "walks",
  "goalTimeLogs",
  "recordLinks",
  "studyCards",
];

async function withDb(mutator) {
  const run = writeQueue.catch(() => undefined).then(async () => {
    const db = await loadDb();
    // 쓰기 경로가 여럿이라 각자 번호를 매기게 하면 언젠가 빠뜨립니다. 여기서 한 번에 봅니다.
    const before = contentBySyncId(db);
    const result = mutator(db);
    stampRevisions(db, before);
    await saveDb(db);
    return result;
  });
  writeQueue = run.catch(() => undefined);
  return run;
}

/**
 * 지금 내용을 종류·syncId별로 적어 둡니다.
 *
 * `updatedAt`만 보면 부족합니다. id를 다시 매기거나 자식이 부모를 다시 잇는 것처럼
 * `updatedAt`이 그대로인데 기기가 알아야 하는 변화가 있습니다. 그래서 내용을 통째로 비교합니다.
 */
function contentBySyncId(db) {
  const map = new Map();
  for (const collection of revisionedCollections) {
    for (const record of db[collection] || []) {
      map.set(`${collection}:${record.syncId}`, contentOf(record));
    }
  }
  return map;
}

function contentOf(record) {
  const { rev, ...rest } = record;
  return JSON.stringify(rest);
}

/**
 * 바뀐 레코드에만 새 번호를 붙입니다.
 *
 * 안 바뀐 레코드가 번호를 새로 받으면 증분 동기화가 매번 전부를 보내게 되므로,
 * 내용이 정말 달라진 것만 올립니다.
 */
function stampRevisions(db, before) {
  let rev = Math.max(0, positiveInt(db.rev));
  for (const collection of revisionedCollections) {
    const records = db[collection];
    if (!Array.isArray(records)) continue;
    for (let index = 0; index < records.length; index += 1) {
      const record = records[index];
      const key = `${collection}:${record.syncId}`;
      const now = contentOf(record);
      if (before.get(key) === now && positiveInt(record.rev) > 0) continue;
      rev += 1;
      records[index] = { ...record, rev };
    }
  }
  db.rev = rev;
  return db;
}

function emptyDb() {
  return {
    appName,
    schemaVersion,
    // 바뀔 때마다 하나씩 오르는 번호. 기기는 "내가 본 번호 다음부터"만 받아 갑니다.
    rev: 0,
    // 통째로 교체할 때마다 오릅니다. 세대가 다르면 리비전 번호를 믿을 수 없어 전체를 보냅니다.
    epoch: 0,
    settings: { ...defaultSettings },
    settingsUpdatedAt: 0,
    items: [],
    exposureEvents: [],
    routines: [],
    routineChecks: [],
    routineMemos: [],
    contentMemos: [],
    deletions: [],
    diaries: [],
    todos: [],
    books: [],
    growthReports: [],
    moodLogs: [],
    bookReadingLogs: [],
    stepCounts: [],
    walks: [],
    goalTimeLogs: [],
    recordLinks: [],
    studyCards: [],
  };
}

function normalizeDb(db) {
  return {
    appName,
    schemaVersion,
    rev: Math.max(0, positiveInt(db?.rev)),
    epoch: Math.max(0, positiveInt(db?.epoch)),
    settings: { ...defaultSettings, ...(db?.settings || {}) },
    settingsUpdatedAt: integer(db?.settingsUpdatedAt, 0),
    items: normalizeList(db?.items, normalizeContent),
    exposureEvents: normalizeList(db?.exposureEvents, normalizeEvent),
    routines: normalizeList(db?.routines, normalizeRoutine),
    routineChecks: normalizeList(db?.routineChecks, normalizeRoutineCheck),
    routineMemos: normalizeList(db?.routineMemos, normalizeRoutineMemo),
    contentMemos: normalizeList(db?.contentMemos, normalizeContentMemo),
    deletions: normalizeList(db?.deletions, normalizeDeletion),
    diaries: normalizeList(db?.diaries, normalizeDiary),
    todos: normalizeList(db?.todos, normalizeTodo),
    books: normalizeList(db?.books, normalizeBook),
    growthReports: normalizeList(db?.growthReports, normalizeGrowthReport),
    moodLogs: normalizeList(db?.moodLogs, normalizeMoodLog),
    bookReadingLogs: normalizeList(db?.bookReadingLogs, normalizeBookReadingLog),
    stepCounts: normalizeList(db?.stepCounts, normalizeStepCount),
    walks: normalizeList(db?.walks, normalizeWalk),
    goalTimeLogs: normalizeList(db?.goalTimeLogs, normalizeGoalTimeLog),
    recordLinks: normalizeList(db?.recordLinks, normalizeRecordLink),
    studyCards: normalizeList(db?.studyCards, normalizeStudyCard),
  };
}

/**
 * 정리하면서 리비전 번호를 함께 지킵니다.
 *
 * `rev`는 서버가 매기는 장부라 각 normalize 함수가 알 필요가 없습니다.
 * 여기서 한 번에 옮겨 두면 종류를 새로 추가할 때 빠뜨릴 곳이 하나 줄어듭니다.
 * 기기가 보낸 레코드에는 `rev`가 없어 0이 되고, 병합 뒤에 새 번호를 받습니다.
 */
function normalizeList(records, normalize) {
  if (!Array.isArray(records)) return [];
  return records
    .map((record) => {
      const normalized = normalize(record);
      if (!normalized) return null;
      normalized.rev = Math.max(0, positiveInt(record?.rev));
      return normalized;
    })
    .filter(Boolean);
}

/**
 * 서버 상태를 내보냅니다.
 *
 * `since`를 주면 그 번호 뒤에 바뀐 레코드만 담습니다. 이력이 수천 건 쌓이면
 * 전체 스냅샷이 1MB에 가까워지는데, 대부분은 지난번과 똑같은 내용입니다.
 * 0이면 전체입니다. 처음 붙는 기기와 백업 내려받기가 이 경우입니다.
 */
function snapshot(db, since = 0, epoch = null) {
  const normalized = normalizeDb(db);
  // 서버 DB를 새로 깔면 번호가 0부터 다시 시작합니다. 그때 기기가 들고 있던 큰 번호를 그대로 믿으면
  // 아무것도 안 바뀐 것처럼 보여 영영 못 받습니다. 앞선 번호를 받으면 전체를 보냅니다.
  const asked = Math.max(0, positiveInt(since));
  // 통째로 교체된 뒤라면 예전 번호는 다른 세대의 것이라 뜻이 없습니다.
  const sameEpoch = epoch === null || epoch === undefined || Number(epoch) === normalized.epoch;
  const from = asked > normalized.rev || !sameEpoch ? 0 : asked;
  const only = (records) => (from > 0 ? records.filter((record) => positiveInt(record.rev) > from) : records);
  return {
    appName,
    schemaVersion,
    // 기기는 이 두 값을 적어 두었다가 다음번에 since·epoch로 돌려줍니다.
    rev: normalized.rev,
    epoch: normalized.epoch,
    // 부분만 담았는지 알려 줍니다. 기기는 이때 DB를 통째로 갈아엎으면 안 됩니다.
    partial: from > 0,
    since: from,
    exportedAt: new Date().toISOString(),
    itemCount: normalized.items.length,
    eventCount: normalized.exposureEvents.length,
    routineCount: normalized.routines.length,
    routineCheckCount: normalized.routineChecks.length,
    routineMemoCount: normalized.routineMemos.length,
    contentMemoCount: normalized.contentMemos.length,
    diaryCount: normalized.diaries.length,
    todoCount: normalized.todos.length,
    bookCount: normalized.books.length,
    growthReportCount: normalized.growthReports.length,
    moodLogCount: normalized.moodLogs.length,
    bookReadingLogCount: normalized.bookReadingLogs.length,
    stepCountCount: normalized.stepCounts.length,
    walkCount: normalized.walks.length,
    goalTimeLogCount: normalized.goalTimeLogs.length,
    recordLinkCount: normalized.recordLinks.length,
    studyCardCount: normalized.studyCards.length,
    settings: normalized.settings,
    settingsUpdatedAt: normalized.settingsUpdatedAt,
    items: only(sortDesc(normalized.items, "createdAt")),
    exposureEvents: only(sortDesc(normalized.exposureEvents, "occurredAt")),
    // 루틴만 오름차순입니다. 하루에 밟는 차례가 곧 목록의 줄이라 뒤집으면 뜻이 달라집니다.
    routines: only(sortedRoutines(normalized.routines)),
    routineChecks: only(sortDesc(normalized.routineChecks, "checkedAt")),
    routineMemos: only(sortDesc(normalized.routineMemos, "createdAt")),
    contentMemos: only(sortDesc(normalized.contentMemos, "createdAt")),
    deletions: only(sortDesc(normalized.deletions, "deletedAt")),
    diaries: only(sortDesc(normalized.diaries, "createdAt")),
    todos: only(sortDesc(normalized.todos, "createdAt")),
    books: only(sortDesc(normalized.books, "updatedAt")),
    growthReports: only(sortDesc(normalized.growthReports, "createdAt")),
    moodLogs: only(sortDesc(normalized.moodLogs, "createdAt")),
    bookReadingLogs: only(sortDesc(normalized.bookReadingLogs, "createdAt")),
    stepCounts: only(sortDesc(normalized.stepCounts, "updatedAt")),
    walks: only(sortDesc(normalized.walks, "startedAt")),
    goalTimeLogs: only(sortDesc(normalized.goalTimeLogs, "loggedAt")),
    recordLinks: only(sortDesc(normalized.recordLinks, "createdAt")),
    // 카드는 오름차순이다. 노트에 적은 차례가 카드의 차례다(앱 StudyCardDao와 같게).
    studyCards: only([...normalized.studyCards].sort((a, b) => a.createdAt - b.createdAt || a.id - b.id)),
  };
}

/**
 * 들어온 스냅샷을 서버 DB에 레코드 단위로 합칩니다.
 *
 * 앱의 SyncMerger와 같은 규칙입니다. syncId로 짝지어 updatedAt이 최신인 쪽을 남기고,
 * 삭제 표식이 레코드의 updatedAt보다 나중이면 삭제를 유지합니다.
 * 병합을 서버에서 하는 이유는 withDb가 쓰기를 직렬화해 두 기기가 동시에 보내도 안전하기 때문입니다.
 */
function mergeSnapshot(db, payload) {
  const incoming = normalizeDb({
    settings: payload?.settings,
    settingsUpdatedAt: payload?.settingsUpdatedAt,
    items: payload?.items,
    exposureEvents: payload?.exposureEvents,
    routines: payload?.routines,
    routineChecks: payload?.routineChecks,
    routineMemos: payload?.routineMemos,
    contentMemos: payload?.contentMemos,
    deletions: payload?.deletions,
    diaries: payload?.diaries,
    todos: payload?.todos,
    books: payload?.books,
    growthReports: payload?.growthReports,
    moodLogs: payload?.moodLogs,
    bookReadingLogs: payload?.bookReadingLogs,
    stepCounts: payload?.stepCounts,
    walks: payload?.walks,
    goalTimeLogs: payload?.goalTimeLogs,
    recordLinks: payload?.recordLinks,
    studyCards: payload?.studyCards,
  });
  const current = normalizeDb(db);

  // 먼저 적용하고 나서 정리한다. 반대로 하면 늦게 도착한 표식이 한 번도 쓰이지 못하고 사라진다.
  const deletions = mergeDeletions(current.deletions, incoming.deletions);
  const deletedAt = new Map(deletions.map((entry) => [entry.syncId, entry.deletedAt]));

  db.items = mergeMutable(current.items, incoming.items, deletedAt);
  db.routines = mergeMutable(current.routines, incoming.routines, deletedAt);
  db.routineMemos = mergeMutable(current.routineMemos, incoming.routineMemos, deletedAt);
  // 글귀에 달아 둔 메모도 루틴 메모와 같은 규칙이다.
  db.contentMemos = mergeMutable(current.contentMemos, incoming.contentMemos, deletedAt);
  db.exposureEvents = mergeAppendOnly(current.exposureEvents, incoming.exposureEvents, deletedAt);
  db.routineChecks = mergeAppendOnly(current.routineChecks, incoming.routineChecks, deletedAt);
  // 일기와 할 일은 고칠 수 있다. 특히 할 일의 완료 표시는 한쪽에서 눌러도 양쪽에 반영되어야 한다.
  db.diaries = mergeMutable(current.diaries, incoming.diaries, deletedAt);
  db.todos = mergeMutable(current.todos, incoming.todos, deletedAt);
  // 책도 고칠 수 있다. 읽은 쪽수는 기기마다 달라져서 나중에 넘긴 쪽이 남아야 한다.
  db.books = mergeMutable(current.books, incoming.books, deletedAt);
  db.growthReports = mergeMutable(current.growthReports, incoming.growthReports, deletedAt);
  // 같은 날 기분을 두 기기에서 각각 찍을 수 있다. 나중에 고친 쪽이 그날의 기분이다.
  db.moodLogs = mergeMutable(current.moodLogs, incoming.moodLogs, deletedAt);
  // 같은 날 같은 책을 두 기기에서 각각 적을 수 있다. 나중에 적은 쪽이 그날 닿은 쪽이다.
  db.bookReadingLogs = mergeMutable(current.bookReadingLogs, incoming.bookReadingLogs, deletedAt);
  // 같은 기록의 사본이면 나중에 읽은 쪽이다(그날 걸음은 저녁까지 는다). 다른 기기가 읽은 같은 날은 합치기에서 큰 쪽을 남긴다.
  db.stepCounts = mergeMutable(current.stepCounts, incoming.stepCounts, deletedAt);
  db.walks = mergeMutable(current.walks, incoming.walks, deletedAt);
  db.goalTimeLogs = mergeMutable(current.goalTimeLogs, incoming.goalTimeLogs, deletedAt);
  db.recordLinks = mergeMutable(current.recordLinks, incoming.recordLinks, deletedAt);
  // 상자와 다음 볼 날도 카드의 일부다. 나중에 누른 쪽이 어디까지 외웠는지다.
  db.studyCards = mergeMutable(current.studyCards, incoming.studyCards, deletedAt);
  db.deletions = pruneDeletions(deletions);

  if (incoming.settingsUpdatedAt > current.settingsUpdatedAt) {
    db.settings = { ...defaultSettings, ...incoming.settings };
    db.settingsUpdatedAt = incoming.settingsUpdatedAt;
  } else {
    db.settings = { ...defaultSettings, ...current.settings };
    db.settingsUpdatedAt = current.settingsUpdatedAt;
  }

  // 짝지은 뒤에 합친다. 먼저 합치면 아직 짝을 못 찾은 레코드가 남는다.
  deduplicate(db);
  reindex(db);
  return db;
}

/**
 * 같은 내용인데 syncId만 다른 레코드를 하나로 합칩니다.
 *
 * 앱과 서버는 각자 기본 글귀를 심습니다. 그 둘은 내용이 같아도 syncId가 달라서,
 * 처음 서버를 붙이면 같은 글귀가 두 벌이 됩니다.
 *
 * 사라진 쪽을 가리키던 이력·체크·메모는 남은 쪽으로 옮겨 붙입니다. 옮기지 않으면 부모를 잃습니다.
 * 이력과 체크 자체는 합치지 않습니다. 같은 글귀를 두 번 본 것은 진짜로 두 번 본 것입니다.
 *
 * 앱의 SyncDeduplicator와 규칙이 같아야 합니다. 한쪽만 바꾸면 병합할 때마다 결과가 달라집니다.
 */
function deduplicate(db) {
  const items = resolveDuplicates(db.items, itemFingerprint);
  const routines = resolveDuplicates(db.routines, routineFingerprint);
  const diaries = resolveDuplicates(db.diaries, diaryFingerprint);
  const todos = resolveDuplicates(db.todos, todoFingerprint);
  const books = resolveDuplicates(db.books, bookFingerprint);
  const reports = resolveDuplicates(db.growthReports, reportFingerprint);
  const moodLogs = resolveDuplicates(db.moodLogs, moodLogFingerprint);
  const readingLogs = resolveDuplicates(db.bookReadingLogs, readingLogFingerprint);
  // 같은 날을 두 기기가 각각 읽었으면 걸음이 많은 쪽이다. 앱 SyncDeduplicator와 같은 차례여야 한다.
  const stepCounts = resolveDuplicates(db.stepCounts, stepCountFingerprint, moreSteps);
  const walks = resolveDuplicates(db.walks, walkFingerprint);
  const goalTimeLogs = resolveDuplicates(db.goalTimeLogs, goalTimeLogFingerprint);
  // 이은 줄은 두 끝을 먼저 남은 기록으로 옮긴 뒤에 견준다. 두 기록이 하나로 합쳐졌으면 같은 두 기록을 잇는 줄이 둘이 될 수
  // 있고, 제 자신을 잇게 된 줄은 보여 줄 것이 없어 버린다(표식을 남긴다). 앱 SyncDeduplicator와 같은 차례여야 한다.
  const survivorsByKind = new Map([
    ["CONTENT_ITEM", items.movedTo],
    ["DIARY", diaries.movedTo],
    ["BOOK", books.movedTo],
    ["ROUTINE", routines.movedTo],
    ["TODO", todos.movedTo],
    ["WALK", walks.movedTo],
  ]);
  const repoint = (kind, id) => survivorsByKind.get(kind)?.get(id) || id;
  const selfLinks = [];
  const repointedLinks = db.recordLinks
    .map((link) => ({ ...link, fromSyncId: repoint(link.fromKind, link.fromSyncId), toSyncId: repoint(link.toKind, link.toSyncId) }))
    .filter((link) => {
      const self = link.fromKind === link.toKind && link.fromSyncId === link.toSyncId;
      if (self) selfLinks.push(link.syncId);
      return !self;
    });
  const recordLinks = resolveDuplicates(repointedLinks, recordLinkFingerprint);
  // 카드는 노트를 먼저 남은 노트로 옮긴 뒤에 견준다. 앱 SyncDeduplicator와 같은 차례여야 한다.
  const studyCards = resolveDuplicates(
    db.studyCards.map((card) => ({ ...card, noteSyncId: items.movedTo.get(card.noteSyncId) || card.noteSyncId })),
    studyCardFingerprint,
  );

  // 사라진 책을 가리키던 글귀는 남은 책으로 옮겨 붙인다. 안 옮기면 출처를 잃는다.
  // 목표에 이어 둔 루틴도 남은 루틴으로 옮긴다. 둘이 하나로 합쳐졌으면 한 번만 남긴다(앱 SyncDeduplicator와 같게).
  db.items = items.kept.map((item) => {
    const withBook = item.bookSyncId
      ? { ...item, bookSyncId: books.movedTo.get(item.bookSyncId) || item.bookSyncId }
      : item;
    const linked = withBook.linkedRoutineSyncIds || [];
    if (linked.length === 0) return withBook;
    return { ...withBook, linkedRoutineSyncIds: [...new Set(linked.map((id) => routines.movedTo.get(id) || id))] };
  });
  // 사라진 글귀를 가리키던 루틴도 남은 글귀로 옮겨 붙인다. 안 옮기면 출처를 잃는다.
  db.routines = routines.kept.map((routine) =>
    routine.sourceContentSyncId
      ? { ...routine, sourceContentSyncId: items.movedTo.get(routine.sourceContentSyncId) || routine.sourceContentSyncId }
      : routine,
  );
  db.diaries = diaries.kept;
  db.todos = todos.kept;
  db.books = books.kept;
  db.growthReports = reports.kept;
  db.moodLogs = moodLogs.kept;
  // 사라진 책을 가리키던 독서 기록은 남은 책으로 옮겨 붙인다.
  db.bookReadingLogs = readingLogs.kept.map((log) =>
    log.bookSyncId ? { ...log, bookSyncId: books.movedTo.get(log.bookSyncId) || log.bookSyncId } : log,
  );
  db.stepCounts = stepCounts.kept;
  db.walks = walks.kept;
  // 사라진 목표를 가리키던 시간은 남은 목표로 옮겨 붙인다(앱 SyncDeduplicator와 같게).
  db.goalTimeLogs = goalTimeLogs.kept.map((log) => ({
    ...log,
    goalSyncId: items.movedTo.get(log.goalSyncId) || log.goalSyncId,
  }));
  db.recordLinks = recordLinks.kept;
  db.studyCards = studyCards.kept;

  // 합쳐서 사라진 쪽에 삭제 표식을 남긴다.
  // 전체를 주고받을 때는 결과만 보면 됐지만, 바뀐 것만 받는 기기는 사라졌다는 사실을 따로 들어야 한다.
  const collapsedAt = nowMs();
  for (const [gone, entityType] of [
    [items.movedTo, "CONTENT_ITEM"],
    [routines.movedTo, "ROUTINE"],
    [diaries.movedTo, "DIARY"],
    [todos.movedTo, "TODO"],
    [books.movedTo, "BOOK"],
    [reports.movedTo, "GROWTH_REPORT"],
    [moodLogs.movedTo, "MOOD_LOG"],
    [readingLogs.movedTo, "BOOK_READING_LOG"],
    [stepCounts.movedTo, "STEP_COUNT"],
    [walks.movedTo, "WALK"],
    [goalTimeLogs.movedTo, "GOAL_TIME_LOG"],
    [recordLinks.movedTo, "RECORD_LINK"],
    [studyCards.movedTo, "STUDY_CARD"],
    [new Map(selfLinks.map((syncId) => [syncId, syncId])), "RECORD_LINK"],
  ]) {
    for (const syncId of gone.keys()) {
      if (db.deletions.some((entry) => entry.syncId === syncId)) continue;
      db.deletions.push({ syncId, entityType, deletedAt: collapsedAt });
    }
  }

  db.exposureEvents = db.exposureEvents.map((event) => ({
    ...event,
    contentItemSyncId: items.movedTo.get(event.contentItemSyncId) || event.contentItemSyncId,
  }));
  db.routineChecks = db.routineChecks.map((check) => ({
    ...check,
    routineSyncId: routines.movedTo.get(check.routineSyncId) || check.routineSyncId,
  }));
  db.routineMemos = db.routineMemos.map((memo) => ({
    ...memo,
    routineSyncId: routines.movedTo.get(memo.routineSyncId) || memo.routineSyncId,
  }));
  db.contentMemos = db.contentMemos.map((memo) => ({
    ...memo,
    contentItemSyncId: items.movedTo.get(memo.contentItemSyncId) || memo.contentItemSyncId,
  }));

  return db;
}

/**
 * 내용이 같은 것끼리 묶어 최근에 손댄 쪽을 남깁니다.
 * 같은 시각이면 syncId 순으로 정해, 앱에서 돌려도 서버에서 돌려도 결과가 같게 합니다.
 */
function resolveDuplicates(records, fingerprint, prefer = newerRecord) {
  const winners = new Map();
  for (const record of records) {
    // 내용이 비어 있으면 무엇과도 같아 보이므로 묶지 않는다.
    const key = fingerprint(record);
    if (!key) continue;
    const current = winners.get(key);
    if (!current || prefer(record, current)) winners.set(key, record);
  }

  const movedTo = new Map();
  const kept = records.filter((record) => {
    const winner = winners.get(fingerprint(record));
    if (!winner || winner.syncId === record.syncId) return true;
    movedTo.set(record.syncId, winner.syncId);
    return false;
  });

  return { kept, movedTo };
}

/** 묶음에서 남길 쪽. 최근에 손댄 쪽이고, 같으면 syncId 순이다(앱 SyncDeduplicator.resolve와 같다). */
function newerRecord(record, current) {
  if (record.updatedAt !== current.updatedAt) return record.updatedAt > current.updatedAt;
  return record.syncId > current.syncId;
}

/**
 * 같은 날의 걸음 수는 많은 쪽이다. 나중에 읽은 쪽을 남기면 걸음을 덜 본 기기가 걸은 날을 지운다.
 * 앱 `SyncDeduplicator`의 stepCounts 승자(걸음 → 수정 시각 → syncId)와 같아야 한다.
 */
function moreSteps(record, current) {
  if (record.steps !== current.steps) return record.steps > current.steps;
  return newerRecord(record, current);
}

// 글만 같고 첨부가 다르면 다른 기록이다. 첨부까지 넣지 않으면
// 글 없이 사진만 올린 두 기록이 하나로 합쳐지면서 한쪽 사진이 사라진다.
function itemFingerprint(item) {
  return [
    item.type,
    norm(item.title),
    norm(item.body),
    norm(item.author),
    norm(item.sourceUrl),
    item.imageUris.join(","),
    item.videoUris.join(","),
    // 행복한 순간은 그때까지 본다. 다른 날 같은 글로 적은 두 순간("가족과 저녁")은 다른 기록이다(앱과 같게).
    ...(item.type === "HAPPY_MOMENT" ? [String(item.createdAt)] : []),
  ].join("|");
}

// 요일과 시각도 본다(사용자가 정함, 2026-11-17). 평일 06:30과 주말 08:00에 따로 둔 두 "기상"을 이름만 보고 합치면 한쪽이
// 지워진다. 앱 routineFingerprint와 같은 꼴이어야 한다(요일은 ISO 번호, 시각은 HH:mm).
function routineFingerprint(routine) {
  return [norm(routine.title), routineWeekdays(routine.weekdays).join(","), routineTime(routine.time)].join("|");
}

// 날씨와 기분도 함께 본다. 앱의 diaryFingerprint와 같은 항목이어야 한다.
// 종류와 답도 같은 이유로 본다. 같은 날 쓴 감사 일기와 반성 일기는 서로 다른 기록이다.
function diaryFingerprint(diary) {
  return [
    text(diary.entryDate),
    norm(diary.title),
    norm(diary.body),
    text(diary.weather),
    text(diary.mood),
    diary.kind,
    // 답에는 쉼표도 줄바꿈도 들어가므로 글자가 아닌 구분자로 잇는다.
    // 앱 SyncDeduplicator.ANSWER_SEPARATOR와 같은 값이어야 한다.
    diary.answers.map(norm).join(answerSeparator),
    diary.imageUris.join(","),
    diary.videoUris.join(","),
    diary.audioUris.join(","),
  ].join("|");
}

// 사진도 본다(보관함·일기와 같게). 같은 날 "반품하기" 둘에 영수증이 하나씩 붙어 있으면 서로 다른 할 일이다.
// 반복도 본다(2026-11-19) — 같은 날 한 번뿐인 "월세"와 매달 "월세"는 다른 할 일이다. 휴대폰과 웹이 같은 회차를 끝내
// 다음 회차를 둘 다 만들면 반복까지 같아 하나로 합쳐진다. 앱 SyncDeduplicator.todoFingerprint와 같아야 한다.
function todoFingerprint(todo) {
  return [text(todo.dueDate), norm(todo.title), norm(todo.note), todo.imageUris.join(","), text(todo.repeatRule)].join("|");
}

/**
 * 하루에 책 하나당 하나다. 읽은 쪽수는 견주지 않는다.
 *
 * 두 기기에서 같은 날 같은 책을 적으면 쪽수가 서로 다르기 마련인데, 그것까지 견주면 둘 다 남아
 * 그날 읽은 쪽수가 겹쳐 세진다. 앱 `SyncDeduplicator.readingLogFingerprint`와 같아야 한다.
 */
function readingLogFingerprint(log) {
  const book = text(log.bookSyncId);
  const date = text(log.readDate);
  if (!book || !date) return "";
  return book + "|" + date;
}

/**
 * 하루 안의 흐름을 남깁니다(사용자가 정함, 2026-10-29). 날짜·기분·생성·수정 시각까지
 * 같은 사본만 합칩니다. 생성 시각만 보면 예전에 고쳐 찍은 기록을 잃고, 분 단위로 뭉개면
 * 실제로 연달아 바뀐 기분을 잃습니다. 앱 moodLogFingerprint와 판정·승자가 같아야 합니다.
 */
function moodLogFingerprint(log) {
  return [text(log.entryDate), text(log.mood), log.createdAt, log.updatedAt].join("|");
}

/** 하루에 하나다. 앱 `SyncDeduplicator.stepCountFingerprint`와 같아야 한다. */
function stepCountFingerprint(count) {
  return text(count.date);
}

/**
 * 시작한 순간(밀리초)이 같으면 같은 걷기다. 같은 걷기를 다른 syncId로 다시 올려도 한 번만 남는다.
 * 앱 `SyncDeduplicator.walkFingerprint`와 같아야 한다.
 */
function walkFingerprint(walk) {
  return walk.startedAt > 0 ? String(walk.startedAt) : "";
}

/**
 * 같은 목표에 같은 순간(밀리초) 남긴 시간이면 같은 기록이다. 다른 syncId로 다시 올려도 한 번만 센다.
 * 앱 `SyncDeduplicator.goalTimeLogFingerprint`와 같아야 한다.
 */
function goalTimeLogFingerprint(log) {
  const goal = text(log.goalSyncId);
  return goal && log.loggedAt > 0 ? `${goal}|${log.loggedAt}` : "";
}

/**
 * 같은 노트에 같은 물음이면 같은 카드다(띄어쓰기·대소문자만 다른 것도). 앱 `SyncDeduplicator.studyCardFingerprint`와 같아야 한다.
 */
function studyCardFingerprint(card) {
  const note = text(card.noteSyncId);
  return note && text(card.question) ? `${note}|${norm(card.question)}` : "";
}

/**
 * 같은 두 기록을 잇는 줄이면 같은 줄이다. 줄에는 방향이 없어 두 끝을 글자 차례로 늘어놓는다.
 * 앱 `RecordLinks.fingerprint`와 같아야 한다(어긋나면 두 기기가 끝없이 서로를 고친다).
 */
function recordLinkFingerprint(link) {
  const from = text(link.fromSyncId);
  const to = text(link.toSyncId);
  if (!from || !to) return "";
  const a = `${text(link.fromKind)}:${from}`;
  const b = `${text(link.toKind)}:${to}`;
  return a <= b ? `${a}|${b}` : `${b}|${a}`;
}

/**
 * 같은 기간을 두고 받은 피드백은 한 편만 남긴다.
 *
 * 두 기기에서 같은 주를 각각 돌리면 글은 조금씩 달라도 말하는 바는 같다.
 * 본문까지 견주면 늘 다른 것이 되어 쌓이기만 하므로 기간과 단위로만 본다.
 * 앱의 reportFingerprint와 같아야 한다.
 */
function reportFingerprint(report) {
  return [text(report.period), text(report.periodStart), text(report.periodEnd)].join("|");
}

/**
 * 같은 책은 제목과 저자로 본다.
 *
 * 읽은 쪽수는 넣지 않는다. 두 기기에서 같은 책을 각자 담으면 진도가 다른 것이 당연한데,
 * 쪽수까지 보면 서로 다른 책이 되어 목록에 같은 책이 두 벌 남는다. 앱의 bookFingerprint와 같아야 한다.
 */
function bookFingerprint(book) {
  return [norm(book.title), norm(book.author)].join("|");
}

/** 띄어쓰기와 대소문자만 다른 것도 같은 내용으로 본다. */
function norm(value) {
  return text(value).toLowerCase().replace(/\s+/g, " ");
}

/**
 * 겹치는 숫자 id만 다시 매깁니다.
 *
 * 병합 결과에는 서로 다른 기기에서 온 같은 숫자 id가 함께 들어옵니다.
 * 그대로 두면 /api/content/{id} 같은 경로가 둘 중 아무거나 집게 되고,
 * 이벤트도 엉뚱한 항목에 붙습니다.
 *
 * **멀쩡한 id는 그대로 둡니다.** 예전에는 1부터 전부 다시 매겼는데, 그러면 한 건만 추가돼도
 * 뒤쪽 번호가 모두 밀려 전 레코드가 "바뀐 것"이 됩니다. 바뀐 것만 주고받으려면
 * 안 바뀐 레코드는 정말로 안 바뀌어야 합니다.
 */
function reindex(db) {
  // 9 이전 레코드는 부모를 숫자 id로만 가리킨다. 번호를 바꾸기 전에 syncId로 옮겨 둔다.
  const itemSyncIdByOldId = oldIdToSyncId(db.items);
  const routineSyncIdByOldId = oldIdToSyncId(db.routines);
  const parentOf = (child, ownField, oldIdField, byOldId) =>
    text(child[ownField]) || byOldId.get(child[oldIdField]) || "";

  const events = db.exposureEvents.map((event) => ({
    ...event,
    contentItemSyncId: parentOf(event, "contentItemSyncId", "contentItemId", itemSyncIdByOldId),
  }));
  const checks = db.routineChecks.map((check) => ({
    ...check,
    routineSyncId: parentOf(check, "routineSyncId", "routineId", routineSyncIdByOldId),
  }));
  const memos = db.routineMemos.map((memo) => ({
    ...memo,
    routineSyncId: parentOf(memo, "routineSyncId", "routineId", routineSyncIdByOldId),
  }));
  const contentMemos = db.contentMemos.map((memo) => ({
    ...memo,
    contentItemSyncId: parentOf(memo, "contentItemSyncId", "contentItemId", itemSyncIdByOldId),
  }));

  db.items = withStableIds(db.items);
  db.routines = withStableIds(db.routines);

  const itemIds = new Map(db.items.map((item) => [item.syncId, item.id]));
  const routineIds = new Map(db.routines.map((routine) => [routine.syncId, routine.id]));

  // 이력은 항목이 지워진 뒤에도 남으므로, 부모를 못 찾아도 버리지 않고 0으로 끊는다.
  db.exposureEvents = withStableIds(events).map((event) => ({
    ...event,
    contentItemId: itemIds.get(event.contentItemSyncId) || 0,
  }));
  db.routineChecks = withStableIds(checks).map((check) => ({
    ...check,
    routineId: routineIds.get(check.routineSyncId) || 0,
  }));
  // 메모는 루틴 안에서만 보이므로, 붙을 루틴이 없으면 남겨도 볼 방법이 없다.
  db.routineMemos = withStableIds(memos.filter((memo) => routineIds.has(memo.routineSyncId))).map((memo) => ({
    ...memo,
    routineId: routineIds.get(memo.routineSyncId),
  }));
  // 글귀 메모도 같다. 붙을 글귀가 없으면 어디에도 그릴 수 없다.
  db.contentMemos = withStableIds(contentMemos.filter((memo) => itemIds.has(memo.contentItemSyncId))).map((memo) => ({
    ...memo,
    contentItemId: itemIds.get(memo.contentItemSyncId),
  }));
  // 일기·할 일·책은 딸린 자식이 없어 번호만 보면 된다.
  // 글귀가 책을(bookSyncId), 루틴이 뽑아낸 글귀를(sourceContentSyncId) 가리키지만
  // 숫자 id가 아니라 syncId로 가리켜서 번호가 바뀌어도 그대로다.
  db.diaries = withStableIds(db.diaries);
  db.todos = withStableIds(db.todos);
  db.books = withStableIds(db.books);
  db.growthReports = withStableIds(db.growthReports);
  db.moodLogs = withStableIds(db.moodLogs);
  // 독서 기록은 책이 지워진 뒤에도 남는다(읽은 것은 책과 별개로 이미 한 일이다).
  // 그래서 이력처럼 부모를 못 찾아도 버리지 않고 숫자 id만 0으로 끊는다.
  const bookIds = new Map(db.books.map((book) => [book.syncId, book.id]));
  db.bookReadingLogs = withStableIds(db.bookReadingLogs).map((log) => ({
    ...log,
    bookId: bookIds.get(log.bookSyncId) || 0,
  }));
  // 걸음 수와 걷기는 딸린 것도 가리키는 것도 없어 번호만 보면 된다.
  db.stepCounts = withStableIds(db.stepCounts);
  db.walks = withStableIds(db.walks);
  // 목표에 들인 시간은 그 목표 안에서만 보인다. 붙을 목표가 없으면 어디에도 그릴 수 없다(글귀 메모와 같다).
  db.goalTimeLogs = withStableIds(db.goalTimeLogs.filter((log) => itemIds.has(log.goalSyncId)));
  // 이은 줄은 양쪽 기록을 syncId로만 가리켜 번호만 보면 된다. 지운 기록을 가리키는 줄도 버리지 않는다 — 화면이 뺀다(앱과 같게).
  db.recordLinks = withStableIds(db.recordLinks);
  // 핵심 카드는 그 노트 안에서만 보인다. 붙을 노트가 없으면 어디에도 그릴 수 없다(목표에 들인 시간과 같다).
  db.studyCards = withStableIds(db.studyCards.filter((card) => itemIds.has(card.noteSyncId)));

  return db;
}

/**
 * 쓸 수 있는 id는 그대로 두고, 겹치거나 없는 것만 빈 번호로 채웁니다.
 *
 * 먼저 나온 쪽이 자기 번호를 지킵니다. 순서가 바뀌면 안 바뀐 레코드까지 새 번호를 받아
 * 증분 동기화가 매번 전부를 보내게 됩니다.
 */
function withStableIds(records) {
  const taken = new Set();
  const needsId = [];
  const assigned = records.map((record) => {
    const id = positiveInt(record.id);
    if (id > 0 && !taken.has(id)) {
      taken.add(id);
      return record;
    }
    needsId.push(record);
    return record;
  });

  let next = 1;
  const nextFreeId = () => {
    while (taken.has(next)) next += 1;
    taken.add(next);
    return next;
  };
  const fresh = new Map(needsId.map((record) => [record, nextFreeId()]));

  return assigned.map((record) => (fresh.has(record) ? { ...record, id: fresh.get(record) } : record));
}

/** 같은 숫자 id가 여러 번 나오면 어느 쪽인지 알 수 없으므로 아예 잇지 않는다. */
function oldIdToSyncId(records) {
  const seen = new Map();
  const ambiguous = new Set();
  for (const record of records) {
    if (seen.has(record.id)) ambiguous.add(record.id);
    seen.set(record.id, record.syncId);
  }
  for (const id of ambiguous) seen.delete(id);
  return seen;
}

function mergeMutable(current, incoming, deletedAt) {
  const merged = new Map();
  for (const record of current) merged.set(record.syncId, record);
  for (const record of incoming) {
    const existing = merged.get(record.syncId);
    // 같은 시각이면 서버에 있던 쪽을 남겨 결과가 흔들리지 않게 한다.
    if (!existing || record.updatedAt > existing.updatedAt) merged.set(record.syncId, record);
  }

  return [...merged.values()].filter((record) => {
    const removedAt = deletedAt.get(record.syncId);
    if (removedAt === undefined) return true;
    // 지운 뒤 다시 고쳤다면 그 수정이 이긴다.
    return removedAt < record.updatedAt;
  });
}

function mergeAppendOnly(current, incoming, deletedAt) {
  const merged = new Map();
  for (const record of current) merged.set(record.syncId, record);
  for (const record of incoming) {
    if (!merged.has(record.syncId)) merged.set(record.syncId, record);
  }
  return [...merged.values()].filter((record) => !deletedAt.has(record.syncId));
}

/**
 * 삭제 표식은 지운 항목이 되살아나지 않게 하려고 남기는 것이라 계속 쌓입니다.
 * 앱과 같은 기간을 써야 합니다. 한쪽만 지우면 다른 쪽이 매번 되돌려 줍니다.
 * (앱: SyncCoordinator.DELETION_RETENTION_DAYS)
 */
function pruneDeletions(deletions) {
  const before = nowMs() - deletionRetentionDays * 24 * 60 * 60 * 1000;
  return deletions.filter((entry) => entry.deletedAt >= before);
}

function mergeDeletions(current, incoming) {
  const merged = new Map();
  for (const entry of [...current, ...incoming]) {
    const existing = merged.get(entry.syncId);
    if (!existing || entry.deletedAt > existing.deletedAt) merged.set(entry.syncId, entry);
  }
  return [...merged.values()];
}

function replaceSnapshot(db, payload) {
  // 세대를 넘긴다. 바뀐 것만 받던 기기는 세대가 다르면 전체를 다시 받는다.
  //
  // 사라진 레코드마다 삭제 표식을 남기는 방법도 있지만 그렇게 하지 않는다.
  // 업로드는 이미 "통째로 교체"라고 경고하는 동작인데, 표식까지 남기면 실수로 빠뜨린 기록을
  // 다른 기기에서 되살릴 길까지 없어진다. 세대만 넘기면 다른 기기는 서버 상태를 그대로 받아
  // 같은 결과에 이르면서도, 표식이 없으니 그 기기의 기록은 다음 병합에서 서버로 올라간다.
  db.epoch = Math.max(0, positiveInt(db.epoch)) + 1;

  db.settings = { ...defaultSettings, ...(payload.settings || {}) };
  db.settingsUpdatedAt = integer(payload.settingsUpdatedAt, nowMs());
  db.deletions = Array.isArray(payload.deletions) ? payload.deletions.map(normalizeDeletion).filter(Boolean) : [];
  db.items = Array.isArray(payload.items) ? payload.items.map(normalizeContent).filter(Boolean) : [];
  db.exposureEvents = Array.isArray(payload.exposureEvents)
    ? payload.exposureEvents.map(normalizeEvent).filter(Boolean)
    : [];
  db.routines = Array.isArray(payload.routines) ? payload.routines.map(normalizeRoutine).filter(Boolean) : [];
  db.routineChecks = Array.isArray(payload.routineChecks)
    ? payload.routineChecks.map(normalizeRoutineCheck).filter(Boolean)
    : [];
  db.routineMemos = Array.isArray(payload.routineMemos)
    ? payload.routineMemos.map(normalizeRoutineMemo).filter(Boolean)
    : [];
  db.contentMemos = Array.isArray(payload.contentMemos)
    ? payload.contentMemos.map(normalizeContentMemo).filter(Boolean)
    : [];
  // 업로드는 서버를 기기 데이터로 통째로 바꾸는 동작이다.
  // 여기서 빠뜨리면 그 종류만 서버에 남아, 사용자가 지운 일기가 다음 병합에 되살아난다.
  db.diaries = Array.isArray(payload.diaries) ? payload.diaries.map(normalizeDiary).filter(Boolean) : [];
  db.todos = Array.isArray(payload.todos) ? payload.todos.map(normalizeTodo).filter(Boolean) : [];
  db.books = Array.isArray(payload.books) ? payload.books.map(normalizeBook).filter(Boolean) : [];
  db.growthReports = Array.isArray(payload.growthReports)
    ? payload.growthReports.map(normalizeGrowthReport).filter(Boolean)
    : [];
  db.moodLogs = Array.isArray(payload.moodLogs) ? payload.moodLogs.map(normalizeMoodLog).filter(Boolean) : [];
  db.bookReadingLogs = Array.isArray(payload.bookReadingLogs)
    ? payload.bookReadingLogs.map(normalizeBookReadingLog).filter(Boolean)
    : [];
  db.stepCounts = Array.isArray(payload.stepCounts) ? payload.stepCounts.map(normalizeStepCount).filter(Boolean) : [];
  db.walks = Array.isArray(payload.walks) ? payload.walks.map(normalizeWalk).filter(Boolean) : [];
  db.goalTimeLogs = Array.isArray(payload.goalTimeLogs)
    ? payload.goalTimeLogs.map(normalizeGoalTimeLog).filter(Boolean)
    : [];
  db.recordLinks = Array.isArray(payload.recordLinks) ? payload.recordLinks.map(normalizeRecordLink).filter(Boolean) : [];
  db.studyCards = Array.isArray(payload.studyCards) ? payload.studyCards.map(normalizeStudyCard).filter(Boolean) : [];
  return db;
}

function saveContent(db, payload, itemId = null) {
  const existing = itemId ? db.items.find((item) => item.id === itemId) : null;
  const normalized = normalizeContent({
    ...existing,
    ...payload,
    id: itemId || payload.id || nextId(db.items),
    // 웹에서 고쳤다는 사실을 병합이 알아야 합니다. 안 올리면 기기의 옛 사본이 이겨 되돌아갑니다.
    updatedAt: nowMs(),
    createdAt: payload.createdAt || existing?.createdAt || nowMs(),
    lastShownAt: Object.hasOwn(payload, "lastShownAt") ? payload.lastShownAt : existing?.lastShownAt,
    showCount: Object.hasOwn(payload, "showCount") ? payload.showCount : existing?.showCount || 0,
    isFavorite: Object.hasOwn(payload, "isFavorite") ? payload.isFavorite : existing?.isFavorite || false,
  });
  if (normalized.type === "NOT_TO_DO") {
    if (!normalized.title) throw new HttpError(400, "금지할 것을 입력해 주세요.");
  } else if (normalized.type === "PRINCIPLE") {
    // 기준은 제목 한 줄이면 충분하다. 이유는 안 적어도 된다.
    if (!normalized.title) throw new HttpError(400, "원칙을 입력해 주세요.");
  } else if (goalContentTypes.has(normalized.type)) {
    // 되고 싶은 모습·목표·이름 한 줄이면 된다. 설명은 안 적어도 된다.
    if (!normalized.title) throw new HttpError(400, "제목을 입력해 주세요.");
  } else if (!normalized.body && !normalized.sourceUrl && normalized.imageUris.length === 0 && normalized.videoUris.length === 0) {
    throw new HttpError(400, "본문, 링크, 사진, 영상 중 하나는 필요합니다.");
  }
  if (!normalized.title) {
    normalized.title = (normalized.body || normalized.sourceUrl || "새 게시글").slice(0, 24);
  }
  upsert(db.items, normalized);
  return normalized;
}

function saveRoutine(db, payload, routineId = null) {
  const existing = routineId ? db.routines.find((routine) => routine.id === routineId) : null;
  const normalized = normalizeRoutine({
    ...existing,
    ...payload,
    id: routineId || payload.id || nextId(db.routines),
    updatedAt: nowMs(),
    // 새 루틴은 하루의 맨 뒤에 붙습니다. 이름을 고칠 때 차례가 움직이면 하루 흐름이 흐트러집니다.
    orderIndex: payload.orderIndex ?? existing?.orderIndex ?? nextOrderIndex(db.routines),
    createdAt: payload.createdAt || existing?.createdAt || nowMs(),
  });
  if (!normalized.title) throw new HttpError(400, "루틴 이름을 입력해 주세요.");
  upsert(db.routines, normalized);
  return normalized;
}

/** 새 루틴이 받을 차례. 앱 `RoutineOrder.nextIndex`와 같은 규칙입니다. */
function nextOrderIndex(routines) {
  return routines.reduce((max, routine) => Math.max(max, positiveInt(routine.orderIndex)), -1) + 1;
}

/**
 * 하루에 밟는 차례대로 늘어놓습니다. 앱 `RoutineOrder.sorted`와 같은 줄이어야 합니다.
 *
 * 번호가 겹치면(두 기기에서 각각 만든 루틴이 만난 경우) 만든 지 오래된 쪽이 앞입니다.
 * 그래야 어느 기기에서나 같은 줄로 보입니다.
 */
function sortedRoutines(routines) {
  return [...routines].sort(
    (a, b) =>
      positiveInt(a.orderIndex) - positiveInt(b.orderIndex) ||
      integer(a.createdAt, 0) - integer(b.createdAt, 0) ||
      compareText(a.syncId, b.syncId),
  );
}

function compareText(a, b) {
  const left = String(a || "");
  const right = String(b || "");
  if (left === right) return 0;
  return left < right ? -1 : 1;
}

/**
 * 루틴을 `targetIndex` 자리(0부터)로 옮깁니다. 앱 `RoutineOrder.movedTo`와 같은 규칙입니다.
 *
 * 차례가 실제로 달라진 루틴만 손댑니다. 안 바뀐 것까지 `updatedAt`을 올리면 서버가 새 리비전을
 * 붙여, 증분 동기화가 바뀐 것 없이도 매번 루틴 전부를 실어 나릅니다.
 * 옮긴 뒤에는 0부터 빈틈없이 번호를 다시 매겨, 겹치거나 비어 있던 번호가 저절로 반듯해집니다.
 * 줄 밖을 가리키면 맨 위·맨 아래로 당겨 붙입니다.
 */
function moveRoutineTo(db, routineId, targetIndex) {
  const ordered = sortedRoutines(db.routines);
  const from = ordered.findIndex((routine) => routine.id === routineId);
  if (from < 0) throw new HttpError(404, "루틴을 찾을 수 없습니다.");
  const to = Math.min(Math.max(targetIndex, 0), ordered.length - 1);
  if (to === from) return { moved: false, routines: ordered };

  const moved = [...ordered];
  moved.splice(to, 0, moved.splice(from, 1)[0]);
  const now = nowMs();
  let changed = 0;
  moved.forEach((routine, index) => {
    if (positiveInt(routine.orderIndex) === index) return;
    upsert(db.routines, { ...routine, orderIndex: index, updatedAt: now });
    changed += 1;
  });
  return { moved: changed > 0, routines: sortedRoutines(db.routines) };
}

/**
 * `direction`이 가리키는 자리를 셈합니다. 앱 `RoutineOrder.moved`와 같은 규칙입니다.
 *
 * up·down은 한 칸, top·bottom은 줄 끝입니다. 한 칸씩만 있으면 서른 번째 루틴을 맨 위로
 * 올리는 데 스물아홉 번을 불러야 합니다.
 */
function moveRoutine(db, routineId, direction) {
  const from = sortedRoutines(db.routines).findIndex((routine) => routine.id === routineId);
  if (from < 0) throw new HttpError(404, "루틴을 찾을 수 없습니다.");
  const target = {
    up: from - 1,
    down: from + 1,
    top: 0,
    bottom: db.routines.length - 1,
  }[direction];
  return moveRoutineTo(db, routineId, target);
}

/**
 * 웹에서 만든 일기를 저장합니다.
 *
 * `updatedAt`을 반드시 지금으로 올립니다. 그대로 두면 기기에 있는 옛 사본이 병합에서 이겨
 * 웹에서 고친 내용이 조용히 되돌아갑니다.
 */
function saveDiary(db, payload, diaryId = null) {
  const existing = diaryId ? db.diaries.find((diary) => diary.id === diaryId) : null;
  const normalized = normalizeDiary({
    ...existing,
    ...payload,
    id: diaryId || payload.id || nextId(db.diaries),
    updatedAt: nowMs(),
    createdAt: payload.createdAt || existing?.createdAt || nowMs(),
  });
  if (!normalized) throw new HttpError(400, "날짜를 입력해 주세요.");
  // 사진만 올리는 날도 있어서 본문만 보고 판단하지 않습니다. 앱의 hasSomethingToSave와 같은 기준입니다.
  const hasSomething =
    normalized.title ||
    normalized.body ||
    normalized.weather ||
    normalized.mood ||
    normalized.answers.some(Boolean) ||
    normalized.imageUris.length ||
    normalized.videoUris.length ||
    normalized.audioUris.length;
  if (!hasSomething) throw new HttpError(400, "내용이나 날씨·기분 중 하나는 필요합니다.");
  upsert(db.diaries, normalized);
  return normalized;
}

/** 할 일도 같은 이유로 `updatedAt`을 지금으로 올립니다. */
function saveTodo(db, payload, todoId = null) {
  const existing = todoId ? db.todos.find((todo) => todo.id === todoId) : null;
  const merged = {
    ...existing,
    ...payload,
    id: todoId || payload.id || nextId(db.todos),
    updatedAt: nowMs(),
    createdAt: payload.createdAt || existing?.createdAt || nowMs(),
  };
  // normalizeTodo는 둘 중 하나만 없어도 null을 돌려주므로, 무엇이 빠졌는지 먼저 알려 줍니다.
  if (!text(merged.title)) throw new HttpError(400, "할 일 이름을 입력해 주세요.");
  if (!text(merged.dueDate)) throw new HttpError(400, "마감 날짜를 입력해 주세요.");
  // 웹은 반복 칸 없이 고칩니다. 있던 반복은 지키되, 날짜를 옮겼으면 매달·매년의 날을 새 날짜로 다시 잡습니다(앱과 같게).
  if (existing?.repeatRule && !("repeatRule" in payload)) {
    merged.repeatRule = reanchorTodoRepeat(existing.repeatRule, existing.dueDate, text(merged.dueDate));
  }
  const normalized = normalizeTodo(merged);
  upsert(db.todos, normalized);
  return normalized;
}

/** 책도 같은 이유로 `updatedAt`을 지금으로 올립니다. */
function saveBook(db, payload, bookId = null) {
  const existing = bookId ? db.books.find((book) => book.id === bookId) : null;
  const merged = {
    ...existing,
    ...payload,
    id: bookId || payload.id || nextId(db.books),
    updatedAt: nowMs(),
    createdAt: payload.createdAt || existing?.createdAt || nowMs(),
    startedAt: existing?.startedAt ?? payload.startedAt ?? nowMs(),
  };
  if (!text(merged.title)) throw new HttpError(400, "책 제목을 입력해 주세요.");

  const normalized = normalizeBook(merged);
  // 다 읽었다고 하면 완독 시각을 남기고, 다시 읽는 중이면 지운다.
  if (normalized.status === "FINISHED") {
    normalized.finishedAt = normalized.finishedAt || nowMs();
    if (normalized.totalPages > 0) normalized.currentPage = normalized.totalPages;
  } else {
    normalized.finishedAt = null;
  }
  upsert(db.books, normalized);
  // 다 읽음은 진도가 그대로여도 읽은 날입니다(사용자가 정함, 2026-10-30).
  // 앱 BookReading.becameFinished와 같습니다. 이미 읽은 책을 새로 담는 것은 오늘 읽었다는 뜻이
  // 아니므로 있던 책의 전환만 봅니다. 다시 읽는 중이나 제목 수정도 기록을 만들거나 지우지 않습니다.
  // 하루 한 줄은 recordReading이 지킵니다.
  const becameFinished = existing && existing.status !== "FINISHED" && normalized.status === "FINISHED";
  if (normalized.currentPage > (existing?.currentPage || 0) || becameFinished) {
    recordReading(db, normalized, existing?.currentPage || 0);
  }
  return normalized;
}

/**
 * 오늘 이 책을 읽었다고 남깁니다.
 *
 * 책에는 마지막 쪽만 남아서, 이것이 없으면 언제 읽었는지 되짚을 수 없습니다.
 * 하루에 책 하나당 한 줄이고, 같은 날 또 적으면 마지막 쪽만 올립니다.
 * 앱 `AppRepository.recordReading`과 같은 규칙입니다.
 */
function recordReading(db, book, previousPage) {
  if (!Array.isArray(db.bookReadingLogs)) db.bookReadingLogs = [];
  const readDate = todayDate();
  const existing = db.bookReadingLogs.find(
    (log) => log.bookSyncId === book.syncId && log.readDate === readDate,
  );
  if (existing) {
    existing.updatedAt = nowMs();
    existing.bookId = book.id;
    existing.bookTitle = book.title;
    existing.endPage = book.currentPage;
    return existing;
  }
  const log = normalizeBookReadingLog({
    id: nextId(db.bookReadingLogs),
    syncId: randomUUID(),
    updatedAt: nowMs(),
    bookId: book.id,
    bookSyncId: book.syncId,
    bookTitle: book.title,
    readDate,
    startPage: Math.max(0, previousPage),
    endPage: book.currentPage,
    createdAt: nowMs(),
  });
  db.bookReadingLogs.push(log);
  return log;
}

/**
 * 읽고 있는 책에서 글귀를 바로 뽑아 보관함에 넣습니다.
 *
 * 저자와 제목을 책에서 채워 주므로 사용자는 문장과 쪽수만 적으면 됩니다.
 * 적은 쪽수가 지금 읽는 쪽보다 뒤면 진도도 함께 옮깁니다. 뽑았다는 것은 거기까지 읽었다는 뜻입니다.
 */
function extractQuoteFromBook(db, bookId, payload) {
  const book = db.books.find((candidate) => candidate.id === bookId);
  if (!book) throw new HttpError(404, "책을 찾을 수 없습니다.");
  const body = text(payload?.body);
  if (!body) throw new HttpError(400, "뽑아낼 글귀를 입력해 주세요.");
  const page = Math.max(0, positiveInt(payload?.page));

  const quote = saveContent(db, {
    type: "QUOTE",
    title: book.title,
    body,
    author: book.author,
    category: bookCategory,
    bookSyncId: book.syncId,
    bookPage: page,
  });

  if (page > book.currentPage) {
    saveBook(db, { currentPage: page }, book.id);
  }
  return quote;
}

/**
 * 임시저장소 글을 책의 독후감 끝에 붙입니다(앱 1.33.3 `AppRepository.classifyInboxAsBookReview`와 같게 — 사용자가 정함,
 * 2026-12-06). 독후감에는 `12월 7일 · 120쪽` 머리 줄과 글이 붙고, 원문은 같은 syncId의 메모가 되어 첨부·덧메모·주소를
 * 지키며, 원문과 책을 잇는 줄을 남깁니다. 진도는 바꾸지 않습니다. 이미 정리한 글(임시저장소가 아님)은 거절해 두 번 눌러도
 * 독후감에 두 번 붙지 않습니다. 셋은 한 `withDb` 안이라 함께 저장되거나 함께 버려집니다.
 */
function classifyInboxAsBookReview(db, itemId, payload) {
  const item = requireItem(db, itemId);
  if (item.type !== "INBOX") throw new HttpError(409, "이미 정리한 글입니다.");
  const bookSyncId = text(payload?.bookSyncId);
  const bookId = positiveInt(payload?.bookId);
  const book = db.books.find((candidate) => (bookSyncId ? candidate.syncId === bookSyncId : candidate.id === bookId));
  if (!book) throw new HttpError(404, "책을 찾을 수 없습니다. 다시 선택해 주세요.");
  const page = item.bookSyncId && item.bookSyncId === book.syncId ? positiveInt(item.bookPage) : 0;
  const entry = bookReviewEntry(todayDate(), page, text(item.body) ? item.body : item.title);
  if (!entry) throw new HttpError(400, "독후감에 넣을 글이 없습니다.");
  const review = String(book.review || "").trim() ? `${String(book.review).trimEnd()}\n\n${entry}` : entry;
  const savedBook = saveBook(db, { review }, book.id);
  const memo = saveContent(db, { type: "MEMO" }, item.id);
  linkRecordsOnce(db, { kind: "CONTENT_ITEM", syncId: memo.syncId }, { kind: "BOOK", syncId: savedBook.syncId });
  return { item: memo, book: savedBook };
}

/** 앱 `BookNotes.entry` — 머리 줄 `12월 7일 · 120쪽`(쪽을 모르면 빼고) 아래 글. 글이 비면 null. */
function bookReviewEntry(isoDate, page, value) {
  const body = String(value || "").trim().split("\n").map((line) => line.trimEnd()).join("\n");
  if (!body) return null;
  const [, month, day] = isoDate.split("-").map(Number);
  return `${month}월 ${day}일${page > 0 ? ` · ${page}쪽` : ""}\n${body}`;
}

/** 두 기록을 잇는 줄. 어느 쪽에서 이었든 이미 있으면 새로 만들지 않습니다(앱 `AppRepository.linkRecords`와 같게). */
function linkRecordsOnce(db, a, b) {
  if (!Array.isArray(db.recordLinks)) db.recordLinks = [];
  const exists = db.recordLinks.some(
    (link) =>
      (link.fromKind === a.kind && link.fromSyncId === a.syncId && link.toKind === b.kind && link.toSyncId === b.syncId) ||
      (link.fromKind === b.kind && link.fromSyncId === b.syncId && link.toKind === a.kind && link.toSyncId === a.syncId),
  );
  if (exists) return null;
  const now = nowMs();
  const link = normalizeRecordLink({
    id: nextId(db.recordLinks),
    syncId: randomUUID(),
    fromKind: a.kind,
    fromSyncId: a.syncId,
    toKind: b.kind,
    toSyncId: b.syncId,
    createdAt: now,
    updatedAt: now,
  });
  if (link) db.recordLinks.push(link);
  return link;
}

/** 최근 날짜가 위로. 같은 날이면 나중에 쓴 것이 위로 옵니다. */
function sortDiaries(diaries) {
  return [...diaries].sort(
    (a, b) => String(b.entryDate).localeCompare(String(a.entryDate)) || Number(b.createdAt || 0) - Number(a.createdAt || 0),
  );
}

/** 마감이 빠른 것부터. 앱의 오늘 목록과 읽는 순서를 맞춥니다. */
function sortTodos(todos) {
  return [...todos].sort(
    (a, b) => String(a.dueDate).localeCompare(String(b.dueDate)) || Number(a.createdAt || 0) - Number(b.createdAt || 0),
  );
}

/**
 * 루틴을 적을 날과 시각. 날을 안 보내거나 오늘이면 지금입니다. 지난날이면 그날의 지금 시각을 빌립니다 — 실제로 몇 시에
 * 했는지는 알 수 없고, 두 번 눌러도 서로 다른 시각이 되며 날짜는 그날을 벗어나지 않습니다(앱 `RoutineDays.checkTime`과 같게).
 * 오늘 뒤 날은 아직 오지 않은 날이라 받지 않습니다(앱 요일 줄도 막습니다).
 */
function routineDayTime(value) {
  const today = todayDate();
  const date = text(value);
  if (!date || date === today) return { date: today, checkedAt: nowMs() };
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date);
  const day = match ? new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3])) : null;
  if (!day || isoOf(day) !== date) throw new HttpError(400, "날짜는 yyyy-MM-dd 꼴이어야 합니다.");
  if (date > today) throw new HttpError(400, "오늘 뒤 날에는 적을 수 없습니다.");
  const now = new Date();
  const start = day.getTime();
  const end = new Date(day.getFullYear(), day.getMonth(), day.getDate() + 1).getTime() - 1;
  const at = new Date(day.getFullYear(), day.getMonth(), day.getDate(), now.getHours(), now.getMinutes(), now.getSeconds(), now.getMilliseconds());
  return { date, checkedAt: Math.min(end, Math.max(start, at.getTime())) };
}

/** 지역 시각 기준 `yyyy-MM-dd`. */
function isoOf(date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
}

/** 그날 그 루틴의 체크. */
function routineChecksOn(db, routineId, date) {
  return db.routineChecks.filter((check) => check.routineId === routineId && isoOf(new Date(check.checkedAt)) === date);
}

function saveRoutineCheck(db, payload) {
  const routine = db.routines.find((entry) => entry.id === positiveInt(payload.routineId));
  const normalized = normalizeRoutineCheck({
    ...payload,
    id: payload.id || nextId(db.routineChecks),
    routineSyncId: payload.routineSyncId || routine?.syncId,
    checkedAt: payload.checkedAt || nowMs(),
  });
  upsert(db.routineChecks, normalized);
  return normalized;
}

function saveRoutineMemo(db, payload) {
  const routine = db.routines.find((entry) => entry.id === positiveInt(payload.routineId));
  const normalized = normalizeRoutineMemo({
    ...payload,
    id: payload.id || nextId(db.routineMemos),
    routineSyncId: payload.routineSyncId || routine?.syncId,
    createdAt: payload.createdAt || nowMs(),
  });
  if (normalized.routineId <= 0 || !normalized.body) {
    throw new HttpError(400, "메모를 저장할 루틴과 내용이 필요합니다.");
  }
  upsert(db.routineMemos, normalized);
  return normalized;
}

/**
 * 글귀를 오늘부터 밟을 루틴으로 뽑아냅니다.
 *
 * 책에서 글귀를 뽑는 것(extractQuoteFromBook)과 같은 자리입니다. 앱의
 * AppRepository.extractRoutineFromContent와 같은 규칙이어야 합니다.
 *
 * **글귀 본문을 루틴 메모로 함께 옮깁니다.** 이름만 남기면 며칠 뒤에 왜 이걸 하기로 했는지
 * 알 수 없습니다. 뽑아낸 글귀는 sourceContentSyncId로 가리켜 둡니다.
 */
function extractRoutineFromContent(db, item, payload) {
  const title = text(payload?.title) || practiceTitleOf(item);
  if (!title) throw new HttpError(400, "루틴 이름을 입력해 주세요.");
  return saveRoutine(db, {
    title,
    note: text(payload?.note) || text(item.body) || text(item.title),
    category: practiceCategory,
    sourceContentSyncId: item.syncId,
  });
}

/**
 * 글귀에서 실천 이름을 뽑습니다. 앱 DetailScreen.practiceTitleOf와 같은 규칙입니다.
 *
 * 본문을 그대로 쓰지 않습니다. 글귀는 대개 한 문단이라 루틴 이름으로는 너무 길고,
 * 목록에서 잘려 무엇인지 알 수 없게 됩니다.
 */
function practiceTitleOf(item) {
  const source = text(item.title) || text(item.body);
  return source.split("\n")[0].trim().slice(0, 30).trim();
}

/**
 * 글귀에 메모를 답니다.
 *
 * 루틴 메모와 달리 체크를 남기지 않습니다. 여기 적는 것은 실천이 아니라 생각이라,
 * 하루의 실천 수를 늘리면 통계가 한 일보다 부풀어 보입니다.
 */
function saveContentMemo(db, payload) {
  const item = db.items.find((entry) => entry.id === positiveInt(payload.contentItemId));
  const normalized = normalizeContentMemo({
    ...payload,
    id: payload.id || nextId(db.contentMemos),
    contentItemSyncId: payload.contentItemSyncId || item?.syncId,
    createdAt: payload.createdAt || nowMs(),
  });
  if (normalized.contentItemId <= 0 || !normalized.body) {
    throw new HttpError(400, "메모를 저장할 글귀와 내용이 필요합니다.");
  }
  upsert(db.contentMemos, normalized);
  return normalized;
}

function recordContentEvent(db, itemId, eventType, trigger, incrementRead) {
  const item = requireItem(db, itemId);
  const occurredAt = nowMs();
  if (incrementRead) {
    item.lastShownAt = occurredAt;
    item.showCount = Number(item.showCount || 0) + 1;
  }
  const event = normalizeEvent({
    id: nextId(db.exposureEvents),
    contentItemId: item.id,
    contentItemSyncId: item.syncId,
    contentTitle: item.title || item.body.slice(0, 24),
    contentType: item.type,
    eventType,
    trigger,
    occurredAt,
  });
  db.exposureEvents.push(event);
  return event;
}

function markConfirmedOnce(db, itemId, trigger) {
  if (!readingContentTypes.has(db.items.find(item => item.id === itemId)?.type)) return false;
  const [start, end] = todayRange();
  const exists = db.exposureEvents.some(
    (event) =>
      event.contentItemId === itemId &&
      event.eventType === "CONFIRMED" &&
      event.occurredAt >= start &&
      event.occurredAt <= end,
  );
  if (exists) return false;
  recordContentEvent(db, itemId, "CONFIRMED", trigger, true);
  return true;
}

function toggleConfirmed(db, itemId, trigger) {
  if (!readingContentTypes.has(db.items.find(item => item.id === itemId)?.type)) return false;
  const [start, end] = todayRange();
  const before = db.exposureEvents.length;
  db.exposureEvents = db.exposureEvents.filter(
    (event) =>
      !(
        event.contentItemId === itemId &&
        event.eventType === "CONFIRMED" &&
        event.occurredAt >= start &&
        event.occurredAt <= end
      ),
  );
  if (db.exposureEvents.length < before) return false;
  recordContentEvent(db, itemId, "CONFIRMED", trigger, true);
  return true;
}

function todayConfirmedIds(db) {
  const [start, end] = todayRange();
  return [
    ...new Set(
      db.exposureEvents
        .filter((event) => event.eventType === "CONFIRMED" && event.occurredAt >= start && event.occurredAt <= end)
        .map((event) => event.contentItemId),
    ),
  ];
}

function todaySummary(db) {
  const [start, end] = todayRange();
  const events = db.exposureEvents.filter((event) => event.occurredAt >= start && event.occurredAt <= end);
  const summarize = (eventType) => {
    const counts = new Map();
    for (const event of events) {
      if (event.eventType !== eventType) continue;
      counts.set(event.contentTitle, (counts.get(event.contentTitle) || 0) + 1);
    }
    return [...counts.entries()]
      .sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]))
      .map(([title, count]) => ({ title, count }));
  };
  const shownItems = summarize("SHOWN");
  const confirmedItems = summarize("CONFIRMED");
  return {
    shownItems,
    confirmedItems,
    totalShown: shownItems.reduce((sum, item) => sum + item.count, 0),
    totalConfirmed: confirmedItems.reduce((sum, item) => sum + item.count, 0),
    confirmedTodayIds: todayConfirmedIds(db),
  };
}

function normalizeContent(item) {
  if (!item) return null;
  return {
    id: positiveInt(item.id),
    // 구버전 앱이 보낸 레코드에는 syncId가 없다. 여기서 채워 두면 이후 병합에 참여할 수 있다.
    syncId: syncId(item.syncId),
    updatedAt: integer(item.updatedAt, integer(item.createdAt, nowMs())),
    lastSurfacedAt: nullableInteger(item.lastSurfacedAt),
    type: normalizeEnum(item.type, contentTypes, "QUOTE"),
    title: text(item.title),
    body: text(item.body),
    author: text(item.author),
    sourceUrl: text(item.sourceUrl),
    thumbnailUrl: text(item.thumbnailUrl),
    category: text(item.category),
    tags: stringList(item.tags),
    imageUris: stringList(item.imageUris),
    videoUris: stringList(item.videoUris),
    // 어느 책 몇 쪽에서 뽑았는지. 책은 숫자 id가 아니라 syncId로 가리킨다.
    bookSyncId: text(item.bookSyncId),
    bookPage: Math.max(0, positiveInt(item.bookPage)),
    // 이상향·목표·롤모델을 위해 하는 루틴. 루틴의 syncId로 가리킨다(앱 ContentItemEntity.linkedRoutineSyncIds).
    // 여기서 빠뜨리면 병합을 한 번 거칠 때마다 이어 둔 루틴이 조용히 사라진다.
    linkedRoutineSyncIds: [...new Set(stringList(item.linkedRoutineSyncIds))],
    createdAt: integer(item.createdAt, nowMs()),
    lastShownAt: nullableInteger(item.lastShownAt),
    showCount: integer(item.showCount, 0),
    isFavorite: Boolean(item.isFavorite),
    // 여기서 빠뜨리면 병합을 한 번 거칠 때마다 "그만 보기"가 풀립니다(형식 31).
    rotation: normalizeEnum(item.rotation, quoteRotations, "NORMAL"),
  };
}

function normalizeEvent(event) {
  if (!event) return null;
  return {
    id: positiveInt(event.id),
    syncId: syncId(event.syncId),
    contentItemId: positiveInt(event.contentItemId),
    // 숫자 id는 기기마다 따로 증가하므로, 기기 간에는 이 값으로 항목을 가리킨다.
    contentItemSyncId: text(event.contentItemSyncId),
    contentTitle: text(event.contentTitle),
    contentType: normalizeEnum(event.contentType, contentTypes, "QUOTE"),
    eventType: normalizeEnum(event.eventType, eventTypes, "SHOWN"),
    trigger: normalizeEnum(event.trigger, triggers, "MANUAL_REFRESH"),
    occurredAt: integer(event.occurredAt, nowMs()),
  };
}

function normalizeRoutine(routine) {
  if (!routine) return null;
  return {
    id: positiveInt(routine.id),
    syncId: syncId(routine.syncId),
    updatedAt: integer(routine.updatedAt, integer(routine.createdAt, nowMs())),
    title: text(routine.title),
    note: text(routine.note),
    category: text(routine.category),
    // 하루에 밟는 차례. 작을수록 먼저다. 순서를 모르던 시절의 기기는 보내지 않으므로 0이 된다.
    orderIndex: positiveInt(routine.orderIndex),
    // 이 루틴을 뽑아낸 글귀. 숫자 id가 아니라 syncId로 가리킨다. 직접 만든 루틴이면 빈 문자열이다.
    sourceContentSyncId: text(routine.sourceContentSyncId),
    reminderEnabled: routine.reminderEnabled !== false,
    createdAt: integer(routine.createdAt, nowMs()),
    // 하는 요일(ISO 번호, 월=1 … 일=7)과 정해 둔 시각(HH:mm, 상시는 빈 글자). 빠뜨리면 병합 때마다 매일·상시로 돌아간다.
    weekdays: routineWeekdays(routine.weekdays),
    time: routineTime(routine.time),
  };
}

/**
 * 루틴의 요일. 앱 `RoutineSchedule`과 같은 규칙이다 — 모르는 번호는 버리고, 남는 것이 없으면(요일이 생기기 전의 루틴도)
 * 매일이다. 어느 날에도 보이지 않는 루틴은 지울 수도 고칠 수도 없게 숨는다.
 */
function routineWeekdays(value) {
  const days = Array.isArray(value)
    ? [...new Set(value.map((day) => integer(day, 0)).filter((day) => day >= 1 && day <= 7))].sort((a, b) => a - b)
    : [];
  return days.length ? days : [1, 2, 3, 4, 5, 6, 7];
}

/** 루틴의 시각 `HH:mm`. 꼴이 틀리거나 비었으면 상시(빈 글자)다. 앱 `RoutineSchedule.parseClock`과 같다. */
function routineTime(value) {
  const match = /^(\d{1,2}):(\d{2})$/.exec(text(value));
  if (!match) return "";
  const hour = Number(match[1]);
  const minute = Number(match[2]);
  if (hour > 23 || minute > 59) return "";
  return `${String(hour).padStart(2, "0")}:${match[2]}`;
}

function normalizeRoutineCheck(check) {
  if (!check) return null;
  return {
    id: positiveInt(check.id),
    syncId: syncId(check.syncId),
    routineId: positiveInt(check.routineId),
    routineSyncId: text(check.routineSyncId),
    routineTitle: text(check.routineTitle),
    checkedAt: integer(check.checkedAt, nowMs()),
  };
}

function normalizeRoutineMemo(memo) {
  if (!memo) return null;
  return {
    id: positiveInt(memo.id),
    syncId: syncId(memo.syncId),
    updatedAt: integer(memo.updatedAt, integer(memo.createdAt, nowMs())),
    routineId: positiveInt(memo.routineId),
    routineSyncId: text(memo.routineSyncId),
    routineTitle: text(memo.routineTitle),
    body: text(memo.body),
    createdAt: integer(memo.createdAt, nowMs()),
  };
}

function normalizeContentMemo(memo) {
  if (!memo) return null;
  return {
    id: positiveInt(memo.id),
    syncId: syncId(memo.syncId),
    updatedAt: integer(memo.updatedAt, integer(memo.createdAt, nowMs())),
    contentItemId: positiveInt(memo.contentItemId),
    // 숫자 id는 기기마다 따로 증가하므로, 기기 간에는 이 값으로 글귀를 가리킨다.
    contentItemSyncId: text(memo.contentItemSyncId),
    contentTitle: text(memo.contentTitle),
    body: text(memo.body),
    createdAt: integer(memo.createdAt, nowMs()),
  };
}

function normalizeDiary(diary) {
  if (!diary) return null;
  const entryDate = text(diary.entryDate);
  // 날짜가 없으면 어느 날 일기인지 알 수 없어 화면에 놓을 자리가 없다.
  if (!entryDate) return null;
  return {
    id: positiveInt(diary.id),
    syncId: syncId(diary.syncId),
    updatedAt: integer(diary.updatedAt, integer(diary.createdAt, nowMs())),
    entryDate,
    title: text(diary.title),
    body: text(diary.body),
    // 날씨와 기분은 앱의 DiaryWeather·DiaryMood 이름이다.
    // 서버는 값을 검사하지 않는다. 앱이 선택지를 늘려도 서버를 같이 고칠 필요가 없게 하려는 것이다.
    weather: text(diary.weather),
    mood: text(diary.mood),
    // 종류도 앱의 DiaryKind 이름이다. 옛 기기가 보낸 일기에는 없어서 자유 일기로 본다.
    kind: text(diary.kind) || "FREE",
    answers: normalizeAnswers(diary.answers),
    // 첨부는 URI 문자열만 오간다. 파일 자체는 기기에 있고 서버로 올라오지 않는다.
    imageUris: stringList(diary.imageUris),
    videoUris: stringList(diary.videoUris),
    audioUris: stringList(diary.audioUris),
    createdAt: integer(diary.createdAt, nowMs()),
  };
}

function normalizeTodo(todo) {
  if (!todo) return null;
  const title = text(todo.title);
  // 마감일은 없어도 된다("언젠가" 할 일). 여기서 버리면 기기에서 만든 것이 업로드에서 사라진다.
  const dueDate = text(todo.dueDate);
  if (!title) return null;
  return {
    id: positiveInt(todo.id),
    syncId: syncId(todo.syncId),
    updatedAt: integer(todo.updatedAt, integer(todo.createdAt, nowMs())),
    title,
    note: text(todo.note),
    dueDate,
    // 알람과 완료 시각은 없을 수 있다. 0으로 바꾸면 1970년에 끝낸 일처럼 보인다.
    remindAt: nullableInteger(todo.remindAt),
    doneAt: nullableInteger(todo.doneAt),
    createdAt: integer(todo.createdAt, nowMs()),
    // 붙여 둔 사진(사용자가 정함, 2026-11-15). 빠뜨리면 병합 때마다 사라진다.
    imageUris: stringList(todo.imageUris),
    // 반복(사용자가 정함, 2026-11-19)과 다음 회차를 만든 때. 빠뜨리면 병합 때마다 한 번뿐인 할 일로 돌아간다.
    // 날짜가 없으면 반복할 날이 없다(앱 TodoRepeats.ruleFor와 같게).
    repeatRule: dueDate ? todoRepeatRule(todo.repeatRule) : "",
    repeatedAt: nullableInteger(todo.repeatedAt),
  };
}

/**
 * 할 일의 반복 규칙을 다듬는다. 읽을 수 없는 꼴은 빈 글(반복 안 함)이다. 앱 `TodoRepeats.parse`·`normalize`와 같은 꼴:
 * `WEEKLY` · `BIWEEKLY` · `MONTHLY:31` · `YEARLY:02-29`.
 */
function todoRepeatRule(value) {
  const rule = parseTodoRepeat(value);
  if (!rule) return "";
  if (rule.kind === "WEEKLY" || rule.kind === "BIWEEKLY") return rule.kind;
  if (rule.kind === "MONTHLY") return `MONTHLY:${rule.day}`;
  return `YEARLY:${String(rule.month).padStart(2, "0")}-${String(rule.day).padStart(2, "0")}`;
}

function parseTodoRepeat(value) {
  const raw = text(value);
  if (raw === "WEEKLY" || raw === "BIWEEKLY") return { kind: raw };
  const monthly = /^MONTHLY:(\d{1,2})$/.exec(raw);
  if (monthly) {
    const day = Number(monthly[1]);
    return day >= 1 && day <= 31 ? { kind: "MONTHLY", day } : null;
  }
  const yearly = /^YEARLY:(\d{2})-(\d{2})$/.exec(raw);
  if (yearly) {
    const month = Number(yearly[1]);
    const day = Number(yearly[2]);
    // 2월 29일은 받는다(윤년이 아니면 28일에 온다). 어느 해에도 없는 날은 받지 않는다.
    if (month < 1 || month > 12 || day < 1 || day > daysInMonth(2024, month)) return null;
    return { kind: "YEARLY", month, day };
  }
  return null;
}

function daysInMonth(year, month) {
  return new Date(Date.UTC(year, month, 0)).getUTCDate();
}

function isoDateOf(year, month, day) {
  return `${year}-${String(month).padStart(2, "0")}-${String(day).padStart(2, "0")}`;
}

/**
 * 다음 회차의 날 — `due` 다음의 회차 가운데 `today`이거나 그 뒤인 첫 날. 앱 `TodoRepeats.nextDate`와 같은 규칙이다
 * (매달·매년은 처음 고른 날을 들고 있어 1월 31일의 매달은 2월 28일, 3월 31일로 간다).
 */
function nextRepeatDate(ruleText, due, today) {
  const rule = parseTodoRepeat(ruleText);
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(text(due));
  if (!rule || !match) return "";
  const [year, month, day] = [Number(match[1]), Number(match[2]), Number(match[3])];
  const occurrence = (step) => {
    if (rule.kind === "WEEKLY" || rule.kind === "BIWEEKLY") {
      const days = (rule.kind === "WEEKLY" ? 7 : 14) * step;
      const date = new Date(Date.UTC(year, month - 1, day + days));
      return isoDateOf(date.getUTCFullYear(), date.getUTCMonth() + 1, date.getUTCDate());
    }
    if (rule.kind === "MONTHLY") {
      const index = (month - 1) + step;
      const targetYear = year + Math.floor(index / 12);
      const targetMonth = (index % 12) + 1;
      return isoDateOf(targetYear, targetMonth, Math.min(rule.day, daysInMonth(targetYear, targetMonth)));
    }
    const targetYear = year + step;
    return isoDateOf(targetYear, rule.month, Math.min(rule.day, daysInMonth(targetYear, rule.month)));
  };
  let step = 1;
  let candidate = occurrence(step);
  // 날짜 글은 yyyy-MM-dd라 글자로 견주어도 날짜 차례와 같다.
  while (candidate < today && step < 5200) {
    step += 1;
    candidate = occurrence(step);
  }
  return candidate;
}

/** 다음 회차의 알람 — 그 회차의 날에서 같은 날 차이·같은 시각(이 서버의 자리 시각). 앱 `TodoRepeats.shiftReminder`와 같다. */
function shiftTodoReminder(remindAt, fromDate, toDate) {
  if (remindAt == null) return null;
  const at = new Date(remindAt);
  const [fy, fm, fd] = fromDate.split("-").map(Number);
  const [ty, tm, td] = toDate.split("-").map(Number);
  const remindDay = Date.UTC(at.getFullYear(), at.getMonth(), at.getDate());
  const offsetDays = Math.round((remindDay - Date.UTC(fy, fm - 1, fd)) / 86_400_000);
  return new Date(ty, tm - 1, td + offsetDays, at.getHours(), at.getMinutes(), at.getSeconds(), at.getMilliseconds()).getTime();
}

/**
 * 끝낸 할 일의 다음 회차(사용자가 정함, 2026-11-19). 반복하지 않거나, 이미 만들었거나, 날짜가 없으면 null.
 * 이름·메모·사진·반복을 옮긴다 — 앱 `TodoRepeats.nextOf`와 같다.
 */
function nextRepeatTodo(db, todo, now) {
  if (todo.repeatedAt || !todo.repeatRule || !todo.dueDate) return null;
  const dueDate = nextRepeatDate(todo.repeatRule, todo.dueDate, todayDate());
  if (!dueDate) return null;
  return normalizeTodo({
    id: nextId(db.todos),
    syncId: randomUUID(),
    updatedAt: now,
    title: todo.title,
    note: todo.note,
    dueDate,
    remindAt: shiftTodoReminder(todo.remindAt, todo.dueDate, dueDate),
    doneAt: null,
    createdAt: now,
    imageUris: todo.imageUris,
    repeatRule: todo.repeatRule,
    repeatedAt: null,
  });
}

/**
 * 웹에서 날짜를 옮긴 반복 할 일은 새 날짜로 다시 건다(매달·매년의 날). 날짜가 그대로면 있던 규칙을 지킨다 —
 * 앱 `TodoRepeats.ruleFor`와 같다.
 */
function reanchorTodoRepeat(ruleText, previousDue, dueDate) {
  const rule = parseTodoRepeat(ruleText);
  if (!rule || !dueDate) return "";
  if (dueDate === previousDue || rule.kind === "WEEKLY" || rule.kind === "BIWEEKLY") return todoRepeatRule(ruleText);
  const [, month, day] = dueDate.split("-").map(Number);
  return rule.kind === "MONTHLY"
    ? `MONTHLY:${day}`
    : `YEARLY:${String(month).padStart(2, "0")}-${String(day).padStart(2, "0")}`;
}

function normalizeBook(book) {
  if (!book) return null;
  const title = text(book.title);
  // 제목이 없으면 목록에서 무엇인지 알 수 없어 놓을 자리가 없다.
  if (!title) return null;
  const totalPages = Math.max(0, positiveInt(book.totalPages));
  const currentPage = Math.max(0, positiveInt(book.currentPage));
  return {
    id: positiveInt(book.id),
    syncId: syncId(book.syncId),
    updatedAt: integer(book.updatedAt, integer(book.createdAt, nowMs())),
    title,
    author: text(book.author),
    totalPages,
    // 전체 쪽수를 넘는 진도는 있을 수 없다. 화면에서 100%를 넘겨 그린다.
    currentPage: totalPages > 0 ? Math.min(currentPage, totalPages) : currentPage,
    status: normalizeEnum(book.status, bookStatuses, "READING"),
    note: text(book.note),
    // 독후감은 긴 글이라 다듬지 않는다. 앞뒤 공백까지 사용자가 적은 그대로 둔다.
    review: typeof book.review === "string" ? book.review : "",
    // 시작·완독 시각은 없을 수 있다. 0으로 바꾸면 1970년에 읽은 책이 된다.
    startedAt: nullableInteger(book.startedAt),
    finishedAt: nullableInteger(book.finishedAt),
    createdAt: integer(book.createdAt, nowMs()),
  };
}

/**
 * AI가 써 준 성장 피드백 한 편.
 *
 * 서버는 글을 만들어 내지 않고 받아 두기만 한다. 알맹이가 하나도 없는 것은 화면에 놓아도
 * 빈 카드만 보이므로 버린다.
 */
/**
 * 오늘 기분 한 줄.
 *
 * 날짜나 기분이 없으면 버린다. 어느 날의 무엇인지 알 수 없어 그래프에 놓을 수 없다.
 * 기분 값은 검사하지 않는다. 선택지는 앱과 웹이 정하고, 서버는 그대로 실어 나른다.
 */
/**
 * 어느 날 어느 책을 어디까지 읽었는지.
 *
 * 날짜가 없으면 버린다. 어느 날 읽은 것인지 모르면 걸음에도 그래프에도 놓을 수 없다.
 * 쪽수는 검사하지 않는다 — 전체 쪽수를 모르는 책도 있고, 되돌려 적는 일도 있다.
 */
function normalizeBookReadingLog(log) {
  if (!log) return null;
  const readDate = text(log.readDate);
  if (!readDate) return null;
  return {
    id: positiveInt(log.id),
    syncId: syncId(log.syncId),
    updatedAt: integer(log.updatedAt, integer(log.createdAt, nowMs())),
    bookId: positiveInt(log.bookId),
    bookSyncId: text(log.bookSyncId),
    bookTitle: text(log.bookTitle),
    readDate,
    startPage: Math.max(0, positiveInt(log.startPage)),
    endPage: Math.max(0, positiveInt(log.endPage)),
    createdAt: integer(log.createdAt, nowMs()),
  };
}

/**
 * 어느 날 몇 걸음을 걸었는지(Health Connect에서 앱이 받아 적은 하루치).
 *
 * 날짜가 없으면 버린다. 어느 날인지 모르면 걸은 날로도 셀 수 없다.
 */
function normalizeStepCount(count) {
  if (!count) return null;
  const date = text(count.date);
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return null;
  return {
    id: positiveInt(count.id),
    syncId: syncId(count.syncId),
    updatedAt: integer(count.updatedAt, integer(count.createdAt, nowMs())),
    date,
    steps: positiveInt(count.steps),
    createdAt: integer(count.createdAt, nowMs()),
  };
}

/**
 * 걷기 한 번. 다 걸은 것만 받는다 — 앱도 걷는 중인 길은 보내지 않는다.
 *
 * 지나온 길은 polyline 글자(ASCII 63~126)만 받는다. 아니면 길만 비우고 거리·시간은 남긴다.
 */
function normalizeWalk(walk) {
  if (!walk) return null;
  const startedAt = integer(walk.startedAt, 0);
  const endedAt = integer(walk.endedAt, 0);
  if (startedAt <= 0 || endedAt < startedAt) return null;
  const path = typeof walk.path === "string" ? walk.path : "";
  return {
    id: positiveInt(walk.id),
    syncId: syncId(walk.syncId),
    updatedAt: integer(walk.updatedAt, integer(walk.createdAt, nowMs())),
    startedAt,
    endedAt,
    distanceMeters: positiveInt(walk.distanceMeters),
    steps: positiveInt(walk.steps),
    path: path.length <= maxWalkPathLength && /^[\x3f-\x7e]*$/.test(path) ? path : "",
    createdAt: integer(walk.createdAt, nowMs()),
  };
}

/**
 * 목표에 들인 시간 한 번(사용자가 정함, 2026-11-08). 어느 목표의 것인지 모르거나 들인 시간이 없으면 버린다.
 */
function normalizeGoalTimeLog(log) {
  if (!log) return null;
  const goalSyncId = text(log.goalSyncId);
  const minutes = integer(log.minutes, 0);
  if (!goalSyncId || minutes < 1 || minutes > maxGoalTimeMinutes) return null;
  const createdAt = integer(log.createdAt, nowMs());
  return {
    id: positiveInt(log.id),
    syncId: syncId(log.syncId),
    updatedAt: integer(log.updatedAt, createdAt),
    goalSyncId,
    minutes,
    note: (typeof log.note === "string" ? log.note : "").slice(0, maxGoalTimeNoteLength),
    loggedAt: integer(log.loggedAt, 0) > 0 ? integer(log.loggedAt, 0) : createdAt,
    createdAt,
  };
}

/**
 * 두 기록을 잇는 줄 하나(사용자가 정함, 2026-11-12). 모르는 종류이거나, 어느 기록인지 모르는 끝이 있거나, 제 자신을
 * 이은 줄은 버린다(앱 `AppDataJson.toRecordLinks`와 같게).
 */
function normalizeRecordLink(link) {
  if (!link) return null;
  const fromKind = text(link.fromKind);
  const toKind = text(link.toKind);
  const fromSyncId = text(link.fromSyncId);
  const toSyncId = text(link.toSyncId);
  if (!recordKinds.has(fromKind) || !recordKinds.has(toKind)) return null;
  if (!fromSyncId || !toSyncId) return null;
  if (fromKind === toKind && fromSyncId === toSyncId) return null;
  const createdAt = integer(link.createdAt, nowMs());
  return {
    id: positiveInt(link.id),
    syncId: syncId(link.syncId),
    updatedAt: integer(link.updatedAt, createdAt),
    fromKind,
    fromSyncId,
    toKind,
    toSyncId,
    createdAt,
  };
}

/**
 * 공부 노트의 핵심 카드 한 장(사용자가 정함, 2026-12-11). 어느 노트의 것인지 모르거나 물음이 없으면 버린다
 * (앱 `AppDataJson.toStudyCards`와 같게).
 */
function normalizeStudyCard(card) {
  if (!card) return null;
  const noteSyncId = text(card.noteSyncId);
  const question = text(card.question).slice(0, maxStudyCardQuestionLength);
  if (!noteSyncId || !question) return null;
  const createdAt = integer(card.createdAt, nowMs());
  const dueDate = text(card.dueDate);
  return {
    id: positiveInt(card.id),
    syncId: syncId(card.syncId),
    updatedAt: integer(card.updatedAt, createdAt),
    noteSyncId,
    question,
    answer: (typeof card.answer === "string" ? card.answer : "").slice(0, maxStudyCardAnswerLength),
    box: Math.min(maxStudyCardBox, Math.max(0, integer(card.box, 0))),
    dueDate: /^\d{4}-\d{2}-\d{2}$/.test(dueDate) ? dueDate : "",
    reviewCount: Math.max(0, integer(card.reviewCount, 0)),
    lastReviewedAt: Math.max(0, integer(card.lastReviewedAt, 0)),
    createdAt,
  };
}

function normalizeMoodLog(log) {
  if (!log) return null;
  const entryDate = text(log.entryDate);
  const mood = text(log.mood);
  if (!entryDate || !mood) return null;
  return {
    id: positiveInt(log.id),
    syncId: syncId(log.syncId),
    updatedAt: integer(log.updatedAt, integer(log.createdAt, nowMs())),
    entryDate,
    mood,
    createdAt: integer(log.createdAt, nowMs()),
  };
}

function normalizeGrowthReport(report) {
  if (!report) return null;
  const normalized = {
    id: positiveInt(report.id),
    syncId: syncId(report.syncId),
    updatedAt: integer(report.updatedAt, integer(report.createdAt, nowMs())),
    period: normalizeEnum(report.period, reportPeriods, "MANUAL"),
    periodStart: text(report.periodStart),
    periodEnd: text(report.periodEnd),
    model: text(report.model),
    strengths: stringList(report.strengths),
    improvements: stringList(report.improvements),
    suggestedQuote: text(report.suggestedQuote),
    suggestedQuoteAuthor: text(report.suggestedQuoteAuthor),
    suggestedRoutines: stringList(report.suggestedRoutines),
    guide: text(report.guide),
    createdAt: integer(report.createdAt, nowMs()),
  };
  const hasContent =
    normalized.strengths.length > 0 ||
    normalized.improvements.length > 0 ||
    normalized.suggestedRoutines.length > 0 ||
    normalized.suggestedQuote ||
    normalized.guide;
  return hasContent ? normalized : null;
}

function normalizeDeletion(deletion) {
  if (!deletion) return null;
  const id = text(deletion.syncId);
  const entityType = normalizeEnum(deletion.entityType, deletionEntityTypes, null);
  if (!id || !entityType) return null;
  return {
    syncId: id,
    entityType,
    deletedAt: integer(deletion.deletedAt, nowMs()),
  };
}

/** 앱과 같은 규칙으로 식별자를 채운다. 없으면 새로 만든다. */
function syncId(value) {
  const given = text(value);
  return given || randomUUID();
}

function requireItem(db, itemId) {
  const item = db.items.find((candidate) => candidate.id === itemId);
  if (!item) throw new HttpError(404, "항목을 찾을 수 없습니다.");
  return item;
}

function requireRoutine(db, routineId) {
  const routine = db.routines.find((candidate) => candidate.id === routineId);
  if (!routine) throw new HttpError(404, "루틴을 찾을 수 없습니다.");
  return routine;
}

function upsert(items, item) {
  const index = items.findIndex((candidate) => candidate.id === item.id);
  if (index >= 0) {
    items[index] = item;
  } else {
    items.push(item);
  }
}

function deleteByIds(items, ids) {
  const idSet = new Set(ids);
  const before = items.length;
  const kept = items.filter((item) => !idSet.has(item.id));
  items.length = 0;
  items.push(...kept);
  return { deleted: before - items.length };
}

/**
 * 지우면서 삭제 표식을 함께 남깁니다.
 *
 * 표식이 없으면 웹에서 지워도 기기에는 그 레코드가 그대로 있어서, 다음 병합에 서버로 다시
 * 올라옵니다. 사용자가 보기에는 지웠는데 잠시 뒤 되살아나는 셈입니다.
 */
function deleteWithTombstone(db, collection, ids, entityType) {
  const idSet = new Set(ids);
  const removed = collection.filter((record) => idSet.has(record.id));
  const result = deleteByIds(collection, ids);
  const deletedAt = nowMs();
  for (const record of removed) {
    if (!record.syncId) continue;
    db.deletions = db.deletions.filter((entry) => entry.syncId !== record.syncId);
    db.deletions.push({ syncId: record.syncId, entityType, deletedAt });
  }
  return result;
}

function nextId(items) {
  return items.reduce((max, item) => Math.max(max, Number(item.id) || 0), 0) + 1;
}

function sortDesc(items, key) {
  return [...items].sort((a, b) => Number(b[key] || 0) - Number(a[key] || 0));
}

function nowMs() {
  return Date.now();
}

/** 오늘 날짜(`yyyy-MM-dd`). 기기와 같은 자리 시각을 씁니다. */
function todayDate() {
  const now = new Date();
  const month = String(now.getMonth() + 1).padStart(2, "0");
  const day = String(now.getDate()).padStart(2, "0");
  return `${now.getFullYear()}-${month}-${day}`;
}

function todayRange() {
  const start = new Date();
  start.setHours(0, 0, 0, 0);
  const end = new Date(start);
  end.setDate(end.getDate() + 1);
  return [start.getTime(), end.getTime() - 1];
}

function text(value) {
  return String(value || "").trim();
}

function stringList(value) {
  return Array.isArray(value) ? value.map(text).filter(Boolean) : [];
}

/**
 * 일기 물음의 답. [stringList]와 달리 빈칸을 버리지 않는다.
 *
 * 답은 물음과 자리를 맞춰 둔 목록이라, 가운데 빈칸을 버리면 뒤의 답이 다른 물음의 답이 된다.
 * 뒤쪽 빈칸만 떼어 낸다. 앱 DiaryAnswers.normalize와 같은 규칙이어야 지문이 어긋나지 않는다.
 */
function normalizeAnswers(value) {
  if (!Array.isArray(value)) return [];
  const answers = value.map(text);
  while (answers.length && !answers[answers.length - 1]) answers.pop();
  return answers;
}

function integer(value, fallback) {
  const parsed = Number(value);
  return Number.isFinite(parsed) ? Math.trunc(parsed) : fallback;
}

function nullableInteger(value) {
  if (value === null || value === undefined) return null;
  const parsed = Number(value);
  return Number.isFinite(parsed) ? Math.trunc(parsed) : null;
}

function positiveInt(value) {
  return Math.max(0, integer(value, 0));
}

function normalizeEnum(value, allowed, fallback) {
  const normalized = text(value).toUpperCase();
  return allowed.has(normalized) ? normalized : fallback;
}

function parseIds(value) {
  return String(value || "")
    .split(",")
    .map((part) => Number(part.trim()))
    .filter((id) => Number.isFinite(id) && id > 0);
}

async function readJson(request, optional = false) {
  const declared = Number(request.headers["content-length"]);
  if (Number.isFinite(declared) && declared > jsonMaxBytes) throw tooLargeJson();
  const chunks = [];
  let size = 0;
  for await (const chunk of request) {
    size += chunk.length;
    // 다 받고 나서 재면 그때는 이미 메모리를 다 쓴 뒤입니다(첨부와 같은 까닭).
    if (size > jsonMaxBytes) throw tooLargeJson();
    chunks.push(chunk);
  }
  const textBody = Buffer.concat(chunks).toString("utf8");
  if (!textBody.trim()) return optional ? {} : {};
  try {
    const parsed = JSON.parse(textBody);
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
      throw new Error("JSON 객체가 필요합니다.");
    }
    return parsed;
  } catch (error) {
    throw new HttpError(400, error.message || "JSON 형식이 올바르지 않습니다.");
  }
}

function tooLargeJson() {
  return new HttpError(413, `요청이 너무 큽니다. ${Math.floor(jsonMaxBytes / 1024 / 1024)}MB까지 됩니다.`);
}

function sendJson(response, statusCode, payload) {
  const body = JSON.stringify(payload, null, 2);
  response.writeHead(statusCode, {
    "Content-Type": "application/json; charset=utf-8",
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, POST, PUT, DELETE, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Authorization, X-API-Key",
  });
  response.end(body);
}

function sendNoContent(response) {
  response.writeHead(204, {
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, POST, PUT, DELETE, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Authorization, X-API-Key",
  });
  response.end();
}

/**
 * 화면(정적 파일)에 붙이는 보안 머리(보안 점검, 2026-12-16).
 *
 * 웹은 접속 키를 브라우저(localStorage)에 둡니다. 기록 속 글이 스크립트로 바뀌어 돌면 그 키가 나가므로, 이 서버의
 * 스크립트 파일 말고는 돌지 않게 합니다(CSP). 화면은 `style=` 속성을 많이 써서 인라인 스타일은 허락하고, 첨부는
 * 받아서 `blob:` 주소로 붙이므로 그것도 허락합니다. 바깥에서 불러오는 것은 하나도 없습니다. 다른 사이트가 이 화면을
 * 틀 안에 넣어 누르게 하는 것(클릭재킹)도 막습니다.
 */
const staticSecurityHeaders = {
  "Content-Security-Policy": [
    "default-src 'self'",
    "script-src 'self'",
    "style-src 'self' 'unsafe-inline'",
    "img-src 'self' blob: data:",
    "media-src 'self' blob:",
    "connect-src 'self'",
    "object-src 'none'",
    "base-uri 'none'",
    "form-action 'self'",
    "frame-ancestors 'none'",
  ].join("; "),
  "X-Frame-Options": "DENY",
  "X-Content-Type-Options": "nosniff",
  "Referrer-Policy": "no-referrer",
};

async function serveStatic(request, response, pathname) {
  const root = config.webRoot;
  const relative = pathname === "/" ? "index.html" : pathname.replace(/^\/+/, "");
  const target = resolve(root, normalize(relative));
  // 구분자까지 봅니다. 그냥 앞부분만 보면 `web2/`처럼 이름이 이어지는 옆 폴더도 안으로 칩니다.
  if (target !== root && !target.startsWith(root + sep)) {
    sendJson(response, 403, { error: "허용되지 않은 경로입니다." });
    return;
  }
  let filePath = target;
  let fileStat = await stat(filePath).catch(() => null);
  if (fileStat?.isDirectory()) {
    filePath = join(filePath, "index.html");
    fileStat = await stat(filePath).catch(() => null);
  }
  if (!fileStat) {
    // 설치 파일 자리에서는 없는 것을 없다고 말합니다. 화면 주소처럼 index.html을 내주면 앱이 그것을 설치 파일로
    // 받아 해시가 다르다는 엉뚱한 말을 합니다.
    if (relative.startsWith("update/")) {
      sendJson(response, 404, { error: "게시된 설치 파일이 없습니다." });
      return;
    }
    filePath = join(root, "index.html");
    fileStat = await stat(filePath).catch(() => null);
    if (!fileStat) {
      sendJson(response, 404, { error: "화면 파일이 없습니다." });
      return;
    }
  }
  sendFile(request, response, filePath, fileStat, { headers: staticSecurityHeaders });
}

/**
 * 파일 하나를 내줍니다. 크기·ETag를 붙이고 이어 받기(`Range`)를 받습니다.
 *
 * 앱은 설치 파일을 안드로이드 DownloadManager로 받습니다. 받는 중에 연결이 끊기면 DownloadManager는 받은 데까지의
 * `Range`와 처음 받은 ETag(`If-Match`)로 이어 받는데, 둘이 없으면 이어 받지 못하고 실패로 끝나 처음부터 다시 받아야
 * 합니다. 크기가 없으면 알림의 진행 막대도 비어 있습니다. ETag는 크기와 고친 시각으로 짓습니다 — 게시는 새 이름으로
 * 올리므로 같은 이름의 파일이 바뀌는 일이 거의 없고, 바뀌었으면 412로 이어 받기를 막아 두 파일이 섞이지 않게 합니다.
 *
 * 첨부(`/api/attachments/…`)도 이 길로 내줍니다 — 형식은 확장자 표가 아니라 첨부의 것(`options.contentType`)이고,
 * 캐시·nosniff 같은 머리를 `options.headers`로 더합니다. HEAD에는 몸을 보내지 않습니다.
 */
function sendFile(request, response, filePath, fileStat, options = {}) {
  const size = fileStat.size;
  const etag = `"${size.toString(16)}-${Math.floor(fileStat.mtimeMs).toString(16)}"`;
  const headers = {
    ...(options.headers || {}),
    "Content-Type": options.contentType || contentType(filePath),
    "Accept-Ranges": "bytes",
    ETag: etag,
    "Last-Modified": fileStat.mtime.toUTCString(),
  };
  const headOnly = request.method === "HEAD";
  const ifMatch = request.headers["if-match"];
  if (ifMatch && ifMatch.trim() !== "*" && !ifMatch.split(",").map((value) => value.trim()).includes(etag)) {
    response.writeHead(412, headers);
    response.end();
    return;
  }
  // If-Range가 지금 파일을 가리키지 않으면 조각이 아니라 통째로 줍니다(RFC 9110).
  const ifRange = request.headers["if-range"];
  const range = ifRange && ifRange.trim() !== etag ? null : byteRange(request.headers.range, size);
  if (range === "unsatisfiable") {
    response.writeHead(416, { ...headers, "Content-Range": `bytes */${size}` });
    response.end();
    return;
  }
  if (range) {
    response.writeHead(206, {
      ...headers,
      "Content-Range": `bytes ${range.start}-${range.end}/${size}`,
      "Content-Length": range.end - range.start + 1,
    });
    if (headOnly) response.end();
    else createReadStream(filePath, { start: range.start, end: range.end }).pipe(response);
    return;
  }
  response.writeHead(200, { ...headers, "Content-Length": size });
  if (headOnly) response.end();
  else createReadStream(filePath).pipe(response);
}

/**
 * `bytes=시작-` · `bytes=시작-끝` · `bytes=-끝에서 몇` 하나만 읽습니다.
 *
 * 여러 조각을 한 번에 달라는 꼴은 DownloadManager도 브라우저의 이어 받기도 쓰지 않습니다. 모르는 꼴은 무시하고
 * 통째로 줍니다(RFC 9110이 허락합니다). 파일 끝을 넘는 시작은 416입니다.
 */
function byteRange(header, size) {
  if (!header) return null;
  const match = /^bytes=(\d*)-(\d*)$/.exec(String(header).trim());
  if (!match || (match[1] === "" && match[2] === "")) return null;
  let start;
  let end;
  if (match[1] === "") {
    const suffix = Number(match[2]);
    if (suffix === 0) return "unsatisfiable";
    start = Math.max(0, size - suffix);
    end = size - 1;
  } else {
    start = Number(match[1]);
    end = match[2] === "" ? size - 1 : Math.min(Number(match[2]), size - 1);
  }
  if (start >= size || start > end) return "unsatisfiable";
  return { start, end };
}

function contentType(filePath) {
  return (
    {
      ".html": "text/html; charset=utf-8",
      ".css": "text/css; charset=utf-8",
      ".js": "text/javascript; charset=utf-8",
      ".mjs": "text/javascript; charset=utf-8",
      ".svg": "image/svg+xml",
      ".json": "application/json; charset=utf-8",
      ".apk": "application/vnd.android.package-archive",
    }[extname(filePath).toLowerCase()] || "application/octet-stream"
  );
}

function isAuthorized(request, pathname) {
  if (!config.apiKey || pathname === "/api/health") return true;
  const bearer = String(request.headers.authorization || "");
  return (
    sameSecret(request.headers["x-api-key"], config.apiKey) ||
    (bearer.startsWith("Bearer ") && sameSecret(bearer.slice("Bearer ".length), config.apiKey))
  );
}

/**
 * 열쇠를 견줍니다. `===`는 처음 다른 글자에서 멈춰, 걸린 시간으로 열쇠를 한 글자씩 알아낼 틈을 줍니다(보안 점검,
 * 2026-12-16). 해시끼리 견주면 길이가 같아져 길이도 새지 않습니다.
 */
function sameSecret(given, expected) {
  if (typeof given !== "string" || !given) return false;
  const digest = (value) => createHash("sha256").update(value, "utf8").digest();
  return timingSafeEqual(digest(given), digest(expected));
}

function parseArgs(args) {
  const parsed = {
    host: process.env.APP_GOOD_WORDS_HOST || "127.0.0.1",
    port: Number(process.env.APP_GOOD_WORDS_PORT || 8765),
    dbPath: process.env.APP_GOOD_WORDS_DB || defaultDbPath,
    apiKey: process.env.APP_GOOD_WORDS_API_KEY || "",
    // AI 열쇠는 인자로 받지 않습니다. 명령줄은 ps로 남에게 보이고 셸 기록에도 남습니다.
    openAiKey: process.env.OPENAI_API_KEY || "",
    anthropicKey: process.env.ANTHROPIC_API_KEY || "",
    seed: false,
  };
  for (let index = 0; index < args.length; index += 1) {
    const arg = args[index];
    if (arg === "--host") parsed.host = args[++index];
    else if (arg === "--port") parsed.port = Number(args[++index]);
    else if (arg === "--db") parsed.dbPath = args[++index];
    else if (arg === "--api-key") parsed.apiKey = args[++index];
    else if (arg === "--attachments") parsed.attachmentsDir = args[++index];
    else if (arg === "--web-root") parsed.webRoot = args[++index];
    else if (arg === "--seed") parsed.seed = true;
  }
  if (!["127.0.0.1", "::1", "localhost"].includes(parsed.host)) {
    throw new Error("HTTP 서버는 루프백 주소에서만 실행할 수 있습니다. 외부 기기는 HTTPS 프록시로 연결해 주세요.");
  }
  parsed.dbPath = resolve(parsed.dbPath);
  // 첨부는 DB JSON 밖에 둡니다. 안에 넣으면 스냅샷을 주고받을 때마다 사진과 영상이 통째로 오갑니다.
  parsed.attachmentsDir = resolve(parsed.attachmentsDir || join(dirname(parsed.dbPath), "attachments"));
  // 화면과 설치 파일(`update/`)을 내주는 자리. 시험은 따로 만든 폴더를 줍니다 — 이 PC에 게시해 둔 설치 파일을 건드리지
  // 않으려는 것입니다(게시 스크립트의 --web-root와 같은 뜻).
  parsed.webRoot = resolve(parsed.webRoot || process.env.APP_GOOD_WORDS_WEB_ROOT || defaultWebRoot);
  return parsed;
}

class HttpError extends Error {
  constructor(statusCode, message) {
    super(message);
    this.statusCode = statusCode;
  }
}

process.on("unhandledRejection", (error) => {
  if (error instanceof HttpError) {
    console.error(`${error.statusCode}: ${error.message}`);
  } else {
    console.error(error);
  }
});
