import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { test } from "node:test";
import vm from "node:vm";

const here = dirname(fileURLToPath(import.meta.url));

/** 기분 화면의 실제 렌더링으로 날짜 묶음·시각·읽기 전용을 함께 봅니다. */
async function renderMoods(logs) {
  const source = await readFile(join(here, "../web/app.js"), "utf8");
  const app = { innerHTML: "" };
  const context = vm.createContext({ app, state: { snapshot: { moodLogs: logs } }, empty: value => value });
  vm.runInContext(source.slice(source.indexOf("const moodOptions ="), source.indexOf("const app =")), context);
  vm.runInContext(source.slice(source.indexOf("function escapeHtml("), source.indexOf("function attr(")), context);
  vm.runInContext(source.slice(source.indexOf("function renderMoods("), source.indexOf("function renderGrowth(")), context);
  context.renderMoods();
  return { html: app.innerHTML, days: context.moodDays(logs), time: context.moodTime };
}

test("기분은 날짜별로 묶고 하루 안은 수정 시각 순으로 읽기만 한다", async () => {
  const at = (time) => new Date(`2026-10-29T${time}:00`).getTime();
  const first = { syncId: "first", entryDate: "2026-10-29", mood: "GOOD", createdAt: at("09:00"), updatedAt: at("09:00") };
  const old = { ...first, syncId: "old", mood: "TIRED", updatedAt: at("18:30") };
  const yesterday = { ...first, syncId: "yesterday", entryDate: "2026-10-28" };
  const { html, days, time } = await renderMoods([old, yesterday, first]);

  assert.match(html, /기분 2일/);
  assert.equal((html.match(/<h3>2026-10-29<\/h3>/g) || []).length, 1);
  assert.ok(html.indexOf("2026-10-29") < html.indexOf("2026-10-28"));
  assert.ok(html.indexOf("09:00") < html.indexOf("18:30"));
  assert.match(html, /🙂 좋음/);
  assert.match(html, /😪 지침/);
  assert.equal(time(old), "18:30");
  assert.equal(days[0][1].length, 2);
  assert.doesNotMatch(html, /<button|<input|<form/);
});

test("같은 시각의 기분 차례도 앱과 같고 알 수 없는 값은 HTML로 실행되지 않는다", async () => {
  const first = { syncId: "a", entryDate: "2026-10-29", mood: "<script>bad</script>", createdAt: 1_000, updatedAt: 2_000 };
  const last = { ...first, syncId: "z", mood: "GOOD" };
  const { html, days } = await renderMoods([last, first]);
  assert.equal(days[0][1][0].syncId, "a");
  assert.equal(days[0][1][1].syncId, "z");
  assert.match(html, /&lt;script&gt;bad&lt;\/script&gt;/);
  assert.doesNotMatch(html, /<script>/);
  assert.match((await renderMoods([])).html, /아직 찍어 둔 기분이 없습니다/);
});

/**
 * 웹의 루틴 셈을 떼어 와 그대로 돌려 봅니다.
 *
 * 앱 `RoutineStatsCalculator`(와 그 시험 `RoutineStatsTest`)와 **같은 규칙**이어야 합니다.
 * 한쪽만 고치면 같은 기록을 두고 폰과 웹이 다른 날수를 말하게 됩니다.
 */
async function loadRoutineStats() {
  const source = await readFile(join(here, "../web/app.js"), "utf8");
  const start = source.indexOf("/** 요일 이름.");
  const end = source.indexOf("function routineCard(");
  assert.ok(start >= 0 && end > start, "루틴 셈 토막을 찾지 못했습니다.");
  const context = vm.createContext({});
  vm.runInContext(source.slice(start, end), context);
  return {
    routineStatsOf: context.routineStatsOf,
    routineScheduleLabel: context.routineScheduleLabel,
    // const 선언은 컨텍스트 객체에 올라오지 않아 안에서 꺼냅니다.
    weekdayLabels: vm.runInContext("weekdayLabels", context),
  };
}

/** 2026-10-16은 금요일입니다. */
const today = "2026-10-16";

function checksOn(...days) {
  return days.map(([iso, hour = 9]) => ({ checkedAt: new Date(`${iso}T${String(hour).padStart(2, "0")}:00:00`).getTime() }));
}

test("하루에 세 번 눌러도 하루로 센다", async () => {
  const { routineStatsOf } = await loadRoutineStats();
  const stats = routineStatsOf(checksOn(["2026-10-16", 7], ["2026-10-16", 13], ["2026-10-16", 21]), today);

  assert.equal(stats.totalChecks, 3);
  assert.equal(stats.doneDays, 1);
  assert.equal(stats.currentStreakDays, 1);
});

test("오늘이 아직 비어 있어도 어제까지 이어졌으면 이어 온 것으로 본다", async () => {
  const { routineStatsOf } = await loadRoutineStats();
  const stats = routineStatsOf(checksOn(["2026-10-14"], ["2026-10-15"]), today);

  assert.equal(stats.currentStreakDays, 2);
});

test("하루가 통째로 비면 끊긴다", async () => {
  const { routineStatsOf } = await loadRoutineStats();
  const stats = routineStatsOf(checksOn(["2026-10-13"], ["2026-10-14"]), today);

  assert.equal(stats.currentStreakDays, 0);
  assert.equal(stats.doneDays, 2);
});

test("으뜸 요일은 유일할 때만 말한다", async () => {
  const { routineStatsOf, weekdayLabels } = await loadRoutineStats();

  // 10월 5일·12일이 월요일, 6일이 화요일입니다.
  const named = routineStatsOf(checksOn(["2026-10-05"], ["2026-10-12"], ["2026-10-06"]), today);
  assert.equal(weekdayLabels[named.topWeekday], "월");

  // 월·화가 나란히 둘이면 그중 하나를 집어 말할 수 없습니다.
  const tied = routineStatsOf(
    checksOn(["2026-10-05"], ["2026-10-12"], ["2026-10-06"], ["2026-10-13"]),
    today,
  );
  assert.equal(tied.topWeekday, null);
});

test("요일을 고른 루틴은 하는 날만 이어 센다", async () => {
  const { routineStatsOf } = await loadRoutineStats();
  // 10월 12일 월·14일 수·16일(오늘) 금. 앱 RoutineStatsTest와 같은 날짜입니다.
  const monWedFri = [1, 3, 5];

  // 화·목을 건너뛰어도 끊기지 않습니다(사용자가 정함, 2026-11-17). 날마다 세면 늘 1입니다.
  assert.equal(routineStatsOf(checksOn(["2026-10-12"], ["2026-10-14"], ["2026-10-16"]), today, monWedFri).currentStreakDays, 3);
  assert.equal(routineStatsOf(checksOn(["2026-10-12"], ["2026-10-14"], ["2026-10-16"]), today).currentStreakDays, 1);
  // 오늘(금)이 아직이면 앞의 하는 날(수)까지로 셉니다.
  assert.equal(routineStatsOf(checksOn(["2026-10-12"], ["2026-10-14"]), today, monWedFri).currentStreakDays, 2);
  // 쉬는 날(화)에 한 것은 날수에 넣지 않습니다.
  assert.equal(routineStatsOf(checksOn(["2026-10-12"], ["2026-10-13"], ["2026-10-14"]), today, monWedFri).currentStreakDays, 2);
  // 하는 날(수)이 비면 끊깁니다.
  assert.equal(routineStatsOf(checksOn(["2026-10-12"]), today, monWedFri).currentStreakDays, 0);
});

test("카드에는 고른 요일과 시각만 적는다", async () => {
  const { routineScheduleLabel } = await loadRoutineStats();

  assert.equal(routineScheduleLabel({ weekdays: [1, 3, 5], time: "19:00" }), "월·수·금 · 19:00");
  assert.equal(routineScheduleLabel({ weekdays: [1, 2, 3, 4, 5], time: "" }), "평일");
  assert.equal(routineScheduleLabel({ weekdays: [6, 7] }), "주말");
  // 월요일부터 늘어놓습니다(사용자가 정함, 2026-11-19 — 앱 요일 알약과 같은 차례). 받은 차례가 섞여 있어도 같습니다.
  assert.equal(routineScheduleLabel({ weekdays: [1, 7] }), "월·일");
  assert.equal(routineScheduleLabel({ weekdays: [7, 2] }), "화·일");
  assert.equal(routineScheduleLabel({ weekdays: [1, 2, 3, 4, 5, 6, 7], time: "07:00" }), "07:00");
  // 매일·상시(요일이 생기기 전의 루틴 포함)는 아무것도 적지 않습니다.
  assert.equal(routineScheduleLabel({ title: "옛 루틴" }), "");
});

test("한 번뿐인 요일은 으뜸이라 부르지 않는다", async () => {
  const { routineStatsOf } = await loadRoutineStats();
  const stats = routineStatsOf(checksOn(["2026-10-12"]), today);

  assert.equal(stats.topWeekday, null);
  assert.equal(stats.doneDays, 1);
});

test("기록이 하나도 없으면 아무것도 지어내지 않는다", async () => {
  const { routineStatsOf } = await loadRoutineStats();
  const stats = routineStatsOf([], today);

  assert.equal(stats.totalChecks, 0);
  assert.equal(stats.doneDays, 0);
  assert.equal(stats.currentStreakDays, 0);
  assert.equal(stats.topWeekday, null);
});

/**
 * 카드에 실제로 붙는지까지 봅니다.
 *
 * 셈이 맞아도 틀을 잘못 쓰면 화면에는 아무것도 안 뜹니다. 틀이 쓰는 몇 가지 도우미만
 * 바깥에서 끼워 넣고 `routineCard`를 그대로 불러 봅니다.
 */
async function loadRoutineCard() {
  const source = await readFile(join(here, "../web/app.js"), "utf8");
  const start = source.indexOf("/** 요일 이름.");
  const end = source.indexOf("function memoCard(");
  assert.ok(start >= 0 && end > start, "루틴 카드 토막을 찾지 못했습니다.");
  const context = vm.createContext({
    escapeHtml: (value) => String(value ?? ""),
    attr: (value) => String(value ?? ""),
    memoCard: () => "",
    isToday: () => false,
    // 이 토막 밖에 있는 도우미입니다. `web/app.js`의 것과 같은 규칙으로 끼워 넣습니다.
    todayIso: () => {
      const now = new Date();
      const month = String(now.getMonth() + 1).padStart(2, "0");
      const day = String(now.getDate()).padStart(2, "0");
      return `${now.getFullYear()}-${month}-${day}`;
    },
  });
  vm.runInContext(source.slice(start, end), context);
  return context.routineCard;
}

test("루틴 카드에 연속 날수와 으뜸 요일이 붙는다", async () => {
  const routineCard = await loadRoutineCard();
  // 오늘을 끼지 않고도 보여야 합니다 — 오늘이 비었다고 어제까지의 날수를 숨기지 않습니다.
  const today = new Date();
  const dayBefore = (back) => {
    const date = new Date(today);
    date.setDate(date.getDate() - back);
    date.setHours(9, 0, 0, 0);
    return { checkedAt: date.getTime() };
  };
  const checks = [dayBefore(1), dayBefore(2), dayBefore(3), dayBefore(8), dayBefore(15)];

  const html = routineCard({ id: 1, title: "아침 산책" }, new Map([[1, checks]]), new Map(), 0, 1, todayView());

  assert.match(html, /3일 연속/);
  assert.match(html, /실천한 날 5일/);
  assert.match(html, /전체 5회/);
  // 1·8·15일 전은 같은 요일입니다. 셋이면 으뜸이 유일합니다.
  assert.match(html, /요일에 많이/);
});

/** 루틴 카드가 그리는 날 — 오늘(요일 줄의 기본). */
function todayView() {
  const now = new Date();
  const date = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}`;
  return { all: false, date, label: "오늘", spoken: "오늘", future: false };
}

/** 책 화면 전체를 그려, 날짜별 줄뿐 아니라 카드의 읽은 날·완료 표시도 함께 봅니다. */
async function renderBooks(book, logs) {
  const source = await readFile(join(here, "../web/app.js"), "utf8");
  const app = { innerHTML: "" };
  const context = vm.createContext({
    app,
    state: { snapshot: { books: [book], items: [], bookReadingLogs: logs } },
    findById: (items, id) => items.find((item) => item.id === id),
    todayIso: () => "2026-10-30",
    empty: value => value,
    // 독후감 칸의 이어 두기·후보 칩이 화면을 찾습니다. 시험에는 화면이 없습니다.
    document: { querySelector: () => null },
    localStorage: { getItem: () => null },
  });
  vm.runInContext(source.slice(source.indexOf("function escapeHtml("), source.indexOf("function renderMoods(")), context);
  const start = source.indexOf("function renderBooks(");
  const end = source.indexOf("function renderHistory(");
  assert.ok(start >= 0 && end > start, "책 화면 토막을 찾지 못했습니다.");
  vm.runInContext(source.slice(start, end), context);
  context.renderBooks();
  return app.innerHTML;
}

const finishedBook = { id: 1, syncId: "book", title: "다 읽은 책", status: "FINISHED", totalPages: 0, currentPage: 0 };
const readingDay = { bookSyncId: "book", readDate: "2026-10-30", startPage: 0, endPage: 0, updatedAt: 1_000 };

test("쪽수 없는 완료는 책 카드와 날짜별 보기에 읽은 날로 표시한다", async () => {
  const html = await renderBooks(finishedBook, [readingDay]);
  assert.match(html, /다 읽음 · 쪽수 모름/);
  assert.match(html, /읽은 날 1일/);
  assert.match(html, /<strong>오늘<\/strong>/);
  assert.match(html, /읽은 날로 남겼습니다/);
  assert.doesNotMatch(html, /0쪽|0%|하루 평균|앞으로 돌아갔습니다/);
  assert.match(html, /data-action="toggle-book-finished"[\s\S]*?다시 읽는 중/);
});

test("책 메모는 쌓인 줄을 살리고 HTML로 실행되지 않는다", async () => {
  // 앱에서 진도를 적을 때 남긴 말이 메모 끝에 한 줄씩 붙습니다. 줄을 살리지 않으면 한 문단으로 뭉칩니다.
  const note = "11월 5일 · 96쪽 — 초반은 느리다\n11월 8일 · 120쪽 — <b>좋다</b>";
  const html = await renderBooks({ ...finishedBook, note }, [readingDay]);
  assert.match(html, /<p style="white-space:pre-wrap;[^"]*">11월 5일 · 96쪽 — 초반은 느리다\n11월 8일 · 120쪽 — &lt;b&gt;좋다&lt;\/b&gt;<\/p>/);
});

test("마지막 쪽에서 완료한 날은 진도 되돌림으로 보이지 않는다", async () => {
  const html = await renderBooks(
    { ...finishedBook, totalPages: 200, currentPage: 200 },
    [{ ...readingDay, startPage: 200, endPage: 200 }],
  );
  assert.match(html, /200쪽 \(100%\)/);
  assert.match(html, /읽은 날 1일/);
  assert.match(html, /읽은 날로 남겼습니다/);
  assert.doesNotMatch(html, /앞으로 돌아갔습니다|200 → 200|하루 평균/);
});

test("쪽수가 없는 날도 하루로 세고 같은 날짜의 사본은 겹쳐 세지 않는다", async () => {
  const html = await renderBooks(finishedBook, [
    { ...readingDay, endPage: 30 },
    { ...readingDay, updatedAt: 2_000 },
    { ...readingDay, readDate: "2026-10-29" },
  ]);
  assert.match(html, /읽은 날 2일/);
  assert.match(html, /<strong>어제<\/strong>/);
  assert.equal((html.match(/읽은 날로 남겼습니다/g) || []).length, 2);
  assert.doesNotMatch(html, /30쪽|0쪽|하루 평균/);
});

test("진도를 올리거나 되돌려 적은 날짜의 기존 설명은 지킨다", async () => {
  const html = await renderBooks(
    { ...finishedBook, totalPages: 200, currentPage: 150, status: "READING" },
    [
      { ...readingDay, readDate: "2026-10-29", startPage: 50, endPage: 200 },
      { ...readingDay, startPage: 200, endPage: 150 },
    ],
  );
  assert.match(html, /50 → 200쪽 · 150쪽 읽음/);
  assert.match(html, /200 → 150쪽 · 앞으로 돌아갔습니다/);
  assert.match(html, /읽은 날 2일 · 하루 평균 75쪽/);
});

/** 걷기 화면의 실제 렌더링. 지도 타일 없이 길의 모양만, 숫자는 앱과 같은 꼴로 그리는지 봅니다. */
async function renderWalks(stepCounts, walks) {
  const source = await readFile(join(here, "../web/app.js"), "utf8");
  const app = { innerHTML: "" };
  const context = vm.createContext({ app, state: { snapshot: { stepCounts, walks } }, empty: value => value });
  vm.runInContext(source.slice(source.indexOf("function escapeHtml("), source.indexOf("function attr(")), context);
  vm.runInContext(source.slice(source.indexOf("function renderWalks("), source.indexOf("function renderMoods(")), context);
  context.renderWalks();
  return { html: app.innerHTML, decode: context.decodePolyline, days: context.walkDays };
}

test("걷기는 날짜별로 걸음 수와 길의 모양을 보이고 바깥 지도를 부르지 않는다", async () => {
  const startedAt = new Date("2026-11-07T18:40:00").getTime();
  const walk = {
    syncId: "w1", startedAt, endedAt: startedAt + 32 * 60_000, distanceMeters: 2_100, steps: 2_900,
    // 앱 WalkPath.encode와 같은 글자(시청 → 광화문 쪽).
    path: "sehdFok_fWwy@nF",
  };
  const { html } = await renderWalks(
    [
      { date: "2026-11-07", steps: 6_240 },
      { date: "2026-11-07", steps: 300 },
      { date: "2026-11-05", steps: 3_100 },
    ],
    [walk],
  );

  assert.match(html, /걷기 2일/);
  assert.ok(html.indexOf("2026-11-07") < html.indexOf("2026-11-05"));
  assert.match(html, /6,240걸음/, "같은 날이 둘이면 큰 쪽입니다(앱 Walking.stepsByDate).");
  assert.doesNotMatch(html, /300걸음/);
  assert.match(html, /18:40–19:12 · 2\.1km · 32분 · 2,900걸음/);
  assert.match(html, /<svg class="walkSketch"/);
  assert.match(html, /<polyline points="[\d., ]+"/);
  assert.doesNotMatch(html, /openstreetmap|tile\.|<img/, "브라우저가 바깥 지도 서버에 이 서버 주소를 흘리면 안 됩니다.");
  assert.doesNotMatch(html, /<button|<input|<form/);
});

test("웹의 길 풀이는 구글 polyline과 같고 깨진 길에서는 멈춘다", async () => {
  const { decode, html } = await renderWalks([], []);
  // vm 안에서 만든 배열은 이쪽 배열과 원형이 달라 그대로는 엄격 비교가 안 됩니다. 값만 견줍니다.
  const plain = (value) => JSON.parse(JSON.stringify(value));
  assert.deepEqual(plain(decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@")), [[38.5, -120.2], [40.7, -120.95], [43.252, -126.453]]);
  assert.deepEqual(plain(decode(" !!")), []);
  assert.match(html, /아직 걷기 기록이 없습니다/);
});

/** 목표 탭을 그려, 목표에 들인 시간이 앱과 같은 셈으로 보이는지 봅니다. */
async function renderGoals(snapshot) {
  const source = await readFile(join(here, "../web/app.js"), "utf8");
  const app = { innerHTML: "" };
  const context = vm.createContext({
    app,
    state: { snapshot: { items: [], routines: [], contentMemos: [], goalTimeLogs: [], ...snapshot }, editingContentId: null },
    findById: (items, id) => items.find((item) => item.id === id),
    goalTypes: ["VISION", "GOAL", "ROLE_MODEL"],
    formatDate: (timestamp) => new Date(timestamp).toISOString().slice(5, 10),
    todayIso: () => "2026-11-08",
    empty: (value) => value,
  });
  vm.runInContext(source.slice(source.indexOf("function escapeHtml("), source.indexOf("function attr(")), context);
  // 종류 이름은 실제 app.js의 것을 씁니다. 시험에서 따로 지어 넣으면 app.js에 없는 이름을 불러도 통과합니다
  // (예전에 목표 탭이 없는 typeLabel을 불러 브라우저에서 그려지지 않았습니다).
  vm.runInContext(source.slice(source.indexOf("function labelForType("), source.indexOf("function labelForEvent(")), context);
  context.attr = context.escapeHtml;
  const start = source.indexOf("function formatMinutes(");
  const end = source.indexOf("function renderPrinciples(");
  assert.ok(start >= 0 && end > start, "목표 화면 토막을 찾지 못했습니다.");
  vm.runInContext(source.slice(start, end), context);
  context.renderGoals();
  return app.innerHTML;
}

test("목표에 들인 시간은 누적과 최근 4주로 보이고, 적은 글은 HTML로 실행되지 않는다", async () => {
  const goal = { id: 1, syncId: "goal-1", type: "GOAL", title: "하프 마라톤 완주", body: "", createdAt: 1 };
  const vision = { id: 2, syncId: "vision-1", type: "VISION", title: "아침을 지배하는 사람", body: "", createdAt: 2 };
  const at = (day) => new Date(`${day}T09:00:00`).getTime();
  const html = await renderGoals({
    items: [goal, vision],
    goalTimeLogs: [
      { syncId: "a", goalSyncId: "goal-1", minutes: 90, note: "5km 템포런", loggedAt: at("2026-11-08") },
      { syncId: "b", goalSyncId: "goal-1", minutes: 45, note: "<b>스트레칭</b>", loggedAt: at("2026-11-01") },
      // 4주보다 오래된 것은 누적에만 듭니다.
      { syncId: "c", goalSyncId: "goal-1", minutes: 60, note: "", loggedAt: at("2026-09-20") },
      // 목표가 아닌 칸에는 시간이 붙지 않습니다.
      { syncId: "d", goalSyncId: "vision-1", minutes: 30, note: "", loggedAt: at("2026-11-08") },
    ],
  });
  assert.match(html, /누적 3시간 15분 · 최근 4주 2시간 15분/);
  assert.match(html, /1시간 30분 — 5km 템포런/);
  assert.match(html, /45분 — &lt;b&gt;스트레칭&lt;\/b&gt;/);
  assert.doesNotMatch(html, /<b>스트레칭/);
  assert.equal((html.match(/쓴 시간/g) || []).length, 1, "이상향에는 쓴 시간이 없어야 합니다.");
});

/** 행복 탭을 그려, 이은 줄·이름이 나온 순간이 앱과 같은 규칙으로 보이는지 봅니다. */
async function renderHappy(snapshot) {
  const source = await readFile(join(here, "../web/app.js"), "utf8");
  const app = { innerHTML: "" };
  const context = vm.createContext({
    app,
    state: { snapshot: { items: [], recordLinks: [], ...snapshot } },
    likeCategories: ["음식", "음악", "장소", "사람", "활동", "물건", "작품"],
    pad2: (value) => String(value).padStart(2, "0"),
    attachmentMedia: (uri) => `<img data-uri="${uri}">`,
    hydrateAttachments: () => {},
    empty: (value) => value,
  });
  vm.runInContext(source.slice(source.indexOf("function escapeHtml("), source.indexOf("function attr(")), context);
  const start = source.indexOf("function renderHappy(");
  const end = source.indexOf("function renderPrinciples(");
  assert.ok(start >= 0 && end > start, "행복 화면 토막을 찾지 못했습니다.");
  vm.runInContext(source.slice(start, end), context);
  context.renderHappy();
  return { html: app.innerHTML, context };
}

test("행복 탭은 이은 좋아하는 것을 순간 옆에, 이어 두었거나 이름이 나온 순간 수를 좋아하는 것 옆에 보인다", async () => {
  const at = (day) => new Date(`${day}T20:00:00`).getTime();
  const moment = { id: 1, syncId: "m-1", type: "HAPPY_MOMENT", title: "퇴근길 노을", body: "퇴근길 노을이 너무 예뻤다", createdAt: at("2026-11-11") };
  // 이어 두지 않았지만 글에 이름(띄어쓰기는 상관없이)이 나온 순간.
  const named = { id: 2, syncId: "m-2", type: "HAPPY_MOMENT", title: "주말", body: "한강에서 노 을 보며 <b>산책</b>", createdAt: at("2026-11-09") };
  const sunset = { id: 3, syncId: "l-1", type: "LIKE", title: "노을", body: "하루가 끝나는 색", category: "장소", createdAt: 1 };
  const coffee = { id: 4, syncId: "l-2", type: "LIKE", title: "커피", body: "", category: "", createdAt: 2 };
  const { html, context } = await renderHappy({
    items: [moment, named, sunset, coffee],
    // 줄에는 방향이 없습니다 — 좋아하는 것에서 순간으로 이어도 같습니다.
    recordLinks: [{ syncId: "x", fromKind: "CONTENT_ITEM", fromSyncId: "l-1", toKind: "CONTENT_ITEM", toSyncId: "m-1" }],
  });

  assert.match(html, /행복한 순간 2개/);
  assert.ok(html.indexOf("2026-11-11") < html.indexOf("2026-11-09"), "최근 날이 먼저여야 합니다.");
  assert.match(html, /♡ 노을/);
  assert.match(html, /<strong>노을<\/strong> — 하루가 끝나는 색 <span class="muted">· 행복한 순간 2개<\/span>/);
  // 있었던 순간이 없으면 아무 숫자도 말하지 않습니다(못 한 것을 세지 않습니다).
  assert.match(html, /<strong>커피<\/strong><\/li>/);
  assert.ok(html.indexOf("장소") < html.indexOf("갈래 없음"), "갈래 없음은 맨 뒤여야 합니다.");
  assert.match(html, /&lt;b&gt;산책&lt;\/b&gt;/);
  assert.doesNotMatch(html, /<b>산책/);
  // 한 글자 이름은 아무 글에나 걸려 보지 않습니다(앱 Mentions.MIN_NAME_LENGTH).
  assert.equal(context.mentions("책을 읽었다", "책"), false);
  assert.equal(context.mentions("아이유 노래", "아이유노래"), true);
});

/** 보관함 카드를 그대로 그려, 붙여 둔 사진이 앱과 같은 첨부 규칙으로 보이는지 봅니다. */
async function renderContentCard(item) {
  const source = await readFile(join(here, "../web/app.js"), "utf8");
  const context = vm.createContext({
    state: { snapshot: { contentMemos: [] } },
    personalTypes: ["MEMO"],
    readingTypes: ["QUOTE", "LINK", "VIDEO"],
    todaySummary: () => ({ confirmedIds: new Set() }),
    labelForType: (type) => type,
    contentMemoCard: () => "",
  });
  vm.runInContext(source.slice(source.indexOf("const attachmentScheme ="), source.indexOf("/**\n * 받아 둔 첨부의 blob 주소.")), context);
  vm.runInContext(source.slice(source.indexOf("function escapeHtml("), source.indexOf("/**\n * 톡 찍어 둔 기분.")), context);
  vm.runInContext(source.slice(source.indexOf("function attachmentMedia("), source.indexOf("function diaryCard(")), context);
  const rotationLine = source.indexOf("const rotationLabels =");
  vm.runInContext(source.slice(rotationLine, source.indexOf("\n", rotationLine)), context);
  const start = source.indexOf("function contentCard(");
  const end = source.indexOf("function contentMemoCard(");
  assert.ok(start >= 0 && end > start, "보관함 카드 토막을 찾지 못했습니다.");
  vm.runInContext(source.slice(start, end), context);
  return context.contentCard(item);
}

test("메모 카드는 붙여 둔 사진을 서버에서 받아 보이고, 기기 안 파일은 그렇다고 적는다", async () => {
  const photo = `appgoodwords://attachment/${"a".repeat(64)}.jpg`;
  const html = await renderContentCard({
    id: 1, type: "MEMO", title: "사진 메모", body: "", tags: [],
    imageUris: [photo, "content://media/external/images/media/7"],
  });
  // 주소는 비워 두고 표식만 답니다 — 접속 키를 실어 받는 것은 hydrateAttachments입니다.
  assert.match(html, new RegExp(`<img data-attachment="${"a".repeat(64)}\\.jpg"`));
  assert.doesNotMatch(html, /<img[^>]* src=/);
  assert.match(html, /기기 안 파일/);
  // 사진이 없으면 사진 칸도 없습니다.
  const plain = await renderContentCard({ id: 2, type: "QUOTE", title: "글귀", body: "본문", tags: [] });
  assert.doesNotMatch(plain, /attachmentGrid/);
});

test("앱에서 빈도를 바꾼 글귀는 웹 카드에 그 이름이 붙고, 보통이면 아무것도 붙지 않는다", async () => {
  // 앱의 더 자주·덜 자주·그만 보기(사용자가 정함, 2026-12-09). 웹에서는 보기만 합니다.
  const stopped = await renderContentCard({ id: 3, type: "QUOTE", title: "글귀", body: "본문", tags: [], rotation: "OFF" });
  assert.match(stopped, /<span class="chip">그만 보기<\/span>/);
  const normal = await renderContentCard({ id: 4, type: "QUOTE", title: "글귀", body: "본문", tags: [], rotation: "NORMAL" });
  assert.doesNotMatch(normal, /그만 보기|더 자주|덜 자주/);
  // 메모처럼 돌아오지 않는 기록에는 붙이지 않습니다.
  const memo = await renderContentCard({ id: 5, type: "MEMO", title: "메모", body: "본문", tags: [], imageUris: [], rotation: "OFF" });
  assert.doesNotMatch(memo, /그만 보기/);
});

async function renderTodoCard(todo, today) {
  const source = await readFile(join(here, "../web/app.js"), "utf8");
  const context = vm.createContext({ formatDate: (value) => String(value) });
  vm.runInContext(source.slice(source.indexOf("const attachmentScheme ="), source.indexOf("/**\n * 받아 둔 첨부의 blob 주소.")), context);
  vm.runInContext(source.slice(source.indexOf("function escapeHtml("), source.indexOf("/**\n * 톡 찍어 둔 기분.")), context);
  vm.runInContext(source.slice(source.indexOf("function attachmentMedia("), source.indexOf("function diaryCard(")), context);
  // 할 일 카드 함수와 반복 이름 함수만 떼어 옵니다(맨 앞 칸의 닫는 괄호까지).
  for (const name of ["function todoCard(", "function todoRepeatLabel("]) {
    const start = source.indexOf(name);
    const end = source.indexOf("\n}\n", start) + 3;
    assert.ok(start >= 0 && end > start, `${name} 토막을 찾지 못했습니다.`);
    vm.runInContext(source.slice(start, end), context);
  }
  return context.todoCard(todo, today);
}

test("반복하는 할 일은 카드에 반복 이름을 보이고, 이름은 앱과 같은 꼴을 읽는다", async () => {
  const monthly = await renderTodoCard(
    { id: 5, title: "월세 내기", note: "", dueDate: "2026-11-25", imageUris: [], repeatRule: "MONTHLY:25" },
    "2026-11-19",
  );
  assert.match(monthly, /↻ 매달 25일/);
  // 2026-11-19는 목요일입니다. 매주·2주마다의 요일은 날짜에서 따옵니다.
  const weekly = await renderTodoCard(
    { id: 6, title: "분리수거", note: "", dueDate: "2026-11-19", imageUris: [], repeatRule: "BIWEEKLY" },
    "2026-11-19",
  );
  assert.match(weekly, /↻ 2주마다 목요일/);
  const yearly = await renderTodoCard(
    { id: 7, title: "기념일", note: "", dueDate: "2027-02-28", imageUris: [], repeatRule: "YEARLY:02-29" },
    "2026-11-19",
  );
  assert.match(yearly, /↻ 매년 2월 29일/);
  // 옛 서버가 준 할 일(칸 없음)과 읽을 수 없는 꼴은 반복 칩이 없습니다.
  for (const repeatRule of [undefined, "", "DAILY", "MONTHLY:40"]) {
    const html = await renderTodoCard({ id: 8, title: "물 사기", note: "", dueDate: "2026-11-19", repeatRule }, "2026-11-19");
    assert.doesNotMatch(html, /↻/);
  }
});

test("할 일 카드는 붙여 둔 사진을 서버에서 받아 보이고, 사진이 없으면 사진 칸도 없다", async () => {
  const photo = `appgoodwords://attachment/${"b".repeat(64)}.jpg`;
  const html = await renderTodoCard(
    { id: 3, title: "반품하기", note: "", dueDate: "2026-11-16", imageUris: [photo, "content://media/external/images/media/9"] },
    "2026-11-15",
  );
  // 주소는 비워 두고 표식만 답니다 — 접속 키를 실어 받는 것은 hydrateAttachments입니다.
  assert.match(html, new RegExp(`<img data-attachment="${"b".repeat(64)}\\.jpg"`));
  assert.doesNotMatch(html, /<img[^>]* src=/);
  assert.match(html, /기기 안 파일/);
  // 웹은 보기만 합니다. 옛 서버가 준 할 일(사진 칸 없음)도 그대로 그립니다.
  const plain = await renderTodoCard({ id: 4, title: "물 사기", note: "", dueDate: "2026-11-15" }, "2026-11-15");
  assert.doesNotMatch(plain, /attachmentGrid/);
});

/** 루틴 탭의 요일 줄과 그날 카드(앱 1.25.2 `RoutineDays` — 오늘을 가운데 둔 이레). */
async function loadRoutineDays(routineState = {}) {
  const source = await readFile(join(here, "../web/app.js"), "utf8");
  const start = source.indexOf("/** 요일 이름.");
  const end = source.indexOf("function memoCard(");
  const context = vm.createContext({
    escapeHtml: (value) => String(value ?? "").replaceAll("<", "&lt;"),
    attr: (value) => String(value ?? ""),
    memoCard: () => "",
    state: { routineRowOffset: 0, routineDay: "", ...routineState },
    todayIso: () => "2026-12-07",
  });
  vm.runInContext(source.slice(start, end), context);
  return context;
}

test("요일 줄은 오늘 앞 사흘·오늘·뒤 사흘이고 ‹로 이레씩 앞으로, 이름은 앱과 같은 꼴이다", async () => {
  const days = await loadRoutineDays();
  assert.equal(days.routineRowStart("2026-12-07", 0), "2026-12-04");
  assert.equal(days.routineRowStart("2026-12-07", -1), "2026-11-27");
  assert.equal(days.routineRowLabel("2026-12-04", "2026-12-07"), "오늘 앞뒤 · 12월 4일 ~ 10일");
  assert.equal(days.routineRowLabel("2026-11-27", "2026-12-07"), "1주 전 · 11월 27일 ~ 12월 3일");
  // 해를 넘기면 끝날에도 해를, 오늘과 다른 해면 첫날에도 해를 붙입니다.
  assert.equal(days.routineRowLabel("2026-12-28", "2027-01-01"), "오늘 앞뒤 · 2026년 12월 28일 ~ 2027년 1월 3일");
  assert.equal(days.routineDayLabel("2026-12-07"), "7일(월)");

  const view = days.routineDayView("2026-12-07");
  assert.equal(view.date, "2026-12-07");
  assert.equal(view.spoken, "오늘");
  const row = days.routineDayRow("2026-12-07", view);
  assert.deepEqual([...row.matchAll(/data-date="(\d{4}-\d{2}-\d{2})"/g)].map((m) => m[1]),
    ["2026-12-04", "2026-12-05", "2026-12-06", "2026-12-07", "2026-12-08", "2026-12-09", "2026-12-10"]);
  // 오늘 가운데 줄보다 뒤로는 가지 않습니다.
  assert.match(row, /data-action="routine-row-next"[^>]*disabled/);

  // 이레 앞 줄로 넘기면 같은 요일의 날을 가리킵니다.
  const back = await loadRoutineDays({ routineRowOffset: -1, routineDay: "2026-11-30" });
  assert.equal(back.routineDayView("2026-12-07").date, "2026-11-30");
  assert.doesNotMatch(back.routineDayRow("2026-12-07", back.routineDayView("2026-12-07")), /routine-row-next"[^>]*disabled/);
  const all = await loadRoutineDays({ routineDay: "ALL" });
  assert.equal(all.routineDayView("2026-12-07").all, true);
});

test("루틴 카드는 고른 날의 회수와 그날 +1·−1을, 오늘 뒤 날은 0회에 적기를 막는다", async () => {
  const days = await loadRoutineDays();
  const at = (iso, hour) => new Date(`${iso}T${String(hour).padStart(2, "0")}:00:00`).getTime();
  const checks = [
    { id: 11, checkedAt: at("2026-12-05", 9) },
    { id: 12, checkedAt: at("2026-12-05", 21) },
    // 지난주 같은 요일 — 오늘 뒤 날(12-08 화)에 비치면 안 됩니다.
    { id: 13, checkedAt: at("2026-12-01", 9) },
  ];
  const byRoutine = new Map([[1, checks]]);
  const past = days.routineCard({ id: 1, title: "산책" }, byRoutine, new Map(), 0, 1,
    { all: false, date: "2026-12-05", spoken: "5일(토)", label: "5일(토)", future: false });
  assert.match(past, /5일\(토\) 2회/);
  assert.match(past, /data-action="check-routine" data-id="1" data-date="2026-12-05"/);
  // −1은 그날 마지막 체크를 거둡니다.
  assert.match(past, /data-action="uncheck-routine" data-id="12"/);
  assert.match(past, /name="date" value="2026-12-05"/);

  const future = days.routineCard({ id: 1, title: "산책" }, byRoutine, new Map(), 0, 1,
    { all: false, date: "2026-12-08", spoken: "8일(화)", label: "8일(화)", future: true });
  assert.match(future, /8일\(화\) 0회/);
  assert.match(future, /data-action="check-routine"[^>]*disabled/);
  assert.match(future, /data-action="uncheck-routine"[^>]*disabled/);
  assert.match(future, /<button type="submit" disabled>/);
});

/** 홈의 어제와 오늘(앱 1.25.0 `DayComparisons`·1.27.0 `DayCompareDetails`). */
async function loadCompare(snapshot, today = "2026-12-07") {
  const source = await readFile(join(here, "../web/app.js"), "utf8");
  const context = vm.createContext({
    state: { snapshot: { routineChecks: [], exposureEvents: [], todos: [], diaries: [], bookReadingLogs: [], stepCounts: [], walks: [], moodLogs: [], ...snapshot }, compareOpen: true },
    todayIso: () => today,
  });
  vm.runInContext(source.slice(source.indexOf("const moodOptions ="), source.indexOf("const app =")), context);
  vm.runInContext(source.slice(source.indexOf("function escapeHtml("), source.indexOf("function attr(")), context);
  vm.runInContext(source.slice(source.indexOf("function findOption("), source.indexOf("function renderBooks(")), context);
  vm.runInContext(source.slice(source.indexOf("function isoOfDate("), source.indexOf("function routineDays(")), context);
  vm.runInContext(source.slice(source.indexOf("function walkLocalDate("), source.indexOf("function walkCard(")), context);
  vm.runInContext(source.slice(source.indexOf("function formatWalkDistance("), source.indexOf("function formatWalkDuration(")), context);
  vm.runInContext(source.slice(source.indexOf("function moodDays("), source.indexOf("function moodCard(")), context);
  vm.runInContext(source.slice(source.indexOf("const comparedKinds ="), source.indexOf("function renderLibrary(")), context);
  return context;
}

test("어제보다 띠는 오늘이 많거나 같은 것만 짚고, 두 칸은 두 날을 나란히 둔다", async () => {
  const at = (iso, hour) => new Date(`${iso}T${String(hour).padStart(2, "0")}:00:00`).getTime();
  const compare = await loadCompare({
    routineChecks: [
      { routineTitle: "산책", checkedAt: at("2026-12-06", 8) },
      { routineTitle: "산책", checkedAt: at("2026-12-07", 8) },
      { routineTitle: "산책", checkedAt: at("2026-12-07", 20) },
    ],
    exposureEvents: [
      { eventType: "CONFIRMED", contentTitle: "글귀 하나", occurredAt: at("2026-12-06", 9) },
      { eventType: "CONFIRMED", contentTitle: "글귀 둘", occurredAt: at("2026-12-06", 10) },
      { eventType: "CONFIRMED", contentTitle: "글귀 셋", occurredAt: at("2026-12-07", 9) },
      { eventType: "SHOWN", contentTitle: "본 것", occurredAt: at("2026-12-07", 9) },
    ],
    todos: [{ title: "장보기", doneAt: at("2026-12-07", 11), dueDate: "2026-12-01" }],
    stepCounts: [{ date: "2026-12-06", steps: 5000 }, { date: "2026-12-07", steps: 6240 }, { date: "2026-12-07", steps: 100 }],
    moodLogs: [{ syncId: "m", entryDate: "2026-12-07", mood: "GOOD", createdAt: at("2026-12-07", 9), updatedAt: at("2026-12-07", 9) }],
  });
  const today = compare.dayDigestOf("2026-12-07");
  const yesterday = compare.dayDigestOf("2026-12-06");
  assert.equal(today.counts.routine, 2);
  assert.equal(today.counts.quote, 1, "읽음(확인)만 셉니다.");
  assert.equal(today.counts.todo, 1, "할 일은 마감일이 아니라 끝낸 날로 셉니다.");
  assert.equal(today.counts.steps, 6240, "같은 날 걸음 수가 둘이면 큰 쪽입니다.");
  // 글귀는 어제보다 적어 띠에서 빠집니다. 루틴 +1 · 할 일 +1 · 걸음 +1,240 — 셋까지만.
  assert.equal(compare.compareStripText(compare.compareRows(today, yesterday)), "루틴 +1 · 할 일 +1 · 걸음 +1,240");

  const cards = JSON.parse(JSON.stringify(compare.compareCards(today, yesterday)));
  assert.deepEqual(cards.map((card) => card.label), ["루틴", "글귀", "기분", "걸음", "할 일"]);
  assert.equal(cards[0].summary, "어제 1번 · 오늘 2번");
  assert.equal(cards[0].gain, "+1");
  assert.deepEqual(cards[0].today.lines[0], { lead: "✓", text: "산책", trail: "×2" });
  assert.equal(cards[1].gain, "", "적은 날에는 빛을 주지 않습니다.");
  assert.equal(cards[2].summary, "견주지 않고 나란히");
  assert.equal(cards[2].gain, "");
  assert.equal(cards[3].today.headline, "6,240걸음");

  const html = compare.dayCompareSection();
  assert.match(html, /어제보다/);
  assert.match(html, /compareCard gained/);
});

test("어제보다 띠는 앞선 것이 없으면 어제처럼 오늘도, 오늘 한 것이 없으면 나란히 봅니다, 둘 다 비면 두지 않는다", async () => {
  const at = (iso, hour) => new Date(`${iso}T${String(hour).padStart(2, "0")}:00:00`).getTime();
  const shared = await loadCompare({
    routineChecks: [
      { routineTitle: "산책", checkedAt: at("2026-12-06", 8) },
      { routineTitle: "산책", checkedAt: at("2026-12-06", 9) },
      { routineTitle: "산책", checkedAt: at("2026-12-07", 8) },
    ],
  });
  assert.equal(shared.compareStripText(shared.compareRows(shared.dayDigestOf("2026-12-07"), shared.dayDigestOf("2026-12-06"))), "어제처럼 오늘도 루틴");
  const start = await loadCompare({ routineChecks: [{ routineTitle: "산책", checkedAt: at("2026-12-06", 8) }] });
  assert.equal(start.compareStripText(start.compareRows(start.dayDigestOf("2026-12-07"), start.dayDigestOf("2026-12-06"))), "어제 하루와 나란히 봅니다");
  const none = await loadCompare({});
  assert.equal(none.dayCompareSection(), "");
});

/** 독후감 글귀 후보(앱 1.28.0 `ReviewQuotes.candidates`). */
test("독후감의 따옴표 문장과 > 줄을 쓴 차례로 한 번씩, 쪽은 가까운 진도 머리 줄에서 뽑는다", async () => {
  const source = await readFile(join(here, "../web/app.js"), "utf8");
  const context = vm.createContext({});
  const start = source.indexOf("/** 앱 `ReviewQuotes`의 진도 머리 줄");
  const end = source.indexOf("/** 독후감 위 후보 칩.");
  assert.ok(start >= 0 && end > start, "후보 토막을 찾지 못했습니다.");
  vm.runInContext(source.slice(start, end), context);
  const review = [
    "처음 든 생각 “짧다”",
    "",
    "12월 1일 · 40쪽",
    "책은 “행복은 매일의 습관이다.” 라고 말한다.",
    "> 천천히 가도 멈추지 않으면 된다",
    "",
    "12월 3일",
    "다시 \"행복은 매일의  습관이다.\" 가 떠올랐다. 「작은 것이 쌓여 큰 것이 된다」",
  ].join("\n");
  const candidates = JSON.parse(JSON.stringify(context.reviewQuoteCandidates(review)));
  assert.deepEqual(candidates, [
    { text: "행복은 매일의 습관이다.", page: 40 },
    { text: "천천히 가도 멈추지 않으면 된다", page: 40 },
    // 쪽이 없는 머리 줄 아래는 쪽을 모릅니다(창이 지금 진도를 넣습니다).
    { text: "작은 것이 쌓여 큰 것이 된다", page: null },
  ]);
  assert.equal(context.normalizedQuote("“행복은  매일의 습관이다.”"), "행복은 매일의 습관이다.");
});

test("아이디어에는 오늘 확인이 없고 임시저장소 글에는 독후감에 추가가 있다", async () => {
  const idea = await renderContentCard({ id: 3, type: "IDEA", title: "아이디어", body: "본문", tags: [] });
  assert.doesNotMatch(idea, /data-action="confirm"/);
  const quote = await renderContentCard({ id: 4, type: "QUOTE", title: "글귀", body: "본문", tags: [] });
  assert.match(quote, /data-action="confirm"/);
  const inbox = await renderContentCard({ id: 5, type: "INBOX", title: "임시", body: "본문", tags: [] });
  assert.match(inbox, /data-action="inbox-review" data-id="5"/);
  assert.doesNotMatch(quote, /inbox-review/);
});

test("책 카드의 연결된 글귀는 그 책 syncId로만 모아 쪽 차례로 펼친다", async () => {
  const source = await readFile(join(here, "../web/app.js"), "utf8");
  const items = [
    { id: 1, type: "QUOTE", bookSyncId: "book", body: "뒤쪽", bookPage: 90, createdAt: 1 },
    { id: 2, type: "QUOTE", bookSyncId: "book", body: "앞쪽", bookPage: 12, createdAt: 2 },
    { id: 3, type: "QUOTE", bookSyncId: "other", title: "다 읽은 책", body: "같은 제목 다른 책", createdAt: 3 },
  ];
  const app = { innerHTML: "" };
  const context = vm.createContext({
    app,
    state: { snapshot: { books: [finishedBook], items, bookReadingLogs: [] }, openQuotesBookId: 1 },
    findById: (list, id) => list.find((item) => item.id === id),
    todayIso: () => "2026-10-30",
    empty: (value) => value,
    labelForType: (type) => type,
    document: { querySelector: () => null },
    localStorage: { getItem: () => null },
  });
  vm.runInContext(source.slice(source.indexOf("function escapeHtml("), source.indexOf("function renderMoods(")), context);
  vm.runInContext(source.slice(source.indexOf("function renderBooks("), source.indexOf("function renderHistory(")), context);
  context.renderBooks();
  assert.match(app.innerHTML, /연결된 글귀 2개/);
  assert.ok(app.innerHTML.indexOf("앞쪽") < app.innerHTML.indexOf("뒤쪽"));
  assert.doesNotMatch(app.innerHTML, /같은 제목 다른 책/);
  assert.match(app.innerHTML, /data-action="edit-book-quote" data-id="2"/);
});

/** 지도 탭(기분 지도·관계도)의 셈과 그림을 떼어 와 돌립니다. 앱 `MoodMapTest`·`RecordConnectionsTest`와 같은 규칙이어야 합니다. */
async function loadMap(snapshot, extraState = {}) {
  const source = await readFile(join(here, "../web/app.js"), "utf8");
  const app = { innerHTML: "" };
  const localIso = (timestamp) => {
    const date = new Date(timestamp || 0);
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
  };
  const context = vm.createContext({
    app,
    state: { snapshot: { items: [], recordLinks: [], diaries: [], moodLogs: [], routines: [], routineChecks: [], todos: [], books: [],
      bookReadingLogs: [], stepCounts: [], walks: [], ...snapshot }, ...extraState },
    likeCategories: [],
    pad2: (value) => String(value).padStart(2, "0"),
    dayIso: localIso,
    labelForType: (type) => ({ HAPPY_MOMENT: "행복한 순간", LIKE: "좋아하는 것", QUOTE: "글귀" }[type] || type),
    diaryDisplayTitle: (diary) => diary.title || String(diary.body || "").slice(0, 30) || diary.entryDate,
    formatWalkDistance: (meters) => `${(meters / 1000).toFixed(1)}km`,
    empty: (value) => `<div class="empty">${value}</div>`,
  });
  vm.runInContext(source.slice(source.indexOf("const moodOptions ="), source.indexOf("const app =")), context);
  vm.runInContext(source.slice(source.indexOf("function escapeHtml("), source.indexOf("function attr(")), context);
  vm.runInContext(source.slice(source.indexOf("function attr("), source.indexOf("function attr(") + 400).split("\n}\n")[0] + "\n}\n", context);
  vm.runInContext(source.slice(source.indexOf("function walkDays("), source.indexOf("function walkClock(")), context);
  const start = source.indexOf("function linkedSyncIds(");
  const end = source.indexOf("function renderPrinciples(");
  assert.ok(start >= 0 && end > start, "지도 탭 토막을 찾지 못했습니다.");
  vm.runInContext(source.slice(start, end), context);
  return { app, context };
}

const plain = (value) => JSON.parse(JSON.stringify(value));
const mapAt = (day, hour = 9) => new Date(`${day}T${String(hour).padStart(2, "0")}:00:00`).getTime();
const mapLog = (day, mood) => ({ syncId: `mood-${day}-${mood}`, entryDate: day, mood, createdAt: mapAt(day), updatedAt: mapAt(day) });

test("기분 지도는 고른 기분의 날에 평소보다 자주·덜 한 것을 앱과 같은 수로 셈한다", async () => {
  const sad = ["2026-12-01", "2026-12-02", "2026-12-03"];
  const good = ["2026-12-04", "2026-12-05", "2026-12-06"];
  const { context } = await loadMap({
    moodLogs: [...sad.map((day) => mapLog(day, "SAD")), ...good.map((day) => mapLog(day, "GOOD"))],
    routineChecks: [
      ...sad.map((day) => ({ routineSyncId: "phone", routineTitle: "늦게까지 폰 정리", checkedAt: mapAt(day) })),
      ...good.map((day) => ({ routineSyncId: "walk", routineTitle: "아침 산책", checkedAt: mapAt(day) })),
    ],
  });
  const report = context.moodMapReport(context.moodMapDays(context.state.snapshot), "SAD");

  assert.equal(report.enoughDays, true);
  assert.deepEqual(plain([...report.dates]), ["2026-12-03", "2026-12-02", "2026-12-01"]);
  assert.equal(report.baseDayCount, 6);
  assert.deepEqual(plain(report.more.map((f) => [f.label, f.rate, f.baseRate])), [["늦게까지 폰 정리", 1, 0.5]]);
  assert.deepEqual(plain(report.less.map((f) => [f.label, f.days])), [["아침 산책", 0]]);
});

test("기분 지도: 날이 적으면 견주지 않고, 행복한 순간을 고르면 그날 순간의 좋아하는 것을 센다", async () => {
  const few = await loadMap({ moodLogs: [mapLog("2026-12-01", "ANGRY"), mapLog("2026-12-02", "ANGRY"), mapLog("2026-12-03", "GOOD")] });
  assert.equal(few.context.moodMapReport(few.context.moodMapDays(few.context.state.snapshot), "ANGRY").enoughDays, false);

  const moment = (syncId, day, body) => ({ syncId, type: "HAPPY_MOMENT", title: body, body, createdAt: mapAt(day, 12) });
  const { context, app } = await loadMap({
    items: [
      moment("m1", "2026-12-01", "카페에서 커피 한 잔"),
      moment("m2", "2026-12-02", "커피 마시며 책"),
      moment("m3", "2026-12-03", "그냥 좋았다"),
      { syncId: "coffee", type: "LIKE", title: "커피", body: "" },
      { syncId: "sea", type: "LIKE", title: "바다", body: "" },
    ],
    recordLinks: [{ syncId: "l1", fromKind: "CONTENT_ITEM", fromSyncId: "m3", toKind: "CONTENT_ITEM", toSyncId: "sea" }],
    moodLogs: ["04", "05", "06", "07", "08", "09"].map((d) => mapLog(`2026-12-${d}`, "NEUTRAL")),
    // 일기 글은 좋아하는 것을 찾으려 훑지 않습니다.
    diaries: [{ syncId: "d", entryDate: "2026-12-04", body: "커피를 마셨다", mood: "" }],
  }, { activeTab: "map", mapView: "mood", mapPick: "MOMENT" });
  const report = context.moodMapReport(context.moodMapDays(context.state.snapshot), "MOMENT");
  assert.equal(report.baseDayCount, 9);
  assert.deepEqual(plain(report.likes.map((like) => [like.name, like.days])), [["커피", 2], ["바다", 1]]);
  assert.ok(![...report.more, ...report.less].some((f) => f.key === "moment"));

  context.renderMap();
  assert.match(app.innerHTML, /♡ 행복한 순간을 남긴 날 · 3일/);
  assert.match(app.innerHTML, /data-action="map-pick" data-key="SAD">😢 슬픔 0/);
  assert.match(app.innerHTML, /♡ 커피 2일/);
  assert.doesNotMatch(app.innerHTML, /<input|<form|<textarea/);
});

test("관계도는 직접 이은 것과 이름이 나온 곳을 앱과 같은 규칙으로 잇고, 고른 기록의 이어진 기록을 보여 준다", async () => {
  const snapshot = {
    items: [
      { syncId: "like", type: "LIKE", title: "노을", body: "", createdAt: 3 },
      { syncId: "quote", type: "QUOTE", title: "<b>글귀</b>", body: "", createdAt: 1 },
    ],
    diaries: [{ syncId: "diary", entryDate: "2026-12-01", title: "퇴근길", body: "노을이 예뻤다", answers: [] }],
    routines: [{ syncId: "r", title: "독", createdAt: 2 }],
    recordLinks: [{ syncId: "l", fromKind: "CONTENT_ITEM", fromSyncId: "quote", toKind: "CONTENT_ITEM", toSyncId: "like" },
      // 지운 기록을 가리키는 줄은 보여 주지 않습니다.
      { syncId: "gone", fromKind: "DIARY", fromSyncId: "missing", toKind: "CONTENT_ITEM", toSyncId: "like" }],
  };
  const { context, app } = await loadMap(snapshot, { activeTab: "map", mapView: "graph", mapFocus: "CONTENT_ITEM:like" });
  const index = context.webRecordIndex(context.state.snapshot);
  const connections = context.webConnectionsOf(index, snapshot.recordLinks, "CONTENT_ITEM:like");
  assert.deepEqual(plain(connections.direct.map((r) => r.key)), ["CONTENT_ITEM:quote"]);
  assert.deepEqual(plain(connections.mentions.map((r) => r.key)), ["DIARY:diary"]);
  // 한 글자 이름("독")은 견주지 않습니다.
  assert.equal(context.webGraphEdges(index, snapshot.recordLinks).length, 2);

  context.renderMap();
  assert.match(app.innerHTML, /<svg class="recordGraph"/);
  assert.match(app.innerHTML, /좋아하는 것 · 노을 — 이어진 기록/);
  assert.match(app.innerHTML, /직접 이은 것/);
  assert.match(app.innerHTML, /이름이 나온 곳/);
  assert.match(app.innerHTML, /&lt;b&gt;글귀&lt;\/b&gt;/);
  assert.doesNotMatch(app.innerHTML, /<b>글귀/);
});

// 보안 점검(2026-12-16): 원문 주소는 http·https만 링크가 됩니다. `javascript:` 링크는 누르면 이 화면에서 스크립트가 돌아
// 브라우저에 둔 접속 키를 가져갈 수 있습니다.
test("원문 주소는 http·https만 링크로 걸고 나머지는 글자로 둔다", async () => {
  const source = await readFile(join(here, "../web/app.js"), "utf8");
  const context = vm.createContext({ URL });
  vm.runInContext(source.slice(source.indexOf("function escapeHtml("), source.indexOf("/**\n * 톡 찍어 둔 기분.")), context);
  const link = context.sourceLink;

  assert.match(link("https://example.com/a?b=1&c=2"), /^<a href="https:\/\/example.com\/a\?b=1&amp;c=2" target="_blank" rel="noopener noreferrer">/);
  assert.match(link("  http://example.com  "), /^<a href="http:\/\/example.com"/);
  for (const bad of ["javascript:alert(document.cookie)", " JavaScript:alert(1)", "data:text/html,<script>alert(1)</script>", "vbscript:x", "그냥 글자", "//evil.example"]) {
    const html = link(bad);
    assert.doesNotMatch(html, /<a /, bad);
    assert.doesNotMatch(html, /<script/, bad);
    assert.match(html, /^<span>/, bad);
  }
});

// 화면은 이 서버의 스크립트 파일만 돌게 막았습니다(CSP, 보안 점검 2026-12-16). HTML 안에 직접 적은 스크립트나
// onclick 같은 속성은 브라우저가 돌리지 않으므로, 새로 넣으면 그 기능이 조용히 죽습니다.
test("화면 HTML에는 직접 적은 스크립트와 on… 속성이 없다", async () => {
  for (const page of ["../web/index.html", "../web/update/index.html"]) {
    const html = await readFile(join(here, page), "utf8");
    for (const tag of html.match(/<script\b[^>]*>/g) || []) {
      assert.match(tag, /\ssrc="\/[^"]+"/, `${page}: ${tag}`);
    }
    assert.doesNotMatch(html, /<script\b[^>]*>\s*\S[\s\S]*?<\/script>/, page);
    assert.doesNotMatch(html, /\son[a-z]+\s*=/i, page);
  }
  const app = await readFile(join(here, "../web/app.js"), "utf8");
  assert.doesNotMatch(app, /\son(click|change|input|submit|load|error|mouse\w+|key\w+)\s*=\s*["'`]/i);
});
