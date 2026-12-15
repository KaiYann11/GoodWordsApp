const state = {
  activeTab: "home",
  /** 지도 탭에서 보는 것 — "mood"(기분 지도) 또는 "graph"(관계도). */
  mapView: "mood",
  /** 기분 지도에서 고른 것 — "MOMENT" 또는 기분 코드. */
  mapPick: "MOMENT",
  /** 관계도에서 고른 기록의 열쇠(`종류:syncId`). */
  mapFocus: null,
  snapshot: emptySnapshot(),
  editingContentId: null,
  editingRoutineId: null,
  editingDiaryId: null,
  editingTodoId: null,
  editingBookId: null,
  /** 글귀를 뽑는 중인 책. null이면 창이 닫혀 있습니다. */
  quotingBookId: null,
  /** 글귀 창에 미리 넣을 글과 쪽(독후감의 따옴표 후보를 눌렀을 때). */
  quoteDraft: null,
  /** 연결된 글귀 목록을 펼친 책. */
  openQuotesBookId: null,
  /** 독후감에 붙일 책을 고르는 중인 임시저장소 글. */
  reviewingInboxId: null,
  /** 편집 중인 일기의 첨부. 저장 전까지는 화면에만 있습니다. */
  diaryUris: { imageUris: [], videoUris: [], audioUris: [] },
  /**
   * 편집 중인 일기의 종류와 물음에 대한 답.
   *
   * 폼 전체를 다시 그리면 쓰던 글이 날아가서, 종류를 바꿀 때 물음 칸만 갈아 끼웁니다.
   * 그러려면 적어 둔 답을 화면 밖에도 들고 있어야 합니다.
   */
  diaryKind: "FREE",
  diaryAnswers: [],
  /** 홈의 어제와 오늘 칸을 펼쳤는지. 앱은 띠를 누르면 어제와 오늘 화면으로 갑니다. */
  compareOpen: false,
  /** 서버 탭에서 모델을 볼 AI 공급자. */
  aiProvider: "claude_cli",
  /**
   * 루틴 탭의 요일 줄. 줄은 오늘을 가운데 둔 이레이고(오늘 앞 사흘·오늘·뒤 사흘), [routineRowOffset]주씩 앞으로 넘깁니다.
   * [routineDay]는 고른 날(`yyyy-MM-dd`), "ALL"이면 전체 — 전체는 오늘로 적습니다(앱 `RoutineDays`와 같게).
   */
  routineRowOffset: 0,
  routineDay: "",
  query: "",
  typeFilter: "ALL",
  categoryFilter: "",
};

/**
 * 날씨와 기분 선택지.
 *
 * 앱의 DiaryWeather·DiaryMood와 이름이 같아야 합니다. 값은 그 이름을 그대로 저장하므로,
 * 한쪽만 늘리면 다른 쪽에서는 고르지 않은 것처럼 보입니다.
 */
const weatherOptions = [
  { code: "SUNNY", emoji: "☀️", label: "맑음" },
  { code: "PARTLY_CLOUDY", emoji: "⛅", label: "구름 조금" },
  { code: "CLOUDY", emoji: "☁️", label: "흐림" },
  { code: "RAIN", emoji: "🌧️", label: "비" },
  { code: "SNOW", emoji: "❄️", label: "눈" },
  { code: "WIND", emoji: "💨", label: "바람" },
  { code: "FOG", emoji: "🌫️", label: "안개" },
];

/** 서버가 보관하는 첨부의 주소. 앱과 같은 값을 씁니다. */
const attachmentScheme = "appgoodwords://attachment/";

/**
 * 받아 둔 첨부의 blob 주소.
 *
 * `<img src>`에는 API 키 헤더를 실을 수 없어서, fetch로 받아 blob 주소로 바꿔 끼웁니다.
 * 키를 주소에 붙이면 브라우저 기록과 서버 로그에 키가 남습니다.
 */
const attachmentBlobs = new Map();

/**
 * 일기의 종류와 물음.
 *
 * 앱의 DiaryKind와 코드·물음·순서가 같아야 합니다. 답은 물음 순서에 맞춰 저장하므로,
 * 한쪽만 물음을 늘리거나 순서를 바꾸면 다른 쪽에서 답이 엉뚱한 물음에 붙습니다.
 */
const diaryKinds = [
  { code: "FREE", label: "자유", prompts: [] },
  { code: "GRATITUDE", label: "감사", prompts: ["오늘 감사한 일", "고마운 사람", "당연하지 않았던 것"] },
  { code: "REFLECTION", label: "반성", prompts: ["잘한 것", "아쉬운 것", "내일 바꿀 것"] },
];

const moodOptions = [
  { code: "GREAT", emoji: "😄", label: "아주 좋음" },
  { code: "GOOD", emoji: "🙂", label: "좋음" },
  { code: "NEUTRAL", emoji: "😐", label: "보통" },
  { code: "TIRED", emoji: "😪", label: "지침" },
  { code: "ANGRY", emoji: "😠", label: "화남" },
  { code: "SAD", emoji: "😢", label: "슬픔" },
  { code: "BAD", emoji: "🙁", label: "나쁨" },
];

const app = document.querySelector("#app");
const toast = document.querySelector("#toast");
const connectionText = document.querySelector("#connectionText");
const snapshotFile = document.querySelector("#snapshotFile");

document.querySelectorAll("[data-tab]").forEach((button) => {
  button.addEventListener("click", () => {
    state.activeTab = button.dataset.tab;
    state.editingContentId = null;
    state.editingRoutineId = null;
    state.editingDiaryId = null;
    state.editingTodoId = null;
    state.editingBookId = null;
    state.quotingBookId = null;
    state.quoteDraft = null;
    state.reviewingInboxId = null;
    state.diaryUris = emptyDiaryUris();
    state.diaryKind = "FREE";
    state.diaryAnswers = [];
    syncTabs();
    render();
  });
});

document.querySelector("#refreshButton").addEventListener("click", () => loadSnapshot());

app.addEventListener("input", (event) => {
  const target = event.target;
  if (!(target instanceof HTMLElement)) return;
  if (target.id === "libraryQuery") {
    state.query = target.value;
    renderLibraryListOnly();
  }
  if (target.id === "typeFilter") {
    state.typeFilter = target.value;
    renderLibraryListOnly();
  }
  if (target.id === "categoryFilter") {
    state.categoryFilter = target.value;
    renderLibraryListOnly();
  }
  if (target.id === "diaryKind") {
    state.diaryKind = target.value;
    // 물음 칸만 갈아 끼웁니다. 폼을 다시 그리면 쓰던 본문이 날아갑니다.
    renderDiaryPromptsOnly();
  }
  if (target.id === "aiProvider") {
    state.aiProvider = target.value;
    const box = document.querySelector("#aiModels");
    if (box) box.innerHTML = "";
  }
  if (target.id === "bookReview") {
    saveReviewDraft(state.editingBookId, target.value);
    renderReviewCandidates();
  }
  // 답은 화면 밖에도 들고 있어야 종류를 바꿔도 남습니다.
  if (target.dataset && target.dataset.answerIndex !== undefined) {
    state.diaryAnswers[Number(target.dataset.answerIndex)] = target.value;
  }
});

app.addEventListener("submit", async (event) => {
  event.preventDefault();
  const form = event.target;
  if (!(form instanceof HTMLFormElement)) return;
  try {
    if (form.dataset.form === "content") {
      await submitContent(form);
    } else if (form.dataset.form === "not-to-do") {
      await submitNotToDo(form);
    } else if (form.dataset.form === "principle") {
      await submitPrinciple(form);
    } else if (form.dataset.form === "goal") {
      await submitGoal(form);
    } else if (form.dataset.form === "routine") {
      await submitRoutine(form);
    } else if (form.dataset.form === "memo") {
      await submitMemo(form);
    } else if (form.dataset.form === "contentMemo") {
      await submitContentMemo(form);
    } else if (form.dataset.form === "diary") {
      await submitDiary(form);
    } else if (form.dataset.form === "todo") {
      await submitTodo(form);
    } else if (form.dataset.form === "book") {
      await submitBook(form);
    } else if (form.dataset.form === "bookQuote") {
      await submitBookQuote(form);
    }
  } catch (error) {
    showToast(error.message || "요청에 실패했습니다.");
  }
});

app.addEventListener("click", async (event) => {
  const button = event.target.closest("[data-action]");
  if (!button) return;
  const action = button.dataset.action;
  const id = Number(button.dataset.id || 0);
  try {
    if (action === "edit-content") {
      state.editingContentId = id;
      render();
    } else if (action === "cancel-content") {
      state.editingContentId = null;
      render();
    } else if (action === "delete-content") {
      await api(`/api/content/${id}`, { method: "DELETE" });
      showToast("항목을 삭제했습니다.");
      await loadSnapshot(false);
    } else if (action === "delete-not-to-do") {
      const item = findById(state.snapshot.items, id);
      if (!window.confirm(`'${item?.title || "이 항목"}' 항목을 삭제할까요?`)) return;
      await api(`/api/content/${id}`, { method: "DELETE" });
      if (state.editingContentId === id) state.editingContentId = null;
      showToast("금지를 삭제했습니다.");
      await loadSnapshot(false);
    } else if (action === "quote-selection") {
      const field = document.querySelector("#bookReview");
      const selected = field
        ? String(field.value).slice(field.selectionStart || 0, field.selectionEnd || 0).trim()
        : "";
      // 고른 곳이 없으면 아무 일도 하지 않습니다. 글 전체를 글귀로 넣으면 되돌리기 번거롭습니다.
      if (!selected) {
        showToast("독후감에서 글귀로 뽑을 문장을 먼저 골라 주세요.");
        return;
      }
      if (!id) {
        showToast("책을 먼저 저장한 뒤에 뽑을 수 있습니다.");
        return;
      }
      const book = findById(state.snapshot.books, id);
      await api(`/api/books/${id}/quotes`, {
        method: "POST",
        body: { body: selected, page: Number(book?.currentPage || 0) },
      });
      showToast("보관함에 글귀를 넣었습니다.");
      await loadSnapshot(false);
    } else if (action === "delete-goal") {
      const item = findById(state.snapshot.items, id);
      if (!window.confirm(`'${item?.title || "이 목표"}'와 되새긴 기록·시간 기록을 함께 지울까요?`)) return;
      await api(`/api/content/${id}`, { method: "DELETE" });
      if (state.editingContentId === id) state.editingContentId = null;
      showToast("지웠습니다.");
      await loadSnapshot(false);
    } else if (action === "delete-principle") {
      const item = findById(state.snapshot.items, id);
      if (!window.confirm(`'${item?.title || "이 원칙"}' 항목을 삭제할까요?`)) return;
      await api(`/api/content/${id}`, { method: "DELETE" });
      if (state.editingContentId === id) state.editingContentId = null;
      showToast("원칙을 삭제했습니다.");
      await loadSnapshot(false);
    } else if (action === "favorite") {
      const item = findById(state.snapshot.items, id);
      await api(`/api/content/${id}/favorite`, {
        method: "POST",
        body: { isFavorite: !item?.isFavorite },
      });
      await loadSnapshot(false);
    } else if (action === "confirm") {
      await api(`/api/content/${id}/toggle-confirm`, { method: "POST" });
      await loadSnapshot(false);
    } else if (action === "edit-routine") {
      state.editingRoutineId = id;
      render();
    } else if (action === "cancel-routine") {
      state.editingRoutineId = null;
      render();
    } else if (action === "delete-routine") {
      await api(`/api/routines/${id}`, { method: "DELETE" });
      showToast("루틴을 삭제했습니다.");
      await loadSnapshot(false);
    } else if (action === "check-routine") {
      const date = button.dataset.date || todayIso();
      const result = await api(`/api/routines/${id}/check`, { method: "POST", body: { date } });
      showToast(`${date === todayIso() ? "오늘" : routineDayLabel(date)} ${result.dayCount ?? result.todayCount}회`);
      await loadSnapshot(false);
    } else if (action === "uncheck-routine") {
      if (!id) return;
      await api(`/api/routine-checks/${id}`, { method: "DELETE" });
      showToast("체크 한 번을 거두었습니다.");
      await loadSnapshot(false);
    } else if (action === "routine-day") {
      state.routineDay = button.dataset.date || "";
      render();
    } else if (action === "routine-row-prev" || action === "routine-row-next") {
      // 고른 요일은 그대로 두고 줄만 넘깁니다. 앞으로는 오늘 가운데 줄까지만.
      const view = routineDayView(todayIso());
      state.routineRowOffset = Math.min(0, state.routineRowOffset + (action === "routine-row-prev" ? -1 : 1));
      if (!view.all) state.routineDay = shiftIso(view.date, action === "routine-row-prev" ? -7 : 7);
      render();
    } else if (action.startsWith("move-routine-")) {
      await api(`/api/routines/${id}/move`, {
        method: "POST",
        body: { direction: action.slice("move-routine-".length) },
      });
      await loadSnapshot(false);
    } else if (action === "delete-memo") {
      await api(`/api/routine-memos/${id}`, { method: "DELETE" });
      await loadSnapshot(false);
    } else if (action === "delete-content-memo") {
      await api(`/api/content-memos/${id}`, { method: "DELETE" });
      await loadSnapshot(false);
    } else if (action === "make-routine") {
      // 이름과 메모는 서버가 글귀에서 뽑습니다. 앱에서 뽑은 것과 같은 모양이 되게 하려는 것입니다.
      const routine = await api(`/api/content/${id}/routines`, { method: "POST", body: {} });
      showToast(`루틴 "${routine.title}"을 만들었습니다.`);
      await loadSnapshot(false);
    } else if (action === "edit-diary") {
      state.editingDiaryId = id;
      const diary = findById(state.snapshot.diaries, id);
      state.diaryUris = {
        imageUris: [...(diary?.imageUris || [])],
        videoUris: [...(diary?.videoUris || [])],
        audioUris: [...(diary?.audioUris || [])],
      };
      state.diaryKind = diary?.kind || "FREE";
      state.diaryAnswers = [...(diary?.answers || [])];
      render();
    } else if (action === "cancel-diary") {
      state.editingDiaryId = null;
      state.diaryUris = emptyDiaryUris();
      state.diaryKind = "FREE";
      state.diaryAnswers = [];
      render();
    } else if (action === "drop-attachment") {
      const kind = button.dataset.kind;
      const uri = button.dataset.uri;
      state.diaryUris[kind] = state.diaryUris[kind].filter((candidate) => candidate !== uri);
      // 폼 전체를 다시 그리면 쓰던 글이 날아갑니다.
      renderDiaryAttachmentsOnly();
    } else if (action === "delete-diary") {
      await api(`/api/diaries/${id}`, { method: "DELETE" });
      showToast("일기를 삭제했습니다.");
      await loadSnapshot(false);
    } else if (action === "edit-todo") {
      state.editingTodoId = id;
      render();
    } else if (action === "cancel-todo") {
      state.editingTodoId = null;
      render();
    } else if (action === "delete-todo") {
      await api(`/api/todos/${id}`, { method: "DELETE" });
      showToast("할 일을 삭제했습니다.");
      await loadSnapshot(false);
    } else if (action === "toggle-todo") {
      const toggled = await api(`/api/todos/${id}/toggle-done`, { method: "POST" });
      // 반복하는 할 일을 끝내면 서버가 다음 회차를 만듭니다(사용자가 정함, 2026-11-19). 그 날을 알립니다.
      if (toggled.nextTodo) showToast(`다음은 ${toggled.nextTodo.dueDate}`);
      await loadSnapshot(false);
    } else if (action === "ai-models-list" || action === "ai-models-resolve") {
      await showAiModels(action === "ai-models-resolve");
    } else if (action === "toggle-compare") {
      state.compareOpen = !state.compareOpen;
      render();
    } else if (action === "map-view") {
      state.mapView = button.dataset.view;
      render();
    } else if (action === "map-pick") {
      state.mapPick = button.dataset.key;
      render();
    } else if (action === "map-focus") {
      state.mapFocus = button.dataset.ref;
      render();
    } else if (action === "inbox-review") {
      state.reviewingInboxId = id;
      rerenderContentLists();
    } else if (action === "cancel-inbox-review") {
      state.reviewingInboxId = null;
      rerenderContentLists();
    } else if (action === "confirm-inbox-review") {
      const select = document.querySelector(`#inboxReviewBook-${id}`);
      const book = findById(state.snapshot.books, select?.value);
      if (!book) return;
      await api(`/api/content/${id}/book-review`, { method: "POST", body: { bookSyncId: book.syncId } });
      state.reviewingInboxId = null;
      showToast(`'${book.title}' 독후감에 붙였습니다.`);
      await loadSnapshot(false);
    } else if (action === "toggle-book-quotes") {
      state.openQuotesBookId = state.openQuotesBookId === id ? null : id;
      render();
    } else if (action === "edit-book-quote") {
      // 글귀 고치기는 보관함 폼에서 합니다(앱도 책의 글귀 목록에서 기존 글귀 수정 화면으로 갑니다).
      state.activeTab = "library";
      state.editingContentId = id;
      state.typeFilter = "ALL";
      render();
      window.scrollTo({ top: 0, behavior: "smooth" });
    } else if (action === "quote-candidate") {
      const book = findById(state.snapshot.books, id);
      if (!book) return;
      const page = Number(button.dataset.page || 0);
      state.quotingBookId = id;
      state.quoteDraft = { body: button.dataset.text || "", page: page > 0 ? page : Number(book.currentPage || 0) };
      // 폼 전체를 다시 그리면 쓰던 독후감이 날아갑니다. 글귀 창 자리만 갈아 끼웁니다.
      renderQuoteSlot();
    } else if (action === "restore-review-draft") {
      const field = document.querySelector("#bookReview");
      const draft = readReviewDraft(state.editingBookId);
      if (field && draft) {
        field.value = draft.review;
        renderReviewCandidates();
      }
      document.querySelector("#reviewDraftNotice")?.remove();
    } else if (action === "discard-review-draft") {
      clearReviewDraft(state.editingBookId);
      document.querySelector("#reviewDraftNotice")?.remove();
    } else if (action === "edit-book") {
      state.editingBookId = id;
      state.quotingBookId = null;
      render();
    } else if (action === "cancel-book") {
      // 저장하지 않은 글은 이 브라우저에 남겨 둡니다. 다시 열면 되살릴지 묻습니다.
      state.editingBookId = null;
      state.quotingBookId = null;
      render();
    } else if (action === "delete-book") {
      await api(`/api/books/${id}`, { method: "DELETE" });
      showToast("책을 지웠습니다. 뽑아 둔 글귀는 보관함에 남습니다.");
      await loadSnapshot(false);
    } else if (action === "quote-book") {
      state.quotingBookId = id;
      state.quoteDraft = null;
      state.editingBookId = null;
      render();
    } else if (action === "cancel-quote") {
      state.quotingBookId = null;
      state.quoteDraft = null;
      renderQuoteSlot();
    } else if (action === "toggle-book-finished") {
      const book = findById(state.snapshot.books, id);
      await api(`/api/books/${id}`, {
        method: "PUT",
        body: { status: book?.status === "FINISHED" ? "READING" : "FINISHED" },
      });
      await loadSnapshot(false);
    } else if (action === "delete-event") {
      await api(`/api/events?ids=${id}`, { method: "DELETE" });
      await loadSnapshot(false);
    } else if (action === "download-snapshot") {
      downloadSnapshot();
    } else if (action === "upload-snapshot") {
      snapshotFile.click();
    } else if (action === "save-api-key") {
      const input = document.querySelector("#apiKey");
      localStorage.setItem("appGoodWordsApiKey", input?.value || "");
      showToast("API 키를 저장했습니다.");
    }
  } catch (error) {
    showToast(error.message || "요청에 실패했습니다.");
  }
});

// 고르는 즉시 올립니다. 저장 버튼을 누를 때 한꺼번에 올리면 큰 파일에서 화면이 멈춘 것처럼 보입니다.
app.addEventListener("change", async (event) => {
  const input = event.target;
  if (!(input instanceof HTMLInputElement) || input.id !== "diaryFiles") return;
  const files = [...(input.files || [])];
  input.value = "";
  if (!files.length) return;

  for (const file of files) {
    try {
      const uploaded = await uploadAttachment(file);
      state.diaryUris[attachmentField(uploaded.mime)].push(uploaded.uri);
      renderDiaryAttachmentsOnly();
    } catch (error) {
      showToast(`${file.name}: ${error.message || "올리지 못했습니다."}`);
    }
  }
});

snapshotFile.addEventListener("change", async () => {
  const file = snapshotFile.files?.[0];
  if (!file) return;
  try {
    const payload = JSON.parse(await file.text());
    await api("/api/snapshot", { method: "PUT", body: payload });
    snapshotFile.value = "";
    showToast("서버 DB를 가져온 JSON으로 교체했습니다.");
    await loadSnapshot(false);
  } catch (error) {
    showToast(error.message || "가져오기에 실패했습니다.");
  }
});

loadSnapshot();

/** 읽음으로 세지 않는 종류. 앱 `ContentType.personalTypes`·서버 `personalContentTypes`와 같아야 합니다. */
const personalTypes = ["INBOX", "MEMO", "NOT_TO_DO", "CONCEPT", "PRINCIPLE", "VISION", "GOAL", "ROLE_MODEL", "HAPPY_MOMENT", "LIKE"];

/**
 * 읽음(오늘 확인)을 세는 종류. 앱 `ContentType.readingTypes`·서버 `readingContentTypes`와 같아야 합니다.
 * 아이디어는 1.33.4부터 읽음을 세지 않습니다(사용자가 정함, 2026-12-07). 지난 읽음 기록은 남겨 둡니다.
 */
const readingTypes = ["QUOTE", "LINK", "VIDEO"];
// 글귀가 돌아오는 빈도(앱 QuoteRotation). 보통은 적지 않습니다 — 고르는 것은 앱에서(사용자가 정함, 2026-12-09).
const rotationLabels = { MORE: "더 자주", LESS: "덜 자주", OFF: "그만 보기" };

/** 제 탭에서만 보는 기준. 보관함·홈의 목록에 섞이면 담아 둔 글귀가 밀려납니다. */
const ruleTypes = ["NOT_TO_DO", "PRINCIPLE"];

/** 목표 탭의 기록(이상향·목표·롤모델). 앱 `ContentType.goalTypes`와 같은 차례입니다. */
const goalTypes = ["VISION", "GOAL", "ROLE_MODEL"];

/** 보관함 행복 칸의 기록(행복한 순간·좋아하는 것). 앱 `ContentType.happyTypes`와 같은 차례입니다. */
const happyTypes = ["HAPPY_MOMENT", "LIKE"];

/** 좋아하는 것의 갈래 칩. 앱 `Happy.LIKE_CATEGORIES`와 같은 차례입니다. */
const likeCategories = ["음식", "음악", "장소", "사람", "활동", "물건", "작품"];

/** 보관함·홈 목록에 섞지 않고 제 탭에서만 보는 종류. */
const ownTabTypes = [...ruleTypes, ...goalTypes, ...happyTypes];

function emptySnapshot() {
  return {
    items: [],
    exposureEvents: [],
    routines: [],
    routineChecks: [],
    routineMemos: [],
    contentMemos: [],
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
    settings: {},
  };
}

function requireSecureConnection() {
  if (location.protocol !== "https:" && !["localhost", "127.0.0.1", "[::1]"].includes(location.hostname)) {
    throw new Error("기록과 접속 키를 보호하려면 HTTPS 서버 주소로 접속해 주세요.");
  }
}

async function api(path, options = {}) {
  requireSecureConnection();
  const headers = { Accept: "application/json" };
  const apiKey = localStorage.getItem("appGoodWordsApiKey") || "";
  if (apiKey) headers["X-API-Key"] = apiKey;
  const init = {
    method: options.method || "GET",
    redirect: "error",
    headers,
  };
  if (options.body !== undefined) {
    headers["Content-Type"] = "application/json; charset=utf-8";
    init.body = JSON.stringify(options.body);
  }
  const response = await fetch(path, init);
  const text = await response.text();
  const payload = text ? JSON.parse(text) : {};
  if (!response.ok) {
    throw new Error(payload.error || `HTTP ${response.status}`);
  }
  return payload;
}

function emptyDiaryUris() {
  return { imageUris: [], videoUris: [], audioUris: [] };
}

/** 서버가 형식을 보고 정한 것과 같은 자리에 넣습니다. */
function attachmentField(mime) {
  if (String(mime).startsWith("video/")) return "videoUris";
  if (String(mime).startsWith("audio/")) return "audioUris";
  return "imageUris";
}

/** 파일 본문을 그대로 보냅니다. 서버가 내용 해시로 이름을 지어 주소를 돌려줍니다. */
async function uploadAttachment(file) {
  requireSecureConnection();
  const headers = { "Content-Type": file.type || "application/octet-stream" };
  const apiKey = localStorage.getItem("appGoodWordsApiKey") || "";
  if (apiKey) headers["X-API-Key"] = apiKey;

  const response = await fetch("/api/attachments", { method: "POST", headers, body: file, redirect: "error" });
  const payload = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(payload.error || `HTTP ${response.status}`);
  return payload;
}

/**
 * 첨부를 받아 blob 주소로 바꿔 둡니다.
 *
 * 한 번 받은 것은 다시 받지 않습니다. 내용 해시가 주소라서 같은 id면 내용도 같습니다.
 */
async function attachmentBlobUrl(id) {
  requireSecureConnection();
  if (attachmentBlobs.has(id)) return attachmentBlobs.get(id);
  try {
    const headers = {};
    const apiKey = localStorage.getItem("appGoodWordsApiKey") || "";
    if (apiKey) headers["X-API-Key"] = apiKey;
    const response = await fetch(`/api/attachments/${id}`, { headers, redirect: "error" });
    if (!response.ok) return null;
    const url = URL.createObjectURL(await response.blob());
    attachmentBlobs.set(id, url);
    return url;
  } catch {
    return null;
  }
}

/** HTML을 넣은 뒤에 부릅니다. 자리만 잡아 둔 태그에 실제 주소를 끼웁니다. */
async function hydrateAttachments(root = app) {
  for (const element of root.querySelectorAll("[data-attachment]")) {
    const url = await attachmentBlobUrl(element.dataset.attachment);
    if (url) element.src = url;
  }
}

async function loadSnapshot(showMessage = true) {
  try {
    // 옛 서버는 일기·할 일을 안 돌려줍니다. 기본값을 깔아 두지 않으면 화면이 통째로 안 그려집니다.
    state.snapshot = { ...emptySnapshot(), ...(await api("/api/snapshot")) };
    connectionText.textContent = `DB ${state.snapshot.itemCount || 0}개 항목`;
    render();
    if (showMessage) showToast("서버 DB를 불러왔습니다.");
  } catch (error) {
    connectionText.textContent = "서버 연결 실패";
    app.innerHTML = `<div class="empty">${escapeHtml(error.message || "서버에 연결할 수 없습니다.")}</div>`;
  }
}

function render() {
  syncTabs();
  if (state.activeTab === "home") renderHome();
  if (state.activeTab === "library") renderLibrary();
  if (state.activeTab === "happy") renderHappy();
  if (state.activeTab === "map") renderMap();
  if (state.activeTab === "routines") renderRoutines();
  if (state.activeTab === "not-to-do") renderNotToDo();
  if (state.activeTab === "principles") renderPrinciples();
  if (state.activeTab === "goals") renderGoals();
  if (state.activeTab === "todos") renderTodos();
  if (state.activeTab === "diaries") renderDiaries();
  if (state.activeTab === "books") renderBooks();
  if (state.activeTab === "moods") renderMoods();
  if (state.activeTab === "walks") renderWalks();
  if (state.activeTab === "growth") renderGrowth();
  if (state.activeTab === "history") renderHistory();
  if (state.activeTab === "settings") renderSettings();
}

function syncTabs() {
  document.querySelectorAll("[data-tab]").forEach((button) => {
    button.classList.toggle("active", button.dataset.tab === state.activeTab);
  });
}

function renderHome() {
  const summary = todaySummary();
  const recent = [...state.snapshot.items]
    .filter(item => !ownTabTypes.includes(item.type))
    .sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0))
    .slice(0, 8);
  app.innerHTML = `
    ${dayCompareSection()}
    <section class="stats">
      ${stat("저장 항목", state.snapshot.items.length)}
      ${stat("오늘 확인", summary.confirmedIds.size)}
      ${stat("루틴", state.snapshot.routines.length)}
      ${stat("오늘 남은 일", remainingTodayTodos().length)}
      ${stat("일기", state.snapshot.diaries.length)}
      ${stat("이력", state.snapshot.exposureEvents.length)}
    </section>
    <section class="grid two" style="margin-top:16px">
      <div class="panel">
        <h2>오늘</h2>
        <div class="itemList">
          ${summary.lines.length ? summary.lines.map(summaryLine).join("") : empty("오늘 기록이 없습니다.")}
        </div>
      </div>
      <div>
        <h2 class="sectionTitle">최근 항목</h2>
        <div class="itemList">${recent.length ? recent.map(contentCard).join("") : empty("저장된 항목이 없습니다.")}</div>
      </div>
    </section>
  `;
  hydrateAttachments();
}

/**
 * 어제와 견주는 것(앱 `ComparedKind`). 차례가 곧 띠의 차례입니다. **기분과 점수는 견주지 않습니다** — 한 일만 셉니다.
 * unit은 수를 부를 때의 단위입니다.
 */
const comparedKinds = [
  { key: "routine", label: "루틴", unit: "번" },
  { key: "quote", label: "글귀", unit: "개" },
  { key: "todo", label: "할 일", unit: "개" },
  { key: "diary", label: "일기", unit: "편" },
  { key: "reading", label: "독서", unit: "권" },
  { key: "steps", label: "걸음", unit: "걸음" },
  { key: "walk", label: "걷기", unit: "번" },
];

/**
 * 하루의 요약(앱 `DayScoreCalculator.digest`의 웹 판). 셈이 앱과 같아야 휴대폰과 웹이 같은 날을 두고 같은 수를 말합니다 —
 * 루틴은 체크 수, 글귀는 읽음(확인) 수, 할 일은 **끝낸 날**로, 일기는 그날 날짜의 편 수, 독서는 그날 독서 기록 수(책 수),
 * 걸음은 그날 걸음 수(두 기기가 읽었으면 큰 쪽, 읽지 않은 날은 null), 걷기는 그날 시작해 다 걸은 것.
 */
function dayDigestOf(date) {
  const snap = state.snapshot;
  const checks = (snap.routineChecks || []).filter((check) => dayIso(check.checkedAt) === date).sort((a, b) => a.checkedAt - b.checkedAt);
  const routineCounts = new Map();
  for (const check of checks) {
    if (!check.routineTitle) continue;
    routineCounts.set(check.routineTitle, (routineCounts.get(check.routineTitle) || 0) + 1);
  }
  const quotes = (snap.exposureEvents || []).filter((event) => event.eventType === "CONFIRMED" && dayIso(event.occurredAt) === date);
  const todos = (snap.todos || []).filter((todo) => Number(todo.doneAt) > 0 && dayIso(todo.doneAt) === date);
  const diaries = (snap.diaries || []).filter((diary) => diary.entryDate === date);
  const reads = (snap.bookReadingLogs || []).filter((log) => log.readDate === date);
  const stepValues = (snap.stepCounts || []).filter((count) => count.date === date).map((count) => Math.max(0, Number(count.steps) || 0));
  const walks = (snap.walks || [])
    .filter((walk) => Number(walk.endedAt) > 0 && Number(walk.startedAt) > 0 && walkLocalDate(walk.startedAt) === date)
    .sort((a, b) => a.startedAt - b.startedAt);
  const moods = (moodDays(snap.moodLogs || []).find(([day]) => day === date) || [null, []])[1];
  // 찍은 기분이 없으면 그날 일기의 기분 하나(앱 `DayMood`처럼 나중에 쓴 일기).
  const diaryMood = [...diaries].sort((a, b) => Number(b.createdAt || 0) - Number(a.createdAt || 0)).find((diary) => diary.mood)?.mood || "";
  const unique = (values) => [...new Set(values.filter(Boolean))];
  return {
    counts: {
      routine: checks.length,
      quote: quotes.length,
      todo: todos.length,
      diary: diaries.length,
      reading: reads.length,
      steps: stepValues.length ? Math.max(...stepValues) : null,
      walk: walks.length,
    },
    routineCounts: [...routineCounts],
    quoteTitles: unique(quotes.map((event) => event.contentTitle)),
    todoTitles: todos.map((todo) => todo.title).filter(Boolean),
    diaryTitles: diaries.map((diary) => diary.title || diaryDisplayTitle(diary) || diary.entryDate),
    bookTitles: unique(reads.map((log) => log.bookTitle)),
    walks,
    moods,
    diaryMood,
  };
}

/** 두 날 가운데 한 날이라도 한 것의 줄(앱 `DayComparisons.of`). */
function compareRows(today, yesterday) {
  return comparedKinds
    .map((kind) => ({ kind, today: today.counts[kind.key] || 0, yesterday: yesterday.counts[kind.key] || 0 }))
    .filter((row) => row.today > 0 || row.yesterday > 0);
}

/**
 * 홈의 한 줄 띠(앱 `DayComparisons.strip`·`stripText`). **오늘이 어제보다 많거나 같은 것만** 짚고("루틴 +1", "글귀 ="), 적은 것은
 * 숫자 없이 빠집니다. 앞선 것이 없으면 "어제처럼 오늘도 …", 오늘 한 것이 없으면 "어제 하루와 나란히 봅니다". 두 날 모두 비면 null.
 */
function compareStripText(rows) {
  if (!rows.length) return null;
  const grouped = (value) => Number(value).toLocaleString("ko-KR");
  const ahead = rows.filter((row) => row.today > 0 && row.today >= row.yesterday);
  if (ahead.length) {
    const chips = ahead.slice(0, 3).map((row) => {
      const delta = row.today - row.yesterday;
      return `${row.kind.label} ${delta <= 0 ? "=" : `+${grouped(delta)}`}`;
    });
    return chips.join(" · ") + (ahead.length > 3 ? ` 외 ${ahead.length - 3}` : "");
  }
  const shared = [];
  for (const row of rows.filter((candidate) => candidate.today > 0 && candidate.today < candidate.yesterday)) {
    // 걸음과 걷기는 한 가지로 부릅니다.
    const name = row.kind.key === "walk" ? "걸음" : row.kind.label;
    if (!shared.includes(name)) shared.push(name);
  }
  if (shared.length) return `어제처럼 오늘도 ${shared.slice(0, 3).join("·")}`;
  return "어제 하루와 나란히 봅니다";
}

/**
 * 어제와 오늘 칸(앱 `DayCompareDetails.cards`) — 칸마다 왼쪽이 어제 하루, 오른쪽이 오늘 지금까지. 기분은 견주지 않고 나란히만 둡니다.
 * 차례는 루틴·글귀·기분·걸음·할 일·일기·독서입니다.
 */
function compareCards(today, yesterday) {
  const grouped = (value) => Number(value).toLocaleString("ko-KR");
  const counted = (value, unit) => (value > 0 ? `${value}${unit}` : "");
  const walkLines = (digest) => digest.walks.map((walk) => ({
    lead: "🚶",
    text: `${formatWalkDistance(walk.distanceMeters)} · ${Math.max(1, Math.round((walk.endedAt - walk.startedAt) / 60000))}분`,
    trail: walkClock(walk.startedAt),
  }));
  const moodLines = (digest) => {
    const logged = digest.moods.map((log) => {
      const mood = findOption(moodOptions, log.mood);
      return mood ? { lead: mood.emoji, text: mood.label, trail: moodTime(log) } : null;
    }).filter(Boolean);
    if (logged.length) return logged;
    const mood = findOption(moodOptions, digest.diaryMood);
    return mood ? [{ lead: mood.emoji, text: mood.label, trail: "일기" }] : [];
  };
  const sections = [
    { label: "루틴", unit: "번", count: (d) => d.counts.routine,
      lines: (d) => d.routineCounts.map(([title, times]) => ({ lead: "✓", text: title, trail: times > 1 ? `×${times}` : "" })) },
    { label: "글귀", unit: "개", count: (d) => d.counts.quote, lines: (d) => d.quoteTitles.map((text) => ({ lead: "❝", text })) },
    { label: "기분", unit: "번", count: () => null, lines: moodLines, mood: true },
    { label: "걸음", unit: "걸음", count: (d) => d.counts.steps, lines: walkLines, steps: true },
    { label: "할 일", unit: "개", count: (d) => d.counts.todo, lines: (d) => d.todoTitles.map((text) => ({ lead: "✓", text })) },
    { label: "일기", unit: "편", count: (d) => d.counts.diary, lines: (d) => d.diaryTitles.map((text) => ({ lead: "✎", text })) },
    { label: "독서", unit: "권", count: (d) => d.counts.reading, lines: (d) => d.bookTitles.map((text) => ({ lead: "📖", text })) },
  ];
  return sections.map((section) => {
    const column = (digest) => {
      const value = section.count(digest);
      const headline = section.mood ? "" : section.steps ? (value === null ? "" : `${grouped(value)}걸음`) : counted(value, section.unit);
      return { headline, lines: section.lines(digest) };
    };
    const before = section.count(yesterday);
    const now = section.count(today);
    const y = column(yesterday);
    const t = column(today);
    if (!y.headline && !y.lines.length && !t.headline && !t.lines.length) return null;
    const cell = (value) => (value === null ? "—" : section.steps ? grouped(value) : `${value}${section.unit}`);
    const summary = section.mood
      ? "견주지 않고 나란히"
      : section.steps && before === null && now === null
        ? `걷기 어제 ${yesterday.walks.length}번 · 오늘 ${today.walks.length}번`
        : `어제 ${cell(before)} · 오늘 ${cell(now)}`;
    const gain = !section.mood && before !== null && now !== null && now > before ? `+${grouped(now - before)}` : "";
    return { label: section.label, summary, gain, yesterday: y, today: t };
  }).filter(Boolean);
}

/** 홈 맨 위 띠와, 누르면 펼치는 두 칸. 두 날 모두 한 것이 없으면 두지 않습니다. */
function dayCompareSection() {
  const todayDate = todayIso();
  const today = dayDigestOf(todayDate);
  const yesterday = dayDigestOf(shiftIso(todayDate, -1));
  const text = compareStripText(compareRows(today, yesterday));
  if (text === null) return "";
  const columnHtml = (column, emptyText) => `
    <div class="compareColumn">
      ${column.headline ? `<strong>${escapeHtml(column.headline)}</strong>` : ""}
      ${column.lines.length
        ? `<ul>${column.lines.map((line) => `<li><span class="lead">${escapeHtml(line.lead)}</span><span>${escapeHtml(line.text)}</span>${line.trail ? `<span class="muted">${escapeHtml(line.trail)}</span>` : ""}</li>`).join("")}</ul>`
        : column.headline ? "" : `<p class="muted">${emptyText}</p>`}
    </div>`;
  return `
    <section class="compareStrip">
      <button type="button" class="stripButton" data-action="toggle-compare" aria-expanded="${state.compareOpen}">
        <span class="stripLabel">어제보다</span>
        <span>${escapeHtml(text)}</span>
        <span class="muted">${state.compareOpen ? "접기 ⌃" : "나란히 보기 ›"}</span>
      </button>
      ${state.compareOpen ? `
        <div class="compareGrid">
          ${compareCards(today, yesterday).map((card) => `
            <article class="compareCard${card.gain ? " gained" : ""}">
              <header>
                <h3>${escapeHtml(card.label)}</h3>
                <span class="muted">${escapeHtml(card.summary)}</span>
                ${card.gain ? `<span class="chip glow">${escapeHtml(card.gain)}</span>` : ""}
              </header>
              <div class="compareColumns">
                <div><span class="dayTag">어제</span>${columnHtml(card.yesterday, "없음")}</div>
                <div><span class="dayTag today">오늘</span>${columnHtml(card.today, "아직")}</div>
              </div>
            </article>`).join("")}
        </div>` : ""}
    </section>
  `;
}

function renderLibrary() {
  const editing = findById(state.snapshot.items, state.editingContentId) || {};
  const categories = categoryOptions();
  app.innerHTML = `
    <section class="grid two">
      <form class="panel" data-form="content">
        <h2>${editing.id ? "항목 수정" : "항목 추가"}</h2>
        <div class="formGrid">
          <div class="field">
            <label for="contentType">유형</label>
            <select id="contentType" name="type">
              ${option("QUOTE", "글귀", editing.type)}
              ${option("IDEA", "아이디어", editing.type)}
              ${option("INBOX", "임시저장소", editing.type)}
              ${option("MEMO", "메모", editing.type)}
              ${option("CONCEPT", "개념", editing.type)}
              ${option("LINK", "링크", editing.type)}
              ${option("VIDEO", "영상", editing.type)}
            </select>
          </div>
          <div class="field">
            <label for="contentCategory">카테고리</label>
            <input id="contentCategory" name="category" value="${attr(editing.category)}">
          </div>
          <div class="field full">
            <label for="contentTitle">제목</label>
            <input id="contentTitle" name="title" value="${attr(editing.title)}">
          </div>
          <div class="field full">
            <label for="contentBody">본문</label>
            <textarea id="contentBody" name="body">${escapeHtml(editing.body)}</textarea>
          </div>
          <div class="field">
            <label for="contentAuthor">작성자</label>
            <input id="contentAuthor" name="author" value="${attr(editing.author)}">
          </div>
          <div class="field">
            <label for="contentTags">태그</label>
            <input id="contentTags" name="tags" value="${attr((editing.tags || []).join(", "))}">
          </div>
          <div class="field full">
            <label for="contentSourceUrl">링크</label>
            <input id="contentSourceUrl" name="sourceUrl" value="${attr(editing.sourceUrl)}">
          </div>
        </div>
        <div class="actions" style="margin-top:14px">
          <button class="primary" type="submit">${editing.id ? "수정 완료" : "저장"}</button>
          ${editing.id ? `<button type="button" data-action="cancel-content">취소</button>` : ""}
        </div>
      </form>
      <section>
        <div class="toolbar">
          <div class="field">
            <label for="libraryQuery">검색</label>
            <input id="libraryQuery" value="${attr(state.query)}">
          </div>
          <div class="field">
            <label for="typeFilter">유형</label>
            <select id="typeFilter">
              ${option("ALL", "전체", state.typeFilter)}
              ${option("QUOTE", "글귀", state.typeFilter)}
              ${option("IDEA", "아이디어", state.typeFilter)}
              ${option("INBOX", "임시저장소", state.typeFilter)}
              ${option("MEMO", "메모", state.typeFilter)}
              ${option("CONCEPT", "개념", state.typeFilter)}
              ${option("LINK", "링크", state.typeFilter)}
              ${option("VIDEO", "영상", state.typeFilter)}
            </select>
          </div>
          <div class="field">
            <label for="categoryFilter">카테고리</label>
            <select id="categoryFilter">
              ${option("", "전체", state.categoryFilter)}
              ${categories.map((category) => option(category, category, state.categoryFilter)).join("")}
            </select>
          </div>
        </div>
        <div id="libraryList" class="itemList"></div>
      </section>
    </section>
  `;
  renderLibraryListOnly();
}

function renderLibraryListOnly() {
  const list = document.querySelector("#libraryList");
  if (!list) return;
  const filtered = filteredItems();
  list.innerHTML = filtered.length ? filtered.map(contentCard).join("") : empty("조건에 맞는 항목이 없습니다.");
  hydrateAttachments(list);
}

function renderRoutines() {
  const editing = findById(state.snapshot.routines, state.editingRoutineId) || {};
  const checksByRoutine = groupBy(state.snapshot.routineChecks, "routineId");
  const memosByRoutine = groupBy(state.snapshot.routineMemos, "routineId");
  // 루틴은 하루에 밟는 차례가 있습니다. 앱과 같은 줄로 보여야 해서 여기서도 같은 규칙으로 세웁니다.
  const routines = sortedRoutines(state.snapshot.routines);
  const today = todayIso();
  const day = routineDayView(today);
  // 고른 날 하는 루틴만 보입니다. 전체는 모두입니다(앱 루틴 탭과 같게).
  const shown = day.all ? routines : routines.filter((routine) => routineDays(routine.weekdays).includes(isoWeekdayOf(day.date)));
  app.innerHTML = `
    <section class="grid two">
      <form class="panel" data-form="routine">
        <h2>${editing.id ? "루틴 수정" : "루틴 추가"}</h2>
        <div class="formGrid">
          <div class="field full">
            <label for="routineTitle">이름</label>
            <input id="routineTitle" name="title" value="${attr(editing.title)}" required>
          </div>
          <div class="field full">
            <label for="routineNote">메모</label>
            <textarea id="routineNote" name="note">${escapeHtml(editing.note)}</textarea>
          </div>
          <div class="field">
            <label for="routineCategory">카테고리</label>
            <input id="routineCategory" name="category" value="${attr(editing.category)}">
          </div>
          <div class="field">
            <label for="routineReminder">알림</label>
            <select id="routineReminder" name="reminderEnabled">
              ${option("true", "사용", String(editing.reminderEnabled ?? true))}
              ${option("false", "사용 안 함", String(editing.reminderEnabled ?? true))}
            </select>
          </div>
          <fieldset class="field full weekdayPicker">
            <legend>하는 요일</legend>
            <div class="chips">
              ${routineWeekOrder.map((day) => `
                <label class="dayToggle">
                  <input type="checkbox" name="weekdays" value="${day}" ${routineDays(editing.weekdays).includes(day) ? "checked" : ""}>
                  <span>${weekdayLabels[day % 7]}</span>
                </label>`).join("")}
            </div>
            <p class="hint">하나도 고르지 않으면 매일입니다.</p>
          </fieldset>
          <div class="field">
            <label for="routineTime">시각 (비우면 상시)</label>
            <input id="routineTime" name="time" type="time" value="${attr(editing.time || "")}">
          </div>
        </div>
        <div class="actions" style="margin-top:14px">
          <button class="primary" type="submit">${editing.id ? "수정 완료" : "저장"}</button>
          ${editing.id ? `<button type="button" data-action="cancel-routine">취소</button>` : ""}
        </div>
      </form>
      <section>
        ${routineDayRow(today, day)}
        <h2 class="sectionTitle">${escapeHtml(day.label)} 루틴 ${shown.length}개${shown.length === routines.length ? "" : ` · 전체 ${routines.length}개`}</h2>
        <div class="itemList">
          ${shown.length
            ? shown
                .map((routine) =>
                  routineCard(routine, checksByRoutine, memosByRoutine, routines.indexOf(routine), routines.length, day),
                )
                .join("")
            : empty(routines.length ? "이날 하는 루틴이 없습니다." : "저장된 루틴이 없습니다.")}
        </div>
      </section>
    </section>
  `;
}

function renderNotToDo() {
  const items = state.snapshot.items.filter(item => item.type === "NOT_TO_DO")
    .sort((a, b) => b.createdAt - a.createdAt);
  const editing = findById(items, state.editingContentId) || {};
  app.innerHTML = `
    <section class="grid two">
      <form class="panel" data-form="not-to-do">
        <h2>${editing.id ? "금지 수정" : "금지 추가"}</h2>
        <p class="muted">반복하지 않기로 한 행동과 그 이유를 적어 두세요.</p>
        <div class="formGrid">
          <div class="field full">
            <label for="notToDoTitle">금지할 것</label>
            <input id="notToDoTitle" name="title" value="${attr(editing.title)}" placeholder="예: 잠들기 전 숏폼 오래 보기" required>
          </div>
          <div class="field full">
            <label for="notToDoMemo">메모 (선택)</label>
            <textarea id="notToDoMemo" name="body" placeholder="피하려는 이유나 기억할 점">${escapeHtml(editing.body)}</textarea>
          </div>
        </div>
        <div class="actions" style="margin-top:14px">
          <button class="primary" type="submit">저장</button>
          ${editing.id ? `<button type="button" data-action="cancel-content">취소</button>` : ""}
        </div>
      </form>
      <section>
        <h2 class="sectionTitle">금지 ${items.length}개</h2>
        <div class="itemList">
          ${items.length ? items.map(item => `
            <article class="item">
              <h3>${escapeHtml(item.title)}</h3>
              ${item.body ? `<p style="white-space:pre-wrap;overflow-wrap:anywhere">${escapeHtml(item.body)}</p>` : ""}
              <div class="actions">
                <button type="button" data-action="edit-content" data-id="${item.id}">수정</button>
                <button type="button" data-action="delete-not-to-do" data-id="${item.id}">삭제</button>
              </div>
            </article>`).join("") : empty("아직 기록한 항목이 없습니다. 피하고 싶은 행동부터 하나 적어 보세요.")}
        </div>
      </section>
    </section>
  `;
}

/** 들인 시간 `45분`·`1시간`·`1시간 30분`. 앱 `GoalTime.format`과 같습니다. */
function formatMinutes(minutes) {
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  if (hours === 0) return `${rest}분`;
  return rest === 0 ? `${hours}시간` : `${hours}시간 ${rest}분`;
}

/** 최근 4주(오늘 포함)에 들인 시간. 앱 `GoalTime.recent`와 같은 폭입니다. */
function recentGoalMinutes(logs, today = todayIso()) {
  const from = new Date(`${today}T00:00:00`);
  from.setDate(from.getDate() - 27);
  const end = new Date(`${today}T00:00:00`);
  end.setDate(end.getDate() + 1);
  return logs
    .filter((log) => log.loggedAt >= from.getTime() && log.loggedAt < end.getTime())
    .reduce((sum, log) => sum + log.minutes, 0);
}

/**
 * 목표 탭 — 이상향·목표·롤모델. 앱의 목표 탭과 같은 기록입니다.
 *
 * 목표에 들인 시간은 보여 주기만 합니다(사용자가 정함, 2026-11-08 — 타이머와 함께 앱에서 남깁니다).
 *
 * 되새긴 기록은 앱처럼 덧메모로 남깁니다. 이어 둔 루틴은 이름만 보여 주고 고치는 것은 앱에서 합니다 —
 * 루틴을 고르는 칸까지 두면 웹이 앱의 화면을 하나 더 따라 만들어야 합니다.
 */
function renderGoals() {
  const items = state.snapshot.items.filter((item) => goalTypes.includes(item.type));
  const editing = findById(items, state.editingContentId) || {};
  const routineTitles = new Map(state.snapshot.routines.map((routine) => [routine.syncId, routine.title]));
  const memosOf = (item) => state.snapshot.contentMemos
    .filter((memo) => (memo.contentItemSyncId ? memo.contentItemSyncId === item.syncId : memo.contentItemId === item.id))
    .sort((a, b) => b.createdAt - a.createdAt);
  const timeLogsOf = (item) => (state.snapshot.goalTimeLogs || [])
    .filter((log) => log.goalSyncId === item.syncId)
    .sort((a, b) => b.loggedAt - a.loggedAt);
  const section = (type) => {
    const records = items.filter((item) => item.type === type)
      .sort((a, b) => Number(b.isFavorite) - Number(a.isFavorite) || a.createdAt - b.createdAt);
    return `
      <h2 class="sectionTitle">${labelForType(type)} ${records.length}개</h2>
      <div class="itemList">
        ${records.length ? records.map((item) => {
          const memos = memosOf(item);
          const linked = (item.linkedRoutineSyncIds || []).map((syncId) => routineTitles.get(syncId)).filter(Boolean);
          const timeLogs = item.type === "GOAL" ? timeLogsOf(item) : [];
          const totalMinutes = timeLogs.reduce((sum, log) => sum + log.minutes, 0);
          return `
          <article class="item">
            <h3>${item.isFavorite ? "📌 " : ""}${escapeHtml(item.title)}</h3>
            ${item.body ? `<p style="white-space:pre-wrap;overflow-wrap:anywhere">${escapeHtml(item.body)}</p>` : ""}
            ${linked.length ? `<p class="muted">이어 둔 루틴: ${linked.map(escapeHtml).join(", ")}</p>` : ""}
            ${timeLogs.length ? `<p><strong>쓴 시간</strong> 누적 ${formatMinutes(totalMinutes)} · 최근 4주 ${formatMinutes(recentGoalMinutes(timeLogs))}</p>
            <ul class="muted">${timeLogs.slice(0, 5).map((log) => `<li>${escapeHtml(formatDate(log.loggedAt))} · ${formatMinutes(log.minutes)}${log.note ? ` — ${escapeHtml(log.note)}` : ""}</li>`).join("")}</ul>
            ${timeLogs.length > 5 ? `<p class="muted">시간 기록 ${timeLogs.length - 5}개 더</p>` : ""}` : ""}
            ${memos.length ? `<ul class="muted">${memos.slice(0, 5).map((memo) => `<li>${escapeHtml(formatDate(memo.createdAt))} — ${escapeHtml(memo.body)}</li>`).join("")}</ul>` : ""}
            ${memos.length > 5 ? `<p class="muted">되새긴 기록 ${memos.length - 5}개 더</p>` : ""}
            <form class="formGrid" data-form="contentMemo">
              <input type="hidden" name="contentItemId" value="${item.id}">
              <div class="field full">
                <label for="goalMemo-${item.id}">되새기기</label>
                <textarea id="goalMemo-${item.id}" name="body" required placeholder="한 줄이면 충분합니다"></textarea>
              </div>
              <div class="actions field full">
                <button type="submit">남기기</button>
                <button type="button" data-action="edit-content" data-id="${item.id}">고치기</button>
                <button type="button" data-action="delete-goal" data-id="${item.id}">지우기</button>
              </div>
            </form>
          </article>`;
        }).join("") : empty(`아직 적어 둔 ${labelForType(type)}이(가) 없습니다.`)}
      </div>`;
  };
  app.innerHTML = `
    <section class="grid two">
      <form class="panel" data-form="goal">
        <h2>${editing.id ? "고치기" : "적기"}</h2>
        <p class="muted">되고 싶은 나, 이루고 싶은 것, 닮고 싶은 사람. 기한이나 목표치로 재지 않고 되새기며 따라갑니다. 목표에 들인 시간은 앱에서 남깁니다.</p>
        <div class="formGrid">
          <div class="field full">
            <label for="goalType">종류</label>
            <select id="goalType" name="type">
              ${goalTypes.map((type) => `<option value="${type}" ${(editing.type || "VISION") === type ? "selected" : ""}>${labelForType(type)}</option>`).join("")}
            </select>
          </div>
          <div class="field full">
            <label for="goalTitle">제목</label>
            <input id="goalTitle" name="title" value="${attr(editing.title)}" placeholder="예: 아침을 지배하는 사람" required>
          </div>
          <div class="field full">
            <label for="goalBody">설명 (선택)</label>
            <textarea id="goalBody" name="body" placeholder="그 모습은 어떤지, 왜 이루고 싶은지, 닮고 싶은 점">${escapeHtml(editing.body)}</textarea>
          </div>
        </div>
        <div class="actions" style="margin-top:14px">
          <button class="primary" type="submit">저장</button>
          ${editing.id ? `<button type="button" data-action="cancel-content">취소</button>` : ""}
        </div>
      </form>
      <section>
        ${goalTypes.map(section).join("")}
      </section>
    </section>
  `;
}

/**
 * 행복 탭 — 행복한 순간과 좋아하는 것(사용자가 정함, 2026-11-12). 보기만 합니다. 적고 잇는 것은 앱(보관함 → 행복)에서 합니다.
 *
 * 순간 옆의 "♡"는 직접 이은 줄(recordLinks)입니다. 좋아하는 것의 순간 수는 이어 두었거나 순간의 글에 이름이 나온 것으로
 * 앱 `Happy.momentCounts`와 같은 규칙입니다(이름 견주기는 `mentions` — 앱 `Mentions`).
 */
function renderHappy() {
  const items = state.snapshot.items;
  const links = state.snapshot.recordLinks || [];
  const moments = items.filter((item) => item.type === "HAPPY_MOMENT").sort((a, b) => b.createdAt - a.createdAt);
  const likes = items.filter((item) => item.type === "LIKE");
  const likeBySyncId = new Map(likes.map((like) => [like.syncId, like]));
  const linkedLikes = (moment) => linkedSyncIds(links, "CONTENT_ITEM", moment.syncId)
    .map((syncId) => likeBySyncId.get(syncId))
    .filter(Boolean);
  const momentCount = (like) => {
    const linked = new Set(linkedSyncIds(links, "CONTENT_ITEM", like.syncId));
    return moments.filter((moment) => linked.has(moment.syncId) || mentions(`${moment.title}\n${moment.body}`, like.title)).length;
  };
  const days = new Map();
  for (const moment of moments) {
    const day = localDay(moment.createdAt);
    if (!days.has(day)) days.set(day, []);
    days.get(day).push(moment);
  }
  const groups = likeGroups(likes);
  app.innerHTML = `
    <section class="grid two">
      <section>
        <h2 class="sectionTitle">행복한 순간 ${moments.length}개</h2>
        <p class="meta">적고 잇는 것은 앱(보관함 → 행복)에서 합니다.</p>
        <div class="itemList">
          ${moments.length ? [...days].map(([day, dayMoments]) => `
            <article class="item">
              <h3>${escapeHtml(day)}</h3>
              ${dayMoments.map((moment) => {
                const liked = linkedLikes(moment);
                return `
                <div>
                  <p style="white-space:pre-wrap;overflow-wrap:anywhere">${escapeHtml(moment.body || moment.title)}</p>
                  ${liked.length ? `<p class="muted">♡ ${liked.map((like) => escapeHtml(like.title)).join(" · ")}</p>` : ""}
                  ${(moment.imageUris || []).length ? `<div class="attachmentGrid">${moment.imageUris.map(attachmentMedia).join("")}</div>` : ""}
                </div>`;
              }).join("")}
            </article>`).join("") : empty("아직 적어 둔 순간이 없습니다.")}
        </div>
      </section>
      <section>
        <h2 class="sectionTitle">좋아하는 것 ${likes.length}개</h2>
        <div class="itemList">
          ${groups.length ? groups.map(([category, group]) => `
            <article class="item">
              <h3>${escapeHtml(category || "갈래 없음")}</h3>
              <ul>${group.map((like) => {
                const count = momentCount(like);
                return `<li><strong>${escapeHtml(like.title)}</strong>${like.body ? ` — ${escapeHtml(like.body)}` : ""}${count ? ` <span class="muted">· 행복한 순간 ${count}개</span>` : ""}</li>`;
              }).join("")}</ul>
            </article>`).join("") : empty("아직 적어 둔 좋아하는 것이 없습니다.")}
        </div>
      </section>
    </section>
  `;
  hydrateAttachments();
}

/** [kind, syncId] 기록과 이어진 기록들의 syncId. 줄에는 방향이 없습니다(앱 `RecordLinks.linkedTo`). */
function linkedSyncIds(links, kind, syncId) {
  const result = [];
  for (const link of links) {
    if (link.fromKind === kind && link.fromSyncId === syncId) result.push(link.toSyncId);
    else if (link.toKind === kind && link.toSyncId === syncId) result.push(link.fromSyncId);
  }
  return [...new Set(result)];
}

/** 이름을 견주는 꼴 — 띄어쓰기를 지우고 소문자로(앱 `Mentions.key`와 같게). */
function mentionKey(value) {
  return String(value || "").replace(/\s+/g, "").toLowerCase();
}

/** 글에 그 이름이 나왔는지. 두 글자보다 짧은 이름은 보지 않습니다(앱 `Mentions.contains`와 같게). */
function mentions(textValue, name) {
  const needle = mentionKey(name);
  return needle.length >= 2 && mentionKey(textValue).includes(needle);
}

/** 갈래별로 묶은 좋아하는 것 — 정해 둔 갈래 차례, 직접 적은 갈래는 글자 차례, 갈래 없음은 맨 뒤(앱 `Happy.groupLikes`). */
function likeGroups(likes) {
  const groups = new Map();
  for (const like of likes) {
    const key = String(like.category || "").trim();
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(like);
  }
  const compareText = (a, b) => (a < b ? -1 : a > b ? 1 : 0);
  const rank = (key) => (likeCategories.includes(key) ? likeCategories.indexOf(key) : Number.MAX_SAFE_INTEGER);
  return [...groups.keys()]
    .sort((a, b) => Number(a === "") - Number(b === "") || rank(a) - rank(b) || compareText(a, b))
    .map((key) => [key, groups.get(key).sort((a, b) => compareText(String(a.title), String(b.title)))]);
}

/** 그 시각의 날짜(이 컴퓨터의 시간대). 행복한 순간은 만든 때가 그 순간의 날입니다(앱 `Happy.dateOf`). */
function localDay(timestamp) {
  const date = new Date(timestamp || 0);
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`;
}

/*
 * ---------- 지도 탭 — 기분 지도와 관계도(기록 연결 3단계, 사용자가 고름, 2026-12-09) ----------
 *
 * 기분 지도는 앱 `MoodMap`의 웹 판입니다. 고른 기분(또는 행복한 순간)이 있었던 날에 평소보다 자주/덜 한 것을 봅니다 — 한 것만 세고,
 * 날이 적으면 견주지 않고, 일기 글은 훑지 않습니다. 셈을 바꾸면 앱과 함께 바꿉니다(`MoodMapTest`와 web.test.mjs "기분 지도").
 * 관계도는 앱 `RecordIndex.connectionsOf`(직접 이은 것 + 이름이 나온 곳)와 같은 규칙으로 바깥 라이브러리 없이 SVG로 그립니다.
 * 둘 다 보기만 합니다. 잇고 푸는 것은 앱에서 합니다.
 */
const moodMapMinDays = 3;
const moodMapMinGap = 0.1;
const moodMapMinFactDays = 2;
/** 웹은 기기의 목표 걸음 수를 모릅니다. 앱의 기본(5,000)으로 셉니다(다 걸은 걷기는 언제나 걸은 날). */
const webWalkGoalSteps = 5000;

function moodMapPicks() {
  return [{ key: "MOMENT", label: "행복한 순간" }, ...moodOptions.map((option) => ({ key: option.code, label: `${option.emoji} ${option.label}` }))];
}

/** 날마다 한 것·있었던 기분·행복한 순간과 그 순간의 좋아하는 것(앱 `MoodMap.days`). */
function moodMapDays(snap) {
  const moods = new Map();
  const addMood = (day, code) => {
    if (!day || !moodOptions.some((option) => option.code === code)) return;
    if (!moods.has(day)) moods.set(day, new Set());
    moods.get(day).add(code);
  };
  for (const diary of snap.diaries || []) addMood(diary.entryDate, diary.mood);
  for (const log of snap.moodLogs || []) addMood(log.entryDate, log.mood);

  const facts = new Map();
  const add = (day, key) => {
    if (!day) return;
    if (!facts.has(day)) facts.set(day, new Set());
    facts.get(day).add(key);
  };
  const labels = new Map([["walk", "걷기"], ["reading", "책 읽기"], ["todo", "할 일 끝냄"], ["diary", "일기 씀"], ["moment", "행복한 순간 남김"]]);
  const routineTitles = new Map((snap.routines || []).map((routine) => [routine.syncId, routine.title]));
  for (const check of snap.routineChecks || []) {
    const id = check.routineSyncId || String(check.routineTitle || "").trim();
    if (!id) continue;
    const key = `routine:${id}`;
    if (!labels.has(key)) labels.set(key, routineTitles.get(check.routineSyncId) || check.routineTitle);
    add(dayIso(check.checkedAt), key);
  }
  for (const [day, entry] of walkDays(snap.stepCounts || [], snap.walks || [])) {
    if (entry.walks.length || entry.steps >= webWalkGoalSteps) add(day, "walk");
  }
  for (const log of snap.bookReadingLogs || []) add(log.readDate, "reading");
  for (const todo of snap.todos || []) if (Number(todo.doneAt) > 0) add(dayIso(todo.doneAt), "todo");
  for (const diary of snap.diaries || []) add(diary.entryDate, "diary");

  const items = snap.items || [];
  const likes = items.filter((item) => item.type === "LIKE");
  const likeIds = new Set(likes.map((like) => like.syncId));
  const momentDays = new Set();
  const likesByDay = new Map();
  for (const moment of items.filter((item) => item.type === "HAPPY_MOMENT")) {
    const day = localDay(moment.createdAt);
    momentDays.add(day);
    add(day, "moment");
    const present = linkedSyncIds(snap.recordLinks || [], "CONTENT_ITEM", moment.syncId).filter((id) => likeIds.has(id));
    for (const like of likes) if (mentions(moment.body, like.title)) present.push(like.syncId);
    if (!present.length) continue;
    if (!likesByDay.has(day)) likesByDay.set(day, new Set());
    for (const id of present) likesByDay.get(day).add(id);
  }
  return {
    facts,
    moods,
    momentDays,
    likesByDay,
    labels,
    likeNames: new Map(likes.map((like) => [like.syncId, like.title])),
    base: new Set([...moods.keys(), ...momentDays]),
  };
}

function moodMapPickedDays(days, key) {
  if (key === "MOMENT") return new Set(days.momentDays);
  return new Set([...days.moods].filter(([, set]) => set.has(key)).map(([day]) => day));
}

/** 고른 것의 보고(앱 `MoodMap.report`). 비율은 0~1. */
function moodMapReport(days, key) {
  const picked = moodMapPickedDays(days, key);
  const base = days.base;
  const dates = [...picked].sort().reverse();
  const likeCounts = new Map();
  for (const day of picked) for (const id of days.likesByDay.get(day) || []) likeCounts.set(id, (likeCounts.get(id) || 0) + 1);
  const likes = [...likeCounts]
    .filter(([id]) => days.likeNames.has(id))
    .map(([id, count]) => ({ syncId: id, name: days.likeNames.get(id), days: count }))
    .sort((a, b) => b.days - a.days || (a.name < b.name ? -1 : a.name > b.name ? 1 : 0))
    .slice(0, 6);
  const enoughDays = dates.length >= moodMapMinDays && base.size - dates.length >= moodMapMinDays;
  const report = { key, dates, baseDayCount: base.size, more: [], less: [], likes, enoughDays };
  if (!enoughDays) return report;
  const factors = [];
  for (const [factKey, label] of days.labels) {
    if (key === "MOMENT" && factKey === "moment") continue;
    const has = (day) => (days.facts.get(day) || new Set()).has(factKey);
    const inPicked = [...picked].filter(has).length;
    const inBase = [...base].filter(has).length;
    if (inPicked < moodMapMinFactDays && inBase < moodMapMinFactDays) continue;
    const rate = inPicked / picked.size;
    const baseRate = inBase / base.size;
    factors.push({ key: factKey, label, days: inPicked, rate, baseDays: inBase, baseRate, gap: rate - baseRate });
  }
  const order = (a, b) => Math.abs(b.gap) - Math.abs(a.gap) || (a.label < b.label ? -1 : a.label > b.label ? 1 : 0);
  report.more = factors.filter((f) => f.gap >= moodMapMinGap && f.days >= moodMapMinFactDays).sort(order).slice(0, 6);
  report.less = factors.filter((f) => f.gap <= -moodMapMinGap).sort(order).slice(0, 4);
  return report;
}

function moodMapPercent(rate) {
  return `${Math.round(rate * 100)}%`;
}

/** 기록 하나의 열쇠 — 종류와 syncId(앱 `RecordRef`). */
function recordKey(kind, syncId) {
  return `${kind}:${syncId}`;
}

/** 이을 수 있는 기록과 이름·글(앱 `RecordIndex`). 이름이 나온 곳은 좋아하는 것·롤모델·책·루틴의 이름만 봅니다. */
function webRecordIndex(snap) {
  const records = new Map();
  const texts = new Map();
  const names = new Map();
  const put = (kind, syncId, label, title, time, text, name) => {
    if (!syncId) return;
    const key = recordKey(kind, syncId);
    records.set(key, { key, kind, syncId, label, title: String(title || "").trim() || label, time: Number(time) || 0 });
    if (text) texts.set(key, mentionKey(text));
    if (name) names.set(key, name);
  };
  for (const item of snap.items || []) {
    const text = item.type === "HAPPY_MOMENT" ? item.body : `${item.title || ""}\n${item.body || ""}`;
    const name = item.type === "LIKE" || item.type === "ROLE_MODEL" ? item.title : "";
    put("CONTENT_ITEM", item.syncId, labelForType(item.type), item.title || String(item.body || "").slice(0, 30), item.createdAt, text, name);
  }
  for (const diary of snap.diaries || []) {
    put("DIARY", diary.syncId, "일기", diary.title || diaryDisplayTitle(diary), Date.parse(`${diary.entryDate}T00:00:00`) || diary.createdAt,
      [diary.title, diary.body, ...(diary.answers || [])].join("\n"), "");
  }
  for (const book of snap.books || []) put("BOOK", book.syncId, "책", book.title, book.createdAt, [book.title, book.note, book.review].join("\n"), book.title);
  for (const routine of snap.routines || []) put("ROUTINE", routine.syncId, "루틴", routine.title, routine.createdAt, [routine.title, routine.note].join("\n"), routine.title);
  for (const todo of snap.todos || []) put("TODO", todo.syncId, "할 일", todo.title, todo.createdAt, [todo.title, todo.note].join("\n"), "");
  for (const walk of snap.walks || []) {
    if (!(Number(walk.endedAt) > 0)) continue;
    put("WALK", walk.syncId, "걷기", `${walkLocalDate(walk.startedAt)} 걷기 · ${formatWalkDistance(Number(walk.distanceMeters) || 0)}`, walk.startedAt, "", "");
  }
  return { records, texts, names };
}

/** 줄에 방향이 없는 이은 기록의 열쇠들. */
function linkedRecordKeys(links, key) {
  const result = new Set();
  for (const link of links || []) {
    const from = recordKey(link.fromKind, link.fromSyncId);
    const to = recordKey(link.toKind, link.toSyncId);
    if (from === key) result.add(to);
    else if (to === key) result.add(from);
  }
  return [...result];
}

/** 한 기록의 이어진 기록(앱 `RecordIndex.connectionsOf`). 지운 기록을 가리키는 줄은 빼고 보여 줍니다. */
function webConnectionsOf(index, links, key) {
  const direct = linkedRecordKeys(links, key).map((other) => index.records.get(other)).filter(Boolean);
  const skip = new Set([key, ...direct.map((record) => record.key)]);
  const mentioned = new Map();
  const text = index.texts.get(key);
  if (text) {
    for (const [other, name] of index.names) {
      const needle = mentionKey(name);
      if (!skip.has(other) && needle.length >= 2 && text.includes(needle) && index.records.has(other)) mentioned.set(other, index.records.get(other));
    }
  }
  const ownName = mentionKey(index.names.get(key));
  if (ownName.length >= 2) {
    for (const [other, otherText] of index.texts) {
      if (!skip.has(other) && !mentioned.has(other) && otherText.includes(ownName) && index.records.has(other)) mentioned.set(other, index.records.get(other));
    }
  }
  return { direct, mentions: [...mentioned.values()].sort((a, b) => b.time - a.time) };
}

/** 관계도의 줄 — 직접 이은 것과 이름이 나온 곳, 방향 없이 한 번씩(앱 `RecordGraph`). */
function webGraphEdges(index, links) {
  const edges = new Map();
  const addEdge = (a, b, direct) => {
    if (a === b || !index.records.has(a) || !index.records.has(b)) return;
    const id = a < b ? `${a}|${b}` : `${b}|${a}`;
    if (!edges.has(id) || direct) edges.set(id, { a, b, direct });
  };
  for (const link of links || []) addEdge(recordKey(link.fromKind, link.fromSyncId), recordKey(link.toKind, link.toSyncId), true);
  for (const [owner, text] of index.texts) {
    for (const [other, name] of index.names) {
      const needle = mentionKey(name);
      if (owner !== other && needle.length >= 2 && text.includes(needle)) addEdge(owner, other, false);
    }
  }
  return [...edges.values()];
}

const graphKindColors = { CONTENT_ITEM: "#1f6f78", DIARY: "#8a5cb8", BOOK: "#b07a2a", ROUTINE: "#2f7d52", TODO: "#c2582f", WALK: "#4a7bd0" };
const graphNodeLimit = 160;

/** 연결이 있는 기록만, 연결이 많은 차례로 [graphNodeLimit]개까지 놓고 힘으로 자리를 잡습니다(같은 기록이면 늘 같은 그림). */
function webGraphLayout(index, edges) {
  const degree = new Map();
  for (const edge of edges) {
    degree.set(edge.a, (degree.get(edge.a) || 0) + 1);
    degree.set(edge.b, (degree.get(edge.b) || 0) + 1);
  }
  const keys = [...degree.keys()].sort((a, b) => degree.get(b) - degree.get(a) || (a < b ? -1 : 1)).slice(0, graphNodeLimit);
  const kept = new Set(keys);
  const shown = edges.filter((edge) => kept.has(edge.a) && kept.has(edge.b));
  const width = 800;
  const height = 560;
  const pos = new Map(keys.map((key, i) => {
    const angle = (i / Math.max(1, keys.length)) * Math.PI * 2;
    const radius = 120 + (i % 7) * 25;
    return [key, { x: width / 2 + Math.cos(angle) * radius, y: height / 2 + Math.sin(angle) * radius }];
  }));
  const k = Math.sqrt((width * height) / Math.max(1, keys.length)) * 0.6;
  for (let step = 0; step < 160; step += 1) {
    const move = new Map(keys.map((key) => [key, { x: 0, y: 0 }]));
    for (let i = 0; i < keys.length; i += 1) {
      for (let j = i + 1; j < keys.length; j += 1) {
        const p = pos.get(keys[i]);
        const q = pos.get(keys[j]);
        const dx = p.x - q.x || 0.01;
        const dy = p.y - q.y || 0.01;
        const dist = Math.max(1, Math.hypot(dx, dy));
        const force = (k * k) / dist;
        move.get(keys[i]).x += (dx / dist) * force;
        move.get(keys[i]).y += (dy / dist) * force;
        move.get(keys[j]).x -= (dx / dist) * force;
        move.get(keys[j]).y -= (dy / dist) * force;
      }
    }
    for (const edge of shown) {
      const p = pos.get(edge.a);
      const q = pos.get(edge.b);
      const dx = p.x - q.x;
      const dy = p.y - q.y;
      const dist = Math.max(1, Math.hypot(dx, dy));
      const force = (dist * dist) / k;
      move.get(edge.a).x -= (dx / dist) * force;
      move.get(edge.a).y -= (dy / dist) * force;
      move.get(edge.b).x += (dx / dist) * force;
      move.get(edge.b).y += (dy / dist) * force;
    }
    const temperature = 40 * (1 - step / 160) + 1;
    for (const key of keys) {
      const p = pos.get(key);
      const m = move.get(key);
      const length = Math.max(1, Math.hypot(m.x, m.y));
      p.x = Math.min(width - 20, Math.max(20, p.x + (m.x / length) * Math.min(length, temperature)));
      p.y = Math.min(height - 20, Math.max(20, p.y + (m.y / length) * Math.min(length, temperature)));
    }
  }
  return { keys, edges: shown, pos, degree, width, height, total: degree.size };
}

function renderMap() {
  const view = state.mapView === "graph" ? "graph" : "mood";
  app.innerHTML = `
    <section class="panel">
      <div class="chips">
        <button type="button" class="chip ${view === "mood" ? "active" : ""}" data-action="map-view" data-view="mood">기분 지도</button>
        <button type="button" class="chip ${view === "graph" ? "active" : ""}" data-action="map-view" data-view="graph">관계도</button>
      </div>
      <p class="muted">보기만 합니다. 기분을 찍고 기록을 잇는 것은 앱에서 합니다.</p>
    </section>
    ${view === "mood" ? moodMapSection() : graphSection()}
  `;
}

function moodMapSection() {
  const days = moodMapDays(state.snapshot);
  const key = state.mapPick || "MOMENT";
  const picks = moodMapPicks();
  const pick = picks.find((option) => option.key === key) || picks[0];
  const report = moodMapReport(days, pick.key);
  const chips = picks.map((option) => {
    const count = moodMapPickedDays(days, option.key).size;
    return `<button type="button" class="chip ${option.key === pick.key ? "active" : ""}" data-action="map-pick" data-key="${attr(option.key)}">${option.key === "MOMENT" ? "♡ " : ""}${escapeHtml(option.label)} ${count}</button>`;
  }).join("");
  if (!days.base.size) {
    return `<section class="panel" style="margin-top:16px"><div class="chips">${chips}</div>${empty("아직 견줄 날이 없습니다. 앱에서 기분을 찍거나 행복한 순간을 남겨 보세요.")}</section>`;
  }
  const title = pick.key === "MOMENT" ? `♡ 행복한 순간을 남긴 날 · ${report.dates.length}일` : `${pick.label}이 있었던 날 · ${report.dates.length}일`;
  const factorRows = (list, up) => list.map((factor) => `
    <tr data-factor="${attr(factor.key)}">
      <td>${escapeHtml(factor.label)}</td>
      <td>${factor.days}일 ${moodMapPercent(factor.rate)} / ${moodMapPercent(factor.baseRate)} ${up ? "↑" : "↓"}</td>
    </tr>`).join("");
  return `
    <section class="panel" style="margin-top:16px">
      <p class="muted">행복한 순간이나 기분을 고르면, 그런 날 평소보다 자주 한 것과 덜 한 것을 보여 줍니다. 함께 있었던 것일 뿐 원인은 아닙니다.</p>
      <div class="chips">${chips}</div>
      <h2 style="margin-top:14px">${escapeHtml(title)}</h2>
      <p class="muted">평소(기분이나 행복한 순간을 남긴 날) ${report.baseDayCount}일과 견줍니다.</p>
      ${report.enoughDays ? "" : `<p>${report.dates.length < moodMapMinDays ? `아직 날이 적어요. 그런 날이 ${moodMapMinDays}일은 쌓여야 견줍니다.` : `견줄 다른 날이 아직 적어요. 다른 날이 ${moodMapMinDays}일은 있어야 견줍니다.`}</p>`}
      ${report.enoughDays && !report.more.length && !report.less.length ? "<p>평소와 크게 다른 것은 없었습니다.</p>" : ""}
      ${report.more.length ? `<h3>그런 날 자주 한 것 <span class="muted">그날 / 평소</span></h3><table class="moodMapTable">${factorRows(report.more, true)}</table>` : ""}
      ${report.less.length ? `<h3>그런 날 덜 한 것 <span class="muted">그날 / 평소</span></h3><table class="moodMapTable">${factorRows(report.less, false)}</table>` : ""}
      ${report.dates.length ? `<h3>그날 순간에 있었던 좋아하는 것</h3><p>${report.likes.length ? report.likes.map((like) => `♡ ${escapeHtml(like.name)} ${like.days}일`).join(" · ") : '<span class="muted">없음</span>'}</p>` : ""}
      ${report.dates.length ? `<details><summary>그 날들 보기 (${report.dates.length}일)</summary><p>${report.dates.slice(0, 120).map(escapeHtml).join(" · ")}</p></details>` : ""}
    </section>`;
}

function graphSection() {
  const index = webRecordIndex(state.snapshot);
  const links = state.snapshot.recordLinks || [];
  const layout = webGraphLayout(index, webGraphEdges(index, links));
  const focus = index.records.has(state.mapFocus) ? state.mapFocus : null;
  const near = new Set(focus ? [focus, ...linkedRecordKeys(links, focus)] : []);
  if (focus) for (const edge of layout.edges) if (edge.a === focus || edge.b === focus) { near.add(edge.a); near.add(edge.b); }
  const lines = layout.edges.map((edge) => {
    const p = layout.pos.get(edge.a);
    const q = layout.pos.get(edge.b);
    const lit = focus && (edge.a === focus || edge.b === focus);
    return `<line x1="${p.x.toFixed(1)}" y1="${p.y.toFixed(1)}" x2="${q.x.toFixed(1)}" y2="${q.y.toFixed(1)}" stroke="${lit ? "#f28c52" : "#c9d1cc"}" stroke-width="${lit ? 2.2 : 1}"${edge.direct ? "" : ' stroke-dasharray="4 3"'} />`;
  }).join("");
  const nodes = layout.keys.map((key) => {
    const record = index.records.get(key);
    const p = layout.pos.get(key);
    const radius = Math.min(14, 5 + Math.sqrt(layout.degree.get(key) || 1) * 2);
    const dim = focus && !near.has(key) ? ' opacity="0.3"' : "";
    return `<g data-action="map-focus" data-ref="${attr(key)}" style="cursor:pointer"${dim}><circle cx="${p.x.toFixed(1)}" cy="${p.y.toFixed(1)}" r="${radius.toFixed(1)}" fill="${graphKindColors[record.kind] || "#68736e"}" stroke="${key === focus ? "#202421" : "#fff"}" stroke-width="2"><title>${escapeHtml(`${record.label} · ${record.title}`)}</title></circle></g>`;
  }).join("");
  const top = layout.keys.slice(0, 20).map((key) => {
    const record = index.records.get(key);
    return `<button type="button" class="chip ${key === focus ? "active" : ""}" data-action="map-focus" data-ref="${attr(key)}">${escapeHtml(record.label)} · ${escapeHtml(record.title.slice(0, 24))} ${layout.degree.get(key)}</button>`;
  }).join("");
  const legend = Object.entries({ CONTENT_ITEM: "보관함", DIARY: "일기", BOOK: "책", ROUTINE: "루틴", TODO: "할 일", WALK: "걷기" })
    .map(([kind, label]) => `<span class="muted"><span style="color:${graphKindColors[kind]}">●</span> ${label}</span>`).join(" ");
  let focusPanel = "";
  if (focus) {
    const record = index.records.get(focus);
    const connections = webConnectionsOf(index, links, focus);
    const row = (other) => `<li><button type="button" class="chip" data-action="map-focus" data-ref="${attr(other.key)}">${escapeHtml(other.label)} · ${escapeHtml(other.title)}</button></li>`;
    focusPanel = `
      <section class="panel" style="margin-top:16px" data-focus="${attr(focus)}">
        <h2>${escapeHtml(record.label)} · ${escapeHtml(record.title)} — 이어진 기록</h2>
        ${connections.direct.length ? `<h3>직접 이은 것</h3><ul>${connections.direct.map(row).join("")}</ul>` : ""}
        ${connections.mentions.length ? `<h3>이름이 나온 곳</h3><ul>${connections.mentions.slice(0, 30).map(row).join("")}</ul>` : ""}
        ${connections.direct.length || connections.mentions.length ? "" : '<p class="muted">이어진 기록이 없습니다.</p>'}
      </section>`;
  }
  if (!layout.keys.length) {
    return `<section class="panel" style="margin-top:16px">${empty("아직 이어진 기록이 없습니다. 앱의 상세 화면에서 '기록 잇기'로 이어 보세요.")}</section>`;
  }
  return `
    <section class="panel" style="margin-top:16px">
      <h2>관계도 · 이어진 기록 ${layout.total}개${layout.total > layout.keys.length ? ` 가운데 연결이 많은 ${layout.keys.length}개` : ""}</h2>
      <p>${legend} <span class="muted">— 실선은 직접 이은 것, 점선은 이름이 나온 곳</span></p>
      <svg class="recordGraph" viewBox="0 0 ${layout.width} ${layout.height}" role="img" aria-label="기록 관계도">${lines}${nodes}</svg>
      <h3>연결이 많은 기록</h3>
      <div class="chips">${top}</div>
    </section>
    ${focusPanel}`;
}

function renderPrinciples() {
  const items = state.snapshot.items.filter(item => item.type === "PRINCIPLE")
    .sort((a, b) => b.createdAt - a.createdAt);
  const editing = findById(items, state.editingContentId) || {};
  app.innerHTML = `
    <section class="grid two">
      <form class="panel" data-form="principle">
        <h2>${editing.id ? "원칙 수정" : "원칙 추가"}</h2>
        <p class="muted">지키기로 한 기준을 적어 두세요. 지킨 날을 세지 않습니다.</p>
        <div class="formGrid">
          <div class="field full">
            <label for="principleTitle">원칙</label>
            <input id="principleTitle" name="title" value="${attr(editing.title)}" placeholder="예: 화가 난 채로 답하지 않는다" required>
          </div>
          <div class="field full">
            <label for="principleMemo">이유 (선택)</label>
            <textarea id="principleMemo" name="body" placeholder="왜 그렇게 정했는지">${escapeHtml(editing.body)}</textarea>
          </div>
        </div>
        <div class="actions" style="margin-top:14px">
          <button class="primary" type="submit">저장</button>
          ${editing.id ? `<button type="button" data-action="cancel-content">취소</button>` : ""}
        </div>
      </form>
      <section>
        <h2 class="sectionTitle">원칙 ${items.length}개</h2>
        <div class="itemList">
          ${items.length ? items.map(item => `
            <article class="item">
              <h3>${escapeHtml(item.title)}</h3>
              ${item.body ? `<p style="white-space:pre-wrap;overflow-wrap:anywhere">${escapeHtml(item.body)}</p>` : ""}
              <div class="actions">
                <button type="button" data-action="edit-content" data-id="${item.id}">수정</button>
                <button type="button" data-action="delete-principle" data-id="${item.id}">삭제</button>
              </div>
            </article>`).join("") : empty("아직 적어 둔 원칙이 없습니다. 흔들릴 때 다시 읽고 싶은 문장을 하나 적어 보세요.")}
        </div>
      </section>
    </section>
  `;
}

function renderTodos() {
  const editing = findById(state.snapshot.todos, state.editingTodoId) || {};
  const today = todayIso();
  const groups = groupTodos(state.snapshot.todos, today);
  app.innerHTML = `
    <section class="grid two">
      <form class="panel" data-form="todo">
        <h2>${editing.id ? "할 일 수정" : "할 일 추가"}</h2>
        <div class="formGrid">
          <div class="field full">
            <label for="todoTitle">할 일</label>
            <input id="todoTitle" name="title" value="${attr(editing.title)}" required>
          </div>
          <div class="field">
            <label for="todoDueDate">마감 날짜</label>
            <input id="todoDueDate" name="dueDate" type="date" value="${attr(editing.dueDate || "")}">
          </div>
          <div class="field">
            <label for="todoRemindAt">알람</label>
            <input id="todoRemindAt" name="remindAt" type="datetime-local" value="${attr(toLocalInput(editing.remindAt))}">
          </div>
          <div class="field full">
            <label for="todoNote">메모</label>
            <textarea id="todoNote" name="note">${escapeHtml(editing.note)}</textarea>
          </div>
        </div>
        <p class="hint">알람은 기기에서 울립니다. 여기서 시각만 정해 두면 다음 동기화에 기기가 예약합니다.</p>
        <div class="actions" style="margin-top:14px">
          <button class="primary" type="submit">${editing.id ? "수정 완료" : "저장"}</button>
          ${editing.id ? `<button type="button" data-action="cancel-todo">취소</button>` : ""}
        </div>
      </form>
      <section>
        ${todoGroup(`지난 일 ${groups.overdue.length}개`, groups.overdue, today)}
        ${todoGroup(`오늘 ${groups.today.length}개`, groups.today, today)}
        ${todoGroup(`예정 ${groups.upcoming.length}개`, groups.upcoming, today)}
        ${todoGroup(`언젠가 ${groups.someday.length}개`, groups.someday, today)}
        ${todoGroup(`끝낸 일 ${groups.done.length}개`, groups.done, today)}
        ${state.snapshot.todos.length ? "" : empty("저장된 할 일이 없습니다.")}
      </section>
    </section>
  `;
  hydrateAttachments();
}

function todoGroup(title, todos, today) {
  if (!todos.length) return "";
  return `
    <h2 class="sectionTitle">${escapeHtml(title)}</h2>
    <div class="itemList">${todos.map((todo) => todoCard(todo, today)).join("")}</div>
  `;
}

/**
 * 앱의 오늘 화면과 같은 묶음입니다.
 *
 * 못 끝낸 지난 일을 오늘에 그냥 섞으면 며칠만 밀려도 목록을 읽을 수 없고,
 * 아예 안 보이면 밀린 일을 영영 놓칩니다. 그래서 따로 모읍니다.
 */
function groupTodos(todos, today) {
  // 마감일이 없는 할 일도 있습니다("언젠가"). 날짜로 견주기 전에 먼저 갈라 놓지 않으면
  // 빈 문자열이 어떤 날짜보다도 작아서 지난 일에 섞입니다.
  const groups = { overdue: [], today: [], upcoming: [], someday: [], done: [] };
  for (const todo of todos) {
    if (todo.doneAt) groups.done.push(todo);
    else if (!todo.dueDate) groups.someday.push(todo);
    else if (todo.dueDate < today) groups.overdue.push(todo);
    else if (todo.dueDate === today) groups.today.push(todo);
    else groups.upcoming.push(todo);
  }
  return groups;
}

function todoCard(todo, today) {
  const done = Boolean(todo.doneAt);
  const overdue = !done && Boolean(todo.dueDate) && todo.dueDate < today;
  // 붙여 둔 사진. 웹은 보기만 합니다 — 할 일에 사진을 붙이는 것은 앱에서(사용자가 정함, 2026-11-15).
  const photos = todo.imageUris || [];
  // 반복도 보기만 합니다 — 거는 것은 앱에서(사용자가 정함, 2026-11-19). 끝내면 서버가 다음 회차를 만듭니다.
  const repeat = todoRepeatLabel(todo.repeatRule, todo.dueDate);
  return `
    <article class="item">
      <div class="itemHeader">
        <div>
          <h3>${escapeHtml(todo.title)}</h3>
          <div class="meta">
            <span class="chip">${escapeHtml(todo.dueDate || "언젠가")}</span>
            ${repeat ? `<span class="chip">↻ ${escapeHtml(repeat)}</span>` : ""}
            ${overdue ? `<span class="chip danger">지남</span>` : ""}
            ${todo.remindAt ? `<span class="chip">알람 ${formatDate(todo.remindAt)}</span>` : ""}
            ${done ? `<span class="chip">완료 ${formatDate(todo.doneAt)}</span>` : ""}
          </div>
        </div>
        <button type="button" data-action="toggle-todo" data-id="${todo.id}">${done ? "되돌리기" : "완료"}</button>
      </div>
      ${todo.note ? `<p>${escapeHtml(todo.note)}</p>` : ""}
      ${photos.length ? `<div class="attachmentGrid">${photos.map(attachmentMedia).join("")}</div>` : ""}
      <div class="actions">
        <button type="button" data-action="edit-todo" data-id="${todo.id}">수정</button>
        <button class="danger" type="button" data-action="delete-todo" data-id="${todo.id}">삭제</button>
      </div>
    </article>
  `;
}

/**
 * 할 일 반복의 이름 — "매주 수요일" · "2주마다 목요일" · "매달 25일" · "매년 12월 25일". 앱 `TodoRepeats.label`과 같습니다.
 * 매주·2주마다의 요일은 그 할 일의 날짜에서 따옵니다. 읽을 수 없는 꼴이면 빈 글입니다.
 */
function todoRepeatLabel(rule, dueDate) {
  const raw = String(rule || "").trim();
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(dueDate || ""));
  const weekday = match
    ? ["일요일", "월요일", "화요일", "수요일", "목요일", "금요일", "토요일"][
      new Date(Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3]))).getUTCDay()
    ]
    : "";
  if (raw === "WEEKLY") return ["매주", weekday].filter(Boolean).join(" ");
  if (raw === "BIWEEKLY") return ["2주마다", weekday].filter(Boolean).join(" ");
  const monthly = /^MONTHLY:(\d{1,2})$/.exec(raw);
  if (monthly && Number(monthly[1]) >= 1 && Number(monthly[1]) <= 31) return `매달 ${Number(monthly[1])}일`;
  const yearly = /^YEARLY:(\d{2})-(\d{2})$/.exec(raw);
  if (yearly) {
    const [month, day] = [Number(yearly[1]), Number(yearly[2])];
    // 2월 29일은 받습니다(윤년 2024의 달 길이로 봅니다). 어느 해에도 없는 날은 읽지 않습니다.
    const longest = new Date(Date.UTC(2024, month, 0)).getUTCDate();
    if (month >= 1 && month <= 12 && day >= 1 && day <= longest) return `매년 ${month}월 ${day}일`;
  }
  return "";
}

function renderDiaries() {
  const editing = findById(state.snapshot.diaries, state.editingDiaryId) || {};
  const diaries = state.snapshot.diaries;
  app.innerHTML = `
    <section class="grid two">
      <form class="panel" data-form="diary">
        <h2>${editing.id ? "일기 수정" : "일기 쓰기"}</h2>
        <div class="formGrid">
          <div class="field">
            <label for="diaryEntryDate">날짜</label>
            <input id="diaryEntryDate" name="entryDate" type="date" value="${attr(editing.entryDate || todayIso())}" required>
          </div>
          <div class="field">
            <label for="diaryTitle">제목 (선택)</label>
            <input id="diaryTitle" name="title" value="${attr(editing.title)}">
          </div>
          <div class="field" id="diaryWeatherField">
            <label for="diaryWeather">오늘의 날씨</label>
            <select id="diaryWeather" name="weather">
              ${option("", "고르지 않음", editing.weather)}
              ${weatherOptions.map((item) => option(item.code, `${item.emoji} ${item.label}`, editing.weather)).join("")}
            </select>
          </div>
          <div class="field" id="diaryMoodField">
            <label for="diaryMood">오늘의 기분</label>
            <select id="diaryMood" name="mood">
              ${option("", "고르지 않음", editing.mood)}
              ${moodOptions.map((item) => option(item.code, `${item.emoji} ${item.label}`, editing.mood)).join("")}
            </select>
          </div>
          <div class="field">
            <label for="diaryKind">일기 종류</label>
            <select id="diaryKind" name="kind">
              ${diaryKinds.map((item) => option(item.code, item.label, state.diaryKind)).join("")}
            </select>
          </div>
          <div id="diaryPrompts" class="field full"></div>
          <div class="field full">
            <label for="diaryBody">${diaryPromptsOf(state.diaryKind).length ? "더 적고 싶은 말 (선택)" : "오늘 있었던 일"}</label>
            <textarea id="diaryBody" name="body">${escapeHtml(editing.body)}</textarea>
          </div>
          <div class="field full">
            <label for="diaryFiles">첨부</label>
            <input id="diaryFiles" type="file" multiple accept="image/*,video/*,audio/*">
          </div>
        </div>
        <div id="diaryAttachments" class="attachmentGrid"></div>
        <p class="hint">고르는 즉시 서버에 올라갑니다. 기기에서 붙인 첨부는 그 기기 안에 있어 여기서는 열리지 않습니다.</p>
        <div class="actions" style="margin-top:14px">
          <button class="primary" type="submit">${editing.id ? "수정 완료" : "저장"}</button>
          ${editing.id ? `<button type="button" data-action="cancel-diary">취소</button>` : ""}
        </div>
      </form>
      <section>
        <h2 class="sectionTitle">일기 ${diaries.length}개</h2>
        <div class="itemList">
          ${diaries.length ? diaries.map(diaryCard).join("") : empty("작성한 일기가 없습니다.")}
        </div>
      </section>
    </section>
  `;
  renderDiaryPromptsOnly();
  renderDiaryAttachmentsOnly();
  hydrateAttachments();
}

function diaryPromptsOf(kind) {
  return diaryKinds.find((item) => item.code === kind)?.prompts || [];
}

/**
 * 물음 칸만 다시 그립니다.
 *
 * 종류를 바꿀 때 폼 전체를 다시 그리면 쓰던 본문과 고른 날씨가 날아갑니다.
 * 적어 둔 답은 지우지 않습니다. 잘못 눌렀을 때 되돌릴 방법이 없어지기 때문입니다.
 */
function renderDiaryPromptsOnly() {
  const box = document.querySelector("#diaryPrompts");
  if (!box) return;
  const prompts = diaryPromptsOf(state.diaryKind);
  // 물음이 있는 날은 본문을 비워 두는 일이 흔해서, 안 적어도 된다고 알려 줍니다.
  const bodyLabel = document.querySelector('label[for="diaryBody"]');
  if (bodyLabel) bodyLabel.textContent = prompts.length ? "더 적고 싶은 말 (선택)" : "오늘 있었던 일";

  // 물음이 있는 일기에는 날씨·기분을 두지 않습니다. 앱과 같은 기준이어야 합니다.
  // 고른 값은 지우지 않아서 자유로 되돌리면 다시 보입니다.
  ["diaryWeatherField", "diaryMoodField"].forEach((id) => {
    const field = document.querySelector(`#${id}`);
    if (field) field.hidden = prompts.length > 0;
  });
  box.innerHTML = prompts
    .map(
      (prompt, index) => `
        <label for="diaryAnswer${index}">${escapeHtml(prompt)}</label>
        <textarea id="diaryAnswer${index}" data-answer-index="${index}" rows="2">${escapeHtml(
          state.diaryAnswers[index] || "",
        )}</textarea>
      `,
    )
    .join("");
}

function renderDiaryAttachmentsOnly() {
  const box = document.querySelector("#diaryAttachments");
  if (!box) return;
  const entries = [
    ...state.diaryUris.imageUris.map((uri) => ["imageUris", uri]),
    ...state.diaryUris.videoUris.map((uri) => ["videoUris", uri]),
    ...state.diaryUris.audioUris.map((uri) => ["audioUris", uri]),
  ];
  box.innerHTML = entries.map(([kind, uri]) => attachmentEditorCell(kind, uri)).join("");
  hydrateAttachments(box);
}

function attachmentEditorCell(kind, uri) {
  return `
    <figure class="attachment">
      ${attachmentMedia(uri)}
      <figcaption>
        <button class="danger" type="button" data-action="drop-attachment" data-kind="${attr(kind)}" data-uri="${attr(uri)}">
          빼기
        </button>
      </figcaption>
    </figure>
  `;
}

/**
 * 첨부 하나를 보여 주는 태그.
 *
 * 주소는 비워 두고 data-attachment만 답니다. 실제 주소는 hydrateAttachments가 끼웁니다.
 * 기기 안에 있는 첨부는 서버에 없으므로 열 수 없다고만 적습니다.
 */
function attachmentMedia(uri) {
  if (!String(uri).startsWith(attachmentScheme)) {
    return `<div class="attachmentMissing">기기 안 파일</div>`;
  }
  const id = String(uri).slice(attachmentScheme.length);
  const extension = id.split(".").pop();
  if (["mp4", "webm", "mov", "3gp"].includes(extension)) {
    return `<video data-attachment="${attr(id)}" controls preload="metadata"></video>`;
  }
  if (["mp3", "m4a", "aac", "ogg", "wav", "weba", "amr"].includes(extension)) {
    return `<audio data-attachment="${attr(id)}" controls preload="metadata"></audio>`;
  }
  return `<img data-attachment="${attr(id)}" alt="첨부한 사진" loading="lazy">`;
}

function diaryCard(diary) {
  const weather = findOption(weatherOptions, diary.weather);
  const mood = findOption(moodOptions, diary.mood);
  const attachments = attachmentSummary(diary);
  const kind = diaryKinds.find((item) => item.code === diary.kind);
  return `
    <article class="item">
      <div class="itemHeader">
        <div>
          <h3>${escapeHtml(diary.title || diaryDisplayTitle(diary))}</h3>
          <div class="meta">
            <span class="chip">${escapeHtml(diary.entryDate)}</span>
            ${kind && kind.prompts.length ? `<span class="chip">${escapeHtml(kind.label)} 일기</span>` : ""}
            ${weather ? `<span class="chip">${weather.emoji} ${escapeHtml(weather.label)}</span>` : ""}
            ${mood ? `<span class="chip">${mood.emoji} ${escapeHtml(mood.label)}</span>` : ""}
            ${attachments ? `<span class="chip">${escapeHtml(attachments)}</span>` : ""}
          </div>
        </div>
      </div>
      ${diaryAnswerList(diary)}
      ${diary.body ? `<p>${escapeHtml(diary.body)}</p>` : ""}
      ${attachmentGallery(diary)}
      <div class="actions">
        <button type="button" data-action="edit-diary" data-id="${diary.id}">수정</button>
        <button class="danger" type="button" data-action="delete-diary" data-id="${diary.id}">삭제</button>
      </div>
    </article>
  `;
}

/** 제목이 없으면 첫 줄이나 첫 답을 대신 보여 줍니다. 앱 displayTitle과 같은 기준입니다. */
function diaryDisplayTitle(diary) {
  const firstLine = String(diary.body || "").split("\n")[0].trim();
  if (firstLine) return firstLine.slice(0, 30);
  const firstAnswer = (diary.answers || []).map((answer) => String(answer).trim()).find(Boolean);
  return firstAnswer ? firstAnswer.slice(0, 30) : diary.entryDate;
}

/** 물음과 답을 함께 보여 줍니다. 답만 있으면 무엇에 답한 것인지 알 수 없습니다. */
function diaryAnswerList(diary) {
  const prompts = diaryPromptsOf(diary.kind);
  const rows = prompts
    .map((prompt, index) => [prompt, String((diary.answers || [])[index] || "").trim()])
    .filter(([, answer]) => answer);
  if (!rows.length) return "";
  return `
    <dl class="answerList">
      ${rows
        .map(([prompt, answer]) => `<dt>${escapeHtml(prompt)}</dt><dd>${escapeHtml(answer)}</dd>`)
        .join("")}
    </dl>
  `;
}

function attachmentGallery(diary) {
  const uris = [...(diary.imageUris || []), ...(diary.videoUris || []), ...(diary.audioUris || [])];
  if (!uris.length) return "";
  return `<div class="attachmentGrid">${uris
    .map((uri) => `<figure class="attachment">${attachmentMedia(uri)}</figure>`)
    .join("")}</div>`;
}

function attachmentSummary(diary) {
  const parts = [];
  if (diary.imageUris?.length) parts.push(`사진 ${diary.imageUris.length}`);
  if (diary.videoUris?.length) parts.push(`동영상 ${diary.videoUris.length}`);
  if (diary.audioUris?.length) parts.push(`음성 ${diary.audioUris.length}`);
  return parts.join(" · ");
}

/** 앱이 모르는 값이 들어올 수 있습니다. 못 찾으면 그냥 안 보여 줍니다. */
function findOption(options, code) {
  return options.find((item) => item.code === code) || null;
}

function renderBooks() {
  const editing = findById(state.snapshot.books, state.editingBookId) || {};
  // 같은 책의 독후감을 쓰던 중에 목록만 새로 그리는 것(글귀를 넣은 뒤 등)이면 쓰던 글을 그대로 이어 둡니다.
  const live = document.querySelector("#bookReview");
  const keep = live && live.dataset.bookId === String(editing.id || 0) ? live.value : null;
  const quoting = findById(state.snapshot.books, state.quotingBookId);
  const books = state.snapshot.books;
  const reading = books.filter((book) => book.status !== "FINISHED");
  const finished = books.filter((book) => book.status === "FINISHED");
  // 책마다 그 책에서 뽑은 글귀가 몇 개인지. 책은 syncId로 가리킵니다.
  const quoteCounts = new Map();
  for (const item of state.snapshot.items) {
    if (!item.bookSyncId) continue;
    quoteCounts.set(item.bookSyncId, (quoteCounts.get(item.bookSyncId) || 0) + 1);
  }
  // 진도나 다 읽음을 남긴 날을 셉니다. 쪽수가 그대로인 완료도 앱의 독서 걸음과 같이 셉니다.
  const readingDays = new Map();
  for (const log of state.snapshot.bookReadingLogs || []) {
    if (!log.bookSyncId || !log.readDate) continue;
    const days = readingDays.get(log.bookSyncId) || new Set();
    days.add(log.readDate);
    readingDays.set(log.bookSyncId, days);
  }

  app.innerHTML = `
    <section class="grid two">
      <div>
        <form class="panel" data-form="book">
          <h2>${editing.id ? "책 수정" : "책 추가"}</h2>
          <div class="formGrid">
            <div class="field full">
              <label for="bookTitle">제목</label>
              <input id="bookTitle" name="title" value="${attr(editing.title)}" required>
            </div>
            <div class="field full">
              <label for="bookAuthor">저자 (선택)</label>
              <input id="bookAuthor" name="author" value="${attr(editing.author)}">
            </div>
            <div class="field">
              <label for="bookCurrentPage">읽은 쪽</label>
              <input id="bookCurrentPage" name="currentPage" type="number" min="0" value="${attr(editing.currentPage || "")}">
            </div>
            <div class="field">
              <label for="bookTotalPages">전체 쪽 (선택)</label>
              <input id="bookTotalPages" name="totalPages" type="number" min="0" value="${attr(editing.totalPages || "")}">
            </div>
            <div class="field full">
              <label for="bookNote">메모 (선택)</label>
              <textarea id="bookNote" name="note">${escapeHtml(editing.note)}</textarea>
            </div>
            <div class="field full">
              <label for="bookReview">독후감 (선택)</label>
              ${reviewDraftNotice(editing)}
              <div id="reviewCandidates"></div>
              <textarea id="bookReview" data-book-id="${editing.id || 0}" name="review" rows="10" placeholder="읽으며 남기고 싶은 것을 적어 두세요.">${escapeHtml(editing.review)}</textarea>
              <p class="hint">따옴표(“ ”·「 」) 안 문장과 &gt;로 시작한 줄은 위에 글귀 후보로 뜹니다. 글 안에서 문장을 끌어 고른 뒤
                <strong>고른 문장 글귀로</strong>를 눌러도 보관함에 들어갑니다. 저장하지 않은 글은 이 브라우저에 남아 다시 열 때 되살릴 수 있습니다.</p>
              <div class="actions">
                <button type="button" data-action="quote-selection" data-id="${editing.id || 0}">고른 문장 글귀로</button>
              </div>
            </div>
          </div>
          <div class="actions" style="margin-top:14px">
            <button class="primary" type="submit">${editing.id ? "수정 완료" : "저장"}</button>
            ${editing.id ? `<button type="button" data-action="cancel-book">취소</button>` : ""}
          </div>
        </form>
        <div id="bookQuoteSlot">${quoting ? bookQuoteForm(quoting) : ""}</div>
      </div>
      <section>
        ${bookGroup(`읽고 있는 책 ${reading.length}권`, reading, quoteCounts, readingDays)}
        ${bookGroup(`읽은 책 ${finished.length}권`, finished, quoteCounts, readingDays)}
        ${books.length ? "" : empty("아직 담아 둔 책이 없습니다.")}
      </section>
    </section>
  `;
  if (keep !== null) {
    document.querySelector("#bookReview").value = keep;
    document.querySelector("#reviewDraftNotice")?.remove();
  }
  renderReviewCandidates();
}

function bookQuoteForm(book) {
  const draft = state.quotingBookId === book.id ? state.quoteDraft : null;
  return `
    <form class="panel" data-form="bookQuote" style="margin-top:16px">
      <h2>글귀 뽑기</h2>
      <p class="hint">${escapeHtml(book.title)} · ${escapeHtml(book.author || "저자 미상")}</p>
      <input type="hidden" name="bookId" value="${book.id}">
      <div class="formGrid">
        <div class="field full">
          <label for="quoteBody">마음에 남은 문장</label>
          <textarea id="quoteBody" name="body" required>${escapeHtml(draft?.body || "")}</textarea>
        </div>
        <div class="field">
          <label for="quotePage">쪽 (선택)</label>
          <input id="quotePage" name="page" type="number" min="0" value="${attr((draft ? draft.page : book.currentPage) || "")}">
        </div>
      </div>
      <p class="hint">저자와 제목은 책에서 채웁니다. 적은 쪽이 지금 진도보다 뒤면 진도도 함께 옮깁니다.</p>
      <div class="actions" style="margin-top:14px">
        <button class="primary" type="submit">보관함에 넣기</button>
        <button type="button" data-action="cancel-quote">취소</button>
      </div>
    </form>
  `;
}

function bookGroup(title, books, quoteCounts, readingDays) {
  if (!books.length) return "";
  const cards = books
    .map((book) => bookCard(book, quoteCounts.get(book.syncId) || 0, (readingDays.get(book.syncId) || new Set()).size))
    .join("");
  return `
    <h2 class="sectionTitle">${escapeHtml(title)}</h2>
    <div class="itemList">${cards}</div>
  `;
}

/**
 * 책 하나의 날짜별 진행. 최근 날이 위입니다.
 *
 * 앱 `BookProgressCalculator`와 규칙이 같아야 합니다 — 하루에 한 줄(같은 날이 둘이면 나중에 적은 쪽),
 * 되돌려 적은 날은 0쪽, 전체 쪽수를 모르면 퍼센트를 말하지 않습니다.
 */
function readingDaysOf(book) {
  const byDate = new Map();
  for (const log of state.snapshot.bookReadingLogs || []) {
    if (log.bookSyncId !== book.syncId || !log.readDate) continue;
    const current = byDate.get(log.readDate);
    if (!current || Number(log.updatedAt || 0) > Number(current.updatedAt || 0)) byDate.set(log.readDate, log);
  }
  return [...byDate.values()]
    .sort((a, b) => String(b.readDate).localeCompare(String(a.readDate)))
    .map((log) => {
      const start = Math.max(0, Number(log.startPage) || 0);
      const end = Math.max(0, Number(log.endPage) || 0);
      return {
        date: log.readDate,
        start,
        end,
        pagesRead: Math.max(0, end - start),
        // 전체 쪽수를 모르면 null입니다. 0%라고 적으면 안 읽은 책처럼 보입니다.
        percent: book.totalPages > 0 ? Math.round(Math.min(1, end / book.totalPages) * 100) : null,
      };
    });
}

/** 오늘·어제는 날짜 대신 그렇게 부릅니다. 사용자가 궁금한 것은 어제와 오늘의 차이입니다. */
function readingDayLabel(iso) {
  const today = todayIso();
  if (iso === today) return "오늘";
  const yesterday = new Date(`${today}T00:00:00`);
  yesterday.setDate(yesterday.getDate() - 1);
  const yesterdayIso = `${yesterday.getFullYear()}-${String(yesterday.getMonth() + 1).padStart(2, "0")}-${String(yesterday.getDate()).padStart(2, "0")}`;
  if (iso === yesterdayIso) return "어제";
  const [, month, day] = String(iso).split("-");
  return `${Number(month)}월 ${Number(day)}일`;
}

function bookProgressList(book) {
  const days = readingDaysOf(book);
  if (!days.length) return "";
  const total = days.reduce((sum, day) => sum + day.pagesRead, 0);
  const rows = days
    .slice(0, 14)
    .map(
      (day) => `
        <li>
          <strong>${escapeHtml(readingDayLabel(day.date))}</strong>
          <span>${day.end > 0 ? `${day.end}쪽${day.percent === null ? "" : ` (${day.percent}%)`}` : "읽은 날"}</span>
          <span class="muted">${day.pagesRead > 0
            ? `${day.start} → ${day.end}쪽 · ${day.pagesRead}쪽 읽음`
            : day.end < day.start ? `${day.start} → ${day.end}쪽 · 앞으로 돌아갔습니다` : "읽은 날로 남겼습니다"}</span>
        </li>`,
    )
    .join("");
  // 안 읽은 날은 나누는 수에 넣지 않습니다. 쉰 날이 평균을 깎으면 꾸준함이 숫자에서 사라집니다.
  const average = Math.round(total / days.length);
  return `
    <details class="bookProgress">
      <summary>날짜별 보기 · 읽은 날 ${days.length}일${total > 0 ? ` · 하루 평균 ${average}쪽` : ""}</summary>
      <ul class="readingDays">${rows}</ul>
      ${days.length > 14 ? `<p class="muted">최근 14일만 보여 줍니다.</p>` : ""}
    </details>`;
}

function bookCard(book, quoteCount, readingDayCount) {
  const finished = book.status === "FINISHED";
  // 전체 쪽수를 모르면 막대를 그리지 않습니다. 0%라고 단정하면 안 읽은 것처럼 보입니다.
  const ratio = book.totalPages > 0 ? Math.min(1, book.currentPage / book.totalPages) : null;
  // 메모는 여러 줄일 수 있습니다(앱 1.21.0은 진도를 적을 때 남긴 말을 여기 한 줄씩 쌓았습니다 — 이제는 독후감에 붙습니다).
  // 줄을 살리지 않으면 한 문단으로 뭉칩니다.
  const note = book.note ? `<p style="white-space:pre-wrap;overflow-wrap:anywhere">${escapeHtml(book.note)}</p>` : "";
  const progressText =
    book.totalPages > 0
      ? `${book.currentPage} / ${book.totalPages}쪽 · ${Math.round(ratio * 100)}%`
      : book.currentPage > 0 ? `${book.currentPage}쪽까지` : finished ? "다 읽음 · 쪽수 모름" : "쪽수 기록 전";

  return `
    <article class="item">
      <div class="itemHeader">
        <div>
          <h3>${escapeHtml(book.title)}</h3>
          <div class="meta">
            <span class="chip">${escapeHtml(book.author || "저자 미상")}</span>
            <span class="chip">${escapeHtml(progressText)}</span>

            ${readingDayCount ? `<span class="chip">읽은 날 ${readingDayCount}일</span>` : ""}
            ${book.review ? `<span class="chip">독후감 ${[...String(book.review)].length}자</span>` : ""}
          </div>
        </div>
        <button type="button" data-action="toggle-book-finished" data-id="${book.id}">
          ${finished ? "다시 읽는 중" : "다 읽음"}
        </button>
      </div>
      ${ratio === null ? "" : `<div class="bookBar"><span style="width:${Math.round(ratio * 100)}%"></span></div>`}
      ${bookProgressList(book)}
      ${note}
      ${quoteCount ? `<button type="button" class="linkButton" data-action="toggle-book-quotes" data-id="${book.id}"
        aria-expanded="${state.openQuotesBookId === book.id}">연결된 글귀 ${quoteCount}개 ${state.openQuotesBookId === book.id ? "⌃" : "›"}</button>` : ""}
      ${quoteCount && state.openQuotesBookId === book.id ? bookQuoteList(book) : ""}
      <div class="actions">
        <button type="button" data-action="quote-book" data-id="${book.id}">글귀 뽑기</button>
        <button type="button" data-action="edit-book" data-id="${book.id}">수정</button>
        <button class="danger" type="button" data-action="delete-book" data-id="${book.id}">삭제</button>
      </div>
    </article>
  `;
}

/**
 * 이 책에서 뽑은 글귀(앱 1.33.0 "연결된 글귀 N개 ›"). 책은 syncId로 거르므로 제목이 같은 다른 책의 글귀는 섞이지 않습니다.
 * 쪽 차례(쪽을 모르면 뒤), 같은 쪽이면 먼저 뽑은 것이 위입니다. 고치기는 보관함 폼에서 합니다.
 */
function bookQuoteList(book) {
  const quotes = state.snapshot.items
    .filter((item) => item.bookSyncId === book.syncId)
    .sort((a, b) => {
      const pa = Number(a.bookPage) > 0 ? Number(a.bookPage) : Infinity;
      const pb = Number(b.bookPage) > 0 ? Number(b.bookPage) : Infinity;
      return pa - pb || Number(a.createdAt || 0) - Number(b.createdAt || 0);
    });
  return `
    <div class="itemList quoteList">
      ${quotes.map((quote) => `
        <div class="item">
          <p style="white-space:pre-wrap;overflow-wrap:anywhere">${escapeHtml(quote.body || quote.title)}</p>
          <div class="actions">
            ${Number(quote.bookPage) > 0 ? `<span class="chip">${Number(quote.bookPage)}쪽</span>` : ""}
            <span class="chip">${escapeHtml(labelForType(quote.type))}</span>
            <button type="button" data-action="edit-book-quote" data-id="${quote.id}">수정</button>
          </div>
        </div>`).join("")}
    </div>
  `;
}

/** 글귀 창 자리만 다시 그립니다. 독후감을 쓰던 중이면 폼 전체를 그리면 글이 날아갑니다. */
function renderQuoteSlot() {
  const slot = document.querySelector("#bookQuoteSlot");
  if (!slot) return render();
  const quoting = findById(state.snapshot.books, state.quotingBookId);
  slot.innerHTML = quoting ? bookQuoteForm(quoting) : "";
  slot.querySelector("#quoteBody")?.focus();
}

/** 보관함 목록 자리(보관함·홈)만 다시 그립니다. 폼에 쓰던 글을 지킵니다. */
function rerenderContentLists() {
  if (state.activeTab === "library") renderLibraryListOnly();
  else render();
}

/** 앱 `ReviewQuotes`의 진도 머리 줄(`11월 9일 · 120쪽`, 쪽을 모르면 쪽이 빠짐). `BookNotes.entry`와 같은 꼴입니다. */
const reviewHeader = /^(\d{1,2})월 (\d{1,2})일(?: · (\d+)쪽)?$/;

/** 너무 짧은 따옴표 속 말("좋다")은 후보로 두지 않습니다(앱 `ReviewQuotes.MIN_CANDIDATE_LENGTH`). */
const minQuoteCandidateLength = 6;

/**
 * 독후감의 따옴표 속 문장(“…”·"…"·「…」·『…』)과 `>`로 시작한 줄 — 쓴 차례대로, 같은 글은 한 번(앱 `ReviewQuotes.candidates`와 같게).
 * 쪽은 그 앞에서 가장 가까운 진도 머리 줄의 쪽입니다.
 */
function reviewQuoteCandidates(review) {
  const found = [];
  for (const pattern of [/“([^”\n]+)”/g, /"([^"\n]+)"/g, /「([^」\n]+)」/g, /『([^』\n]+)』/g]) {
    for (const match of review.matchAll(pattern)) found.push([match.index, match[1].trim()]);
  }
  let offset = 0;
  for (const rawLine of review.split("\n")) {
    const match = /^\s*>\s?(.+)$/.exec(rawLine.trimEnd());
    if (match) found.push([offset, match[1].trim()]);
    offset += rawLine.length + 1;
  }
  const seen = new Set();
  return found
    .filter(([, text]) => text.length >= minQuoteCandidateLength)
    .sort((a, b) => a[0] - b[0])
    .filter(([, text]) => {
      const key = normalizedQuote(text);
      if (seen.has(key)) return false;
      seen.add(key);
      return true;
    })
    .map(([position, text]) => ({ text, page: reviewPageAt(review, position) }));
}

/** 이미 뽑은 글귀와 견줄 때의 글 — 따옴표를 떼고 띄어쓰기를 한 칸으로(앱 `ReviewQuotes.normalized`). */
function normalizedQuote(text) {
  return String(text).replace(/[“”"「」『』]/g, "").replace(/\s+/g, " ").trim();
}

function reviewPageAt(review, position) {
  let page = null;
  let offset = 0;
  for (const rawLine of review.split("\n")) {
    if (offset > position) break;
    const match = reviewHeader.exec(rawLine.trim());
    if (match) page = match[3] ? Number(match[3]) : null;
    offset += rawLine.length + 1;
  }
  return page;
}

/** 독후감 위 후보 칩. 이 책에서 이미 뽑은 글귀에는 ✓입니다. 저장하지 않은 책은 뽑을 수 없어 후보도 없습니다. */
function renderReviewCandidates() {
  const box = document.querySelector("#reviewCandidates");
  const field = document.querySelector("#bookReview");
  if (!box || !field) return;
  const book = findById(state.snapshot.books, state.editingBookId);
  const candidates = book ? reviewQuoteCandidates(field.value) : [];
  if (!candidates.length) {
    box.innerHTML = "";
    return;
  }
  const taken = new Set(
    state.snapshot.items.filter((item) => item.bookSyncId === book.syncId).map((item) => normalizedQuote(item.body || "")),
  );
  box.innerHTML = `
    <div class="chips candidateRow" aria-label="글귀 후보">
      ${candidates.map((candidate) => {
        const done = taken.has(normalizedQuote(candidate.text));
        return `<button type="button" class="chip candidate${done ? " done" : ""}" data-action="quote-candidate" data-id="${book.id}"
          data-text="${attr(candidate.text)}" data-page="${candidate.page || 0}" title="${done ? "이미 뽑은 글귀" : "글귀 창으로"}">
          ${done ? "✓ " : ""}${escapeHtml(candidate.text.length > 40 ? `${candidate.text.slice(0, 40)}…` : candidate.text)}${candidate.page ? ` · ${candidate.page}쪽` : ""}
        </button>`;
      }).join("")}
    </div>
  `;
}

/**
 * 저장하지 않은 독후감 지키기(앱 1.28.0은 멈추면 저절로 저장합니다). 웹은 서버에 몰래 쓰지 않고 이 브라우저에만 남겼다가
 * 다시 열 때 되살릴지 묻습니다 — 다른 기기에서 그 사이 고친 독후감을 웹이 조용히 덮으면 안 됩니다. 저장하면 지웁니다.
 * 책 하나에 하나, 새 책은 "new"입니다.
 */
function reviewDraftKey(bookId) {
  return `appGoodWordsReviewDraft:${bookId || "new"}`;
}

function saveReviewDraft(bookId, review) {
  const book = findById(state.snapshot.books, bookId);
  try {
    if (String(review) === String(book?.review || "")) localStorage.removeItem(reviewDraftKey(bookId));
    else localStorage.setItem(reviewDraftKey(bookId), JSON.stringify({ review, base: book?.review || "", savedAt: Date.now() }));
  } catch {
    // 저장소를 못 쓰는 브라우저(사생활 보호 창)에서는 지키지 못할 뿐 쓰기는 됩니다.
  }
}

function readReviewDraft(bookId) {
  try {
    const draft = JSON.parse(localStorage.getItem(reviewDraftKey(bookId)) || "null");
    return draft && typeof draft.review === "string" ? draft : null;
  } catch {
    return null;
  }
}

function clearReviewDraft(bookId) {
  try {
    localStorage.removeItem(reviewDraftKey(bookId));
  } catch {
    // 위와 같습니다.
  }
}

/** 남겨 둔 글이 지금 독후감과 다르면 되살릴지 묻는 줄. */
function reviewDraftNotice(book) {
  const draft = readReviewDraft(book.id);
  if (!draft || draft.review === String(book.review || "")) return "";
  const changedElsewhere = draft.base !== String(book.review || "");
  return `
    <div id="reviewDraftNotice" class="pickBox">
      <p class="hint">저장하지 않은 독후감이 이 브라우저에 남아 있습니다(${escapeHtml(formatDate(draft.savedAt))}).
        ${changedElsewhere ? "<strong>그 뒤 다른 곳에서 독후감이 바뀌었습니다.</strong> 되살리면 그 글을 덮으니 살펴보고 저장하세요." : ""}</p>
      <div class="actions">
        <button type="button" data-action="restore-review-draft">되살리기</button>
        <button type="button" data-action="discard-review-draft">버리기</button>
      </div>
    </div>
  `;
}

function renderHistory() {
  app.innerHTML = `
    <section>
      <h2 class="sectionTitle">이력 ${state.snapshot.exposureEvents.length}개</h2>
      <div class="itemList">
        ${state.snapshot.exposureEvents.length
          ? state.snapshot.exposureEvents.map(eventCard).join("")
          : empty("기록된 이력이 없습니다.")}
      </div>
    </section>
  `;
}

function renderSettings() {
  const apiKey = localStorage.getItem("appGoodWordsApiKey") || "";
  app.innerHTML = `
    <section class="grid two">
      <div class="panel">
        <h2>API</h2>
        <div class="field">
          <label for="apiKey">API 키</label>
          <input id="apiKey" type="password" value="${attr(apiKey)}" autocomplete="off">
        </div>
        <div class="actions" style="margin-top:14px">
          <button class="primary" type="button" data-action="save-api-key">저장</button>
          <button type="button" data-action="download-snapshot">JSON 다운로드</button>
          <button type="button" data-action="upload-snapshot">JSON 가져오기</button>
        </div>
      </div>
      <div class="panel">
        <h2>서버 상태</h2>
        <div class="stats">
          ${stat("항목", state.snapshot.items.length)}
          ${stat("루틴", state.snapshot.routines.length)}
          ${stat("체크", state.snapshot.routineChecks.length)}
          ${stat("루틴 메모", state.snapshot.routineMemos.length)}
          ${stat("글귀 메모", state.snapshot.contentMemos.length)}
          ${stat("일기", state.snapshot.diaries.length)}
          ${stat("할 일", state.snapshot.todos.length)}
          ${stat("책", state.snapshot.books.length)}
        </div>
        <div id="attachmentUsage"></div>
      </div>
      <div class="panel">
        <h2>AI 모델</h2>
        <p class="hint">서버가 부를 수 있는 모델을 봅니다. 어느 모델과 생각 깊이(effort)를 쓸지는 휴대폰 앱 설정 → AI에서 고릅니다 — 여기서는 보기만 합니다.</p>
        <div class="toolbar">
          <div class="field">
            <label for="aiProvider">공급자</label>
            <select id="aiProvider">
              ${aiProviders.map((provider) => option(provider.code, provider.label, state.aiProvider)).join("")}
            </select>
          </div>
        </div>
        <div class="actions">
          <button type="button" data-action="ai-models-list">모델 목록 받기</button>
          <button type="button" data-action="ai-models-resolve" title="CLI·Ollama만 — 칸마다 아주 짧게 한 번씩 물어 구독 사용량이 조금 듭니다">지금 답하는 모델 알아보기</button>
        </div>
        <div id="aiModels"></div>
      </div>
    </section>
  `;
  renderAttachmentUsage();
}

/**
 * 서버가 부르는 AI 공급자(서버 `aiProviders`의 이름). resolve는 서버 쪽이 모델을 고르는 칸 — CLI 기본(빈 값)과 계열 별칭 —
 * 만 알아봅니다(앱 1.26.1 "모델 정보 받아오기"와 같은 칸). 열쇠로 부르는 API는 목록의 이름을 그대로 보내 알아볼 것이 없습니다.
 */
const aiProviders = [
  { code: "claude_cli", label: "Claude CLI", resolve: ["", "opus", "sonnet", "haiku"] },
  { code: "codex_cli", label: "Codex CLI", resolve: [""] },
  { code: "ollama", label: "Ollama", resolve: [""] },
  { code: "anthropic", label: "Anthropic API", resolve: null },
  { code: "openai", label: "OpenAI API", resolve: null },
];

async function showAiModels(resolve) {
  const box = document.querySelector("#aiModels");
  const provider = aiProviders.find((candidate) => candidate.code === state.aiProvider) || aiProviders[0];
  if (!box) return;
  if (resolve && !provider.resolve) {
    box.innerHTML = `<p class="hint">${escapeHtml(provider.label)}는 앱이 목록의 이름을 그대로 보내므로 알아볼 것이 없습니다. 목록을 받아 보세요.</p>`;
    return;
  }
  box.innerHTML = `<p class="hint">${resolve ? "물어보는 중입니다(몇 초 걸립니다)…" : "받는 중…"}</p>`;
  try {
    if (resolve) {
      const result = await api("/api/ai-models/resolve", { method: "POST", body: { provider: provider.code, models: provider.resolve } });
      box.innerHTML = `<ul class="readingDays">${result.models.map((row) => `
        <li><strong>${escapeHtml(row.requested ? `${row.requested} 최신` : "CLI 기본")}</strong>
          <span>${row.model ? escapeHtml(row.model) : `<span class="muted">${escapeHtml(row.error || "알아내지 못했습니다.")}</span>`}</span></li>`).join("")}</ul>`;
      return;
    }
    const result = await api(`/api/ai-models?provider=${encodeURIComponent(provider.code)}`);
    box.innerHTML = result.models.length
      ? `<p class="hint">${result.models.length}개 · ${escapeHtml(formatDate(result.fetchedAt))}</p>
        <ul class="readingDays">${result.models.map((model) => `
          <li><strong>${escapeHtml(model.label || model.id)}</strong>${model.label && model.label !== model.id ? `<span class="muted">${escapeHtml(model.id)}</span>` : ""}</li>`).join("")}</ul>`
      : `<p class="hint">${escapeHtml(provider.label)}는 목록을 내주는 길이 없습니다${provider.resolve ? " — '지금 답하는 모델 알아보기'로 별칭이 가리키는 모델을 보세요." : "."}</p>`;
  } catch (error) {
    box.innerHTML = `<p class="hint">${escapeHtml(error.message || "받지 못했습니다.")}</p>`;
  }
}

/**
 * 첨부가 디스크를 얼마나 쓰는지 보여 줍니다.
 *
 * 서버는 안 쓰는 첨부를 스스로 지우지 않습니다. 아직 서버에 안 올라온 기기가 그 파일을 가리키는
 * 기록을 들고 있을 수 있어서입니다. 그래서 숫자만 내고 판단은 사용자에게 맡깁니다.
 */
async function renderAttachmentUsage() {
  const box = document.querySelector("#attachmentUsage");
  if (!box) return;
  try {
    const usage = await api("/api/attachments");
    box.innerHTML = `
      <p class="hint">
        첨부 ${usage.count}개 · ${formatBytes(usage.bytes)}<br>
        어느 기록도 안 가리키는 것 ${usage.unusedCount}개 · ${formatBytes(usage.unusedBytes)}
        (아직 붙이지 않은 기기가 있을 수 있어 서버가 스스로 지우지는 않습니다)
      </p>
    `;
  } catch (error) {
    box.innerHTML = `<p class="hint">${escapeHtml(error.message || "첨부 사용량을 읽지 못했습니다.")}</p>`;
  }
}

function formatBytes(bytes) {
  const value = Number(bytes) || 0;
  if (value < 1024) return `${value}B`;
  if (value < 1024 * 1024) return `${(value / 1024).toFixed(1)}KB`;
  if (value < 1024 * 1024 * 1024) return `${(value / 1024 / 1024).toFixed(1)}MB`;
  return `${(value / 1024 / 1024 / 1024).toFixed(2)}GB`;
}

async function submitContent(form) {
  const data = new FormData(form);
  const payload = {
    type: data.get("type"),
    title: data.get("title"),
    body: data.get("body"),
    author: data.get("author"),
    sourceUrl: data.get("sourceUrl"),
    category: data.get("category"),
    tags: splitCsv(data.get("tags")),
  };
  const id = state.editingContentId;
  await api(id ? `/api/content/${id}` : "/api/content", {
    method: id ? "PUT" : "POST",
    body: payload,
  });
  state.editingContentId = null;
  showToast(id ? "항목을 수정했습니다." : "항목을 저장했습니다.");
  await loadSnapshot(false);
}

async function submitNotToDo(form) {
  const data = new FormData(form);
  const title = String(data.get("title") || "").trim();
  if (!title) throw new Error("금지할 것을 입력해 주세요.");
  const id = state.editingContentId;
  await api(id ? `/api/content/${id}` : "/api/content", {
    method: id ? "PUT" : "POST",
    body: { type: "NOT_TO_DO", title, body: data.get("body") },
  });
  state.editingContentId = null;
  showToast(id ? "금지를 수정했습니다." : "금지를 저장했습니다.");
  await loadSnapshot(false);
}

async function submitPrinciple(form) {
  const data = new FormData(form);
  const title = String(data.get("title") || "").trim();
  if (!title) throw new Error("원칙을 입력해 주세요.");
  const id = state.editingContentId;
  await api(id ? `/api/content/${id}` : "/api/content", {
    method: id ? "PUT" : "POST",
    body: { type: "PRINCIPLE", title, body: data.get("body") },
  });
  state.editingContentId = null;
  showToast(id ? "원칙을 수정했습니다." : "원칙을 저장했습니다.");
  await loadSnapshot(false);
}

/**
 * 이상향·목표·롤모델을 적거나 고칩니다.
 *
 * 서버가 `{...있던 것, ...보낸 것}`으로 합치므로, 기기에서 이어 둔 루틴(linkedRoutineSyncIds)과 홈에 두기는
 * 보내지 않아도 그대로 남습니다.
 */
async function submitGoal(form) {
  const data = new FormData(form);
  const type = goalTypes.includes(String(data.get("type"))) ? String(data.get("type")) : "GOAL";
  const title = String(data.get("title") || "").trim();
  if (!title) throw new Error("제목을 입력해 주세요.");
  const id = state.editingContentId;
  await api(id ? `/api/content/${id}` : "/api/content", {
    method: id ? "PUT" : "POST",
    body: { type, title, body: data.get("body") },
  });
  state.editingContentId = null;
  showToast(id ? "고쳤습니다." : "적었습니다.");
  await loadSnapshot(false);
}

async function submitRoutine(form) {
  const data = new FormData(form);
  const payload = {
    title: data.get("title"),
    note: data.get("note"),
    category: data.get("category"),
    reminderEnabled: data.get("reminderEnabled") === "true",
    // 요일·시각을 함께 보냅니다. 빼면 서버가 있던 값을 지키지만, 웹에서 고칠 길이 없었습니다(1.24.0부터 미뤄 둠).
    weekdays: data.getAll("weekdays").map(Number),
    time: data.get("time") || "",
  };
  const id = state.editingRoutineId;
  await api(id ? `/api/routines/${id}` : "/api/routines", {
    method: id ? "PUT" : "POST",
    body: payload,
  });
  state.editingRoutineId = null;
  showToast(id ? "루틴을 수정했습니다." : "루틴을 저장했습니다.");
  await loadSnapshot(false);
}

async function submitMemo(form) {
  const data = new FormData(form);
  const routineId = Number(data.get("routineId"));
  const date = data.get("date") || todayIso();
  await api(`/api/routines/${routineId}/memos`, {
    method: "POST",
    body: { body: data.get("body"), date },
  });
  showToast(`${date === todayIso() ? "" : `${routineDayLabel(date)}로 `}메모를 저장하고 수행 처리했습니다.`);
  await loadSnapshot(false);
}

/** 글귀에 다는 메모. 루틴 메모와 달리 체크를 남기지 않습니다. */
async function submitContentMemo(form) {
  const data = new FormData(form);
  const itemId = Number(data.get("contentItemId"));
  await api(`/api/content/${itemId}/memos`, {
    method: "POST",
    body: { body: data.get("body") },
  });
  showToast("메모를 저장했습니다.");
  await loadSnapshot(false);
}

async function submitDiary(form) {
  const data = new FormData(form);
  const kind = data.get("kind") || "FREE";
  const guided = diaryPromptsOf(kind).length > 0;
  const payload = {
    entryDate: data.get("entryDate"),
    title: data.get("title"),
    body: data.get("body"),
    // 물음이 있는 일기는 날씨·기분을 비웁니다. 숨긴 칸의 값을 그대로 보내면
    // 화면에 없는 기분이 저장되어 앱의 기분 집계에 섞입니다.
    weather: guided ? "" : data.get("weather"),
    mood: guided ? "" : data.get("mood"),
    kind,
    // 고른 종류의 물음 수만큼만 보냅니다. 물음이 없어진 답까지 보내면 화면에 없는 글이 남습니다.
    answers: diaryPromptsOf(kind).map((_, index) => state.diaryAnswers[index] || ""),
    ...state.diaryUris,
  };
  const id = state.editingDiaryId;
  await api(id ? `/api/diaries/${id}` : "/api/diaries", {
    method: id ? "PUT" : "POST",
    body: payload,
  });
  state.editingDiaryId = null;
  state.diaryUris = emptyDiaryUris();
  state.diaryKind = "FREE";
  state.diaryAnswers = [];
  showToast(id ? "일기를 수정했습니다." : "일기를 저장했습니다.");
  await loadSnapshot(false);
}

async function submitTodo(form) {
  const data = new FormData(form);
  const payload = {
    title: data.get("title"),
    note: data.get("note"),
    dueDate: data.get("dueDate"),
    remindAt: fromLocalInput(data.get("remindAt")),
  };
  const id = state.editingTodoId;
  await api(id ? `/api/todos/${id}` : "/api/todos", {
    method: id ? "PUT" : "POST",
    body: payload,
  });
  state.editingTodoId = null;
  showToast(id ? "할 일을 수정했습니다." : "할 일을 저장했습니다.");
  await loadSnapshot(false);
}

async function submitBook(form) {
  const data = new FormData(form);
  const payload = {
    title: data.get("title"),
    author: data.get("author"),
    note: data.get("note"),
    review: data.get("review"),
    currentPage: Number(data.get("currentPage") || 0),
    totalPages: Number(data.get("totalPages") || 0),
  };
  const id = state.editingBookId;
  await api(id ? `/api/books/${id}` : "/api/books", {
    method: id ? "PUT" : "POST",
    body: payload,
  });
  clearReviewDraft(id || null);
  // 저장한 글을 다음 새 책 폼에 이어 두지 않게 합니다(renderBooks의 이어 두기).
  const field = form.querySelector("#bookReview");
  if (field) field.dataset.bookId = "saved";
  state.editingBookId = null;
  showToast(id ? "책을 수정했습니다." : "책을 저장했습니다.");
  await loadSnapshot(false);
}

async function submitBookQuote(form) {
  const data = new FormData(form);
  const bookId = Number(data.get("bookId"));
  await api(`/api/books/${bookId}/quotes`, {
    method: "POST",
    body: { body: data.get("body"), page: Number(data.get("page") || 0) },
  });
  state.quotingBookId = null;
  state.quoteDraft = null;
  showToast("보관함에 글귀를 넣었습니다.");
  // 독후감을 쓰던 중이면 폼을 다시 그려도 글은 이 브라우저에 남아 있다가 되살릴 수 있습니다.
  await loadSnapshot(false);
}

function contentCard(item) {
  const canConfirm = readingTypes.includes(item.type);
  const confirmed = canConfirm && todaySummary().confirmedIds.has(item.id);
  // 최근 것이 위로. 앱 상세 화면과 같은 줄로 보여야 합니다.
  const memos = state.snapshot.contentMemos
    .filter((memo) => memo.contentItemId === item.id)
    .sort((a, b) => Number(b.createdAt || 0) - Number(a.createdAt || 0));
  // 붙여 둔 사진·영상. 웹은 보기만 합니다 — 메모에 사진을 붙이는 것은 앱에서(사용자가 정함, 2026-11-15).
  const media = [...(item.imageUris || []), ...(item.videoUris || [])];
  return `
    <article class="item">
      <div class="itemHeader">
        <div>
          <h3>${escapeHtml(item.title || "제목 없음")}</h3>
          <div class="meta">
            <span class="chip">${labelForType(item.type)}</span>
            ${item.category ? `<span class="chip">${escapeHtml(item.category)}</span>` : ""}
            ${item.isFavorite ? `<span class="chip favorite">즐겨찾기</span>` : ""}
            ${confirmed ? `<span class="chip">오늘 확인</span>` : ""}
            ${canConfirm && rotationLabels[item.rotation] ? `<span class="chip">${rotationLabels[item.rotation]}</span>` : ""}
          </div>
        </div>
        <button type="button" data-action="favorite" data-id="${item.id}" title="즐겨찾기">${item.isFavorite ? "★" : "☆"}</button>
      </div>
      ${item.body ? `<p>${escapeHtml(item.body)}</p>` : ""}
      ${media.length ? `<div class="attachmentGrid">${media.map(attachmentMedia).join("")}</div>` : ""}
      ${item.sourceUrl ? `<p>${sourceLink(item.sourceUrl)}</p>` : ""}
      ${item.tags?.length ? `<div class="chips">${item.tags.map((tag) => `<span class="chip">#${escapeHtml(tag)}</span>`).join("")}</div>` : ""}
      <div class="actions">
        ${canConfirm ? `<button type="button" data-action="confirm" data-id="${item.id}">${confirmed ? "확인 취소" : "오늘 확인"}</button>` : ""}
        ${item.type === "CONCEPT" ? "" : `<button type="button" data-action="make-routine" data-id="${item.id}">루틴으로</button>`}
        ${item.type === "INBOX" ? `<button type="button" data-action="inbox-review" data-id="${item.id}">독후감에 추가</button>` : ""}
        <button type="button" data-action="edit-content" data-id="${item.id}">수정</button>
        <button class="danger" type="button" data-action="delete-content" data-id="${item.id}">삭제</button>
      </div>
      ${item.type === "INBOX" && state.reviewingInboxId === item.id ? inboxReviewPicker(item) : ""}
      <form class="formGrid" data-form="contentMemo">
        <input type="hidden" name="contentItemId" value="${item.id}">
        <div class="field full">
          <label for="contentMemo-${item.id}">메모</label>
          <textarea id="contentMemo-${item.id}" name="body" required></textarea>
        </div>
        <div class="actions field full">
          <button type="submit">메모 저장</button>
        </div>
      </form>
      ${memos.length ? `<div class="itemList">${memos.slice(0, 4).map(contentMemoCard).join("")}</div>` : ""}
    </article>
  `;
}

/**
 * 임시저장소 글을 책의 독후감에 붙이는 고르기(앱 1.33.3 직접 분류 → 책 선택과 같은 일). 서버가 독후감 끝에 날짜·쪽 머리 줄과
 * 함께 붙이고, 원문은 같은 기록 그대로 메모가 되어 책과 이어집니다. 진도는 바꾸지 않습니다.
 */
function inboxReviewPicker(item) {
  const books = [...state.snapshot.books].sort(
    (a, b) => Number(a.status === "FINISHED") - Number(b.status === "FINISHED") || Number(b.updatedAt || 0) - Number(a.updatedAt || 0),
  );
  if (!books.length) {
    return `<div class="pickBox"><p class="hint">독서 탭에 책을 먼저 담아 주세요.</p>
      <div class="actions"><button type="button" data-action="cancel-inbox-review">닫기</button></div></div>`;
  }
  const preset = books.find((book) => book.syncId === item.bookSyncId) || books[0];
  return `
    <div class="pickBox">
      <div class="field">
        <label for="inboxReviewBook-${item.id}">어느 책의 독후감에 붙일까요?</label>
        <select id="inboxReviewBook-${item.id}">
          ${books.map((book) => option(book.id, `${book.title}${book.status === "FINISHED" ? " (읽은 책)" : ""}`, preset.id)).join("")}
        </select>
      </div>
      <p class="hint">독후감 끝에 오늘 날짜와 함께 붙고, 이 글은 메모로 바뀌어 책과 이어집니다. 진도는 그대로입니다.</p>
      <div class="actions">
        <button class="primary" type="button" data-action="confirm-inbox-review" data-id="${item.id}">독후감에 붙이기</button>
        <button type="button" data-action="cancel-inbox-review">취소</button>
      </div>
    </div>
  `;
}

function contentMemoCard(memo) {
  return `
    <div class="item">
      <p>${escapeHtml(memo.body)}</p>
      <div class="actions">
        <span class="chip">${formatDate(memo.createdAt)}</span>
        <button class="danger" type="button" data-action="delete-content-memo" data-id="${memo.id}">삭제</button>
      </div>
    </div>
  `;
}

/** 요일 이름. JS `getDay()` 번호(일=0 … 토=6)로 찾는 표라 늘어놓는 차례가 아닙니다 — 루틴의 요일은 월요일부터
 * 늘어놓습니다(사용자가 정함, 2026-11-19; 앱 `RoutineStatsCalculator.WEEK_ORDER`). web.test.mjs가 이 첫 줄로 토막을 찾습니다. */
const weekdayLabels = ["일", "월", "화", "수", "목", "금", "토"];

/** 지역 시각 기준 `yyyy-MM-dd`. toISOString은 UTC라 저녁에 하루 밀립니다. */
function isoOfDate(date) {
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${date.getFullYear()}-${month}-${day}`;
}

function dayIso(timestamp) {
  return isoOfDate(new Date(timestamp || 0));
}

function shiftIso(iso, delta) {
  const date = new Date(`${iso}T00:00:00`);
  date.setDate(date.getDate() + delta);
  return isoOfDate(date);
}

/** 루틴의 요일(ISO 번호, 월=1 … 일=7). 서버 `routineWeekdays`·앱 `RoutineSchedule`과 같게 — 없으면 매일입니다. */
function routineDays(weekdays) {
  const days = Array.isArray(weekdays)
    ? [...new Set(weekdays.map(Number).filter((day) => Number.isInteger(day) && day >= 1 && day <= 7))]
    : [];
  return days.length ? days.sort((a, b) => a - b) : [1, 2, 3, 4, 5, 6, 7];
}

/** `yyyy-MM-dd`의 ISO 요일 번호. */
function isoWeekdayOf(iso) {
  const day = new Date(`${iso}T00:00:00`).getDay();
  return day === 0 ? 7 : day;
}

/**
 * 카드에 적을 요일·시각(사용자가 정함, 2026-11-17). 매일·상시면 빈 글자입니다 — 앱 카드처럼 고른 것만 적습니다.
 * 요일은 월요일부터 늘어놓고(2026-11-19) 매일·평일·주말은 이름으로 씁니다(앱 `RoutineSchedule.daysLabel`).
 */
function routineScheduleLabel(routine) {
  const days = routineDays(routine.weekdays);
  const key = days.join(",");
  const dayText =
    key === "1,2,3,4,5,6,7" ? "" :
    key === "1,2,3,4,5" ? "평일" :
    key === "6,7" ? "주말" :
    days.map((day) => weekdayLabels[day % 7]).join("·");
  return [dayText, routine.time || ""].filter(Boolean).join(" · ");
}

/**
 * 루틴 하나를 지금까지 어떻게 밟아 왔는지.
 *
 * **앱 `RoutineStatsCalculator`와 규칙이 같아야 합니다.** 넷입니다 —
 * **날수로 셉니다**(하루에 세 번 눌러도 하루),
 * **오늘이 아직 비어 있어도 앞의 하는 날까지 이어졌으면 이어 온 것으로 봅니다**(아침에 0일로 보이면
 * 어제까지 쌓은 것이 사라진 것처럼 느껴집니다),
 * **요일을 고른 루틴은 하는 날만 이어 셉니다**(월·수·금 루틴이 화요일마다 끊기지 않습니다 — 사용자가 정함, 2026-11-17),
 * **으뜸 요일은 유일하고 두 날 이상일 때만 말합니다**(한 번뿐인 요일을 으뜸이라 부르면 처음
 * 밟은 날이 그대로 "내 요일"이 됩니다).
 * 한쪽만 고치면 같은 기록을 두고 폰과 웹이 다른 날수를 말하게 됩니다.
 */
function routineStatsOf(checks, today, weekdays) {
  const days = new Set();
  for (const check of checks) days.add(dayIso(check.checkedAt));

  const active = new Set(routineDays(weekdays));
  const isActive = (iso) => active.has(isoWeekdayOf(iso));
  const previousActive = (iso) => {
    for (let step = 1; step <= 7; step += 1) {
      const candidate = shiftIso(iso, -step);
      if (isActive(candidate)) return candidate;
    }
    return null;
  };

  let currentStreakDays = 0;
  let cursor = isActive(today) && days.has(today) ? today : previousActive(today);
  while (cursor && days.has(cursor)) {
    currentStreakDays += 1;
    cursor = previousActive(cursor);
  }

  const weekdayDays = new Array(7).fill(0);
  for (const iso of days) weekdayDays[new Date(`${iso}T00:00:00`).getDay()] += 1;
  const most = Math.max(...weekdayDays);
  const leaders = weekdayDays.filter((count) => count === most).length;
  const topWeekday = most >= 2 && leaders === 1 ? weekdayDays.indexOf(most) : null;

  return { totalChecks: checks.length, doneDays: days.size, currentStreakDays, weekdayDays, topWeekday };
}

function routineCard(routine, checksByRoutine, memosByRoutine, index, total, day) {
  const checks = checksByRoutine.get(routine.id) || [];
  const memos = memosByRoutine.get(routine.id) || [];
  const dayChecks = checks.filter((check) => dayIso(check.checkedAt) === day.date).sort((a, b) => a.checkedAt - b.checkedAt);
  const stats = routineStatsOf(checks, todayIso(), routine.weekdays);
  const schedule = routineScheduleLabel(routine);
  // 오늘 뒤 날은 아직 오지 않은 날입니다 — 회수는 0이고 적을 수 없습니다. 지난주 같은 요일의 체크가 비치지 않습니다.
  const count = day.future ? 0 : dayChecks.length;
  const last = dayChecks[dayChecks.length - 1];
  return `
    <article class="item">
      <div class="itemHeader">
        <div>
          <h3>${index + 1}. ${escapeHtml(routine.title)}</h3>
          <div class="meta">
            ${schedule ? `<span class="chip">${escapeHtml(schedule)}</span>` : ""}
            ${routine.category ? `<span class="chip">${escapeHtml(routine.category)}</span>` : ""}
            ${routine.sourceContentSyncId ? `<span class="chip">글귀에서 뽑음</span>` : ""}
            <span class="chip${count > 0 ? " done" : ""}">${escapeHtml(day.spoken)} ${count}회</span>
            <span class="chip">전체 ${checks.length}회</span>
            ${stats.currentStreakDays > 0 ? `<span class="chip">${stats.currentStreakDays}일 연속</span>` : ""}
            ${stats.doneDays > 0 ? `<span class="chip">실천한 날 ${stats.doneDays}일</span>` : ""}
            ${stats.topWeekday === null ? "" : `<span class="chip">${weekdayLabels[stats.topWeekday]}요일에 많이</span>`}
          </div>
        </div>
        <div class="actions">
          <button type="button" data-action="move-routine-top" data-id="${routine.id}"
            title="맨 위로" ${index === 0 ? "disabled" : ""}>⤒</button>
          <button type="button" data-action="move-routine-up" data-id="${routine.id}"
            title="앞으로" ${index === 0 ? "disabled" : ""}>↑</button>
          <button type="button" data-action="move-routine-down" data-id="${routine.id}"
            title="뒤로" ${index === total - 1 ? "disabled" : ""}>↓</button>
          <button type="button" data-action="move-routine-bottom" data-id="${routine.id}"
            title="맨 아래로" ${index === total - 1 ? "disabled" : ""}>⤓</button>
          <button type="button" data-action="uncheck-routine" data-id="${last ? last.id : 0}"
            title="${attr(`${day.spoken}의 마지막 체크 거두기`)}" ${day.future || !last ? "disabled" : ""}>−1</button>
          <button class="primary" type="button" data-action="check-routine" data-id="${routine.id}" data-date="${attr(day.date)}"
            title="${attr(`${day.spoken}에 수행 +1`)}" ${day.future ? "disabled" : ""}>+1</button>
        </div>
      </div>
      ${routine.note ? `<p>${escapeHtml(routine.note)}</p>` : ""}
      <form class="formGrid" data-form="memo">
        <input type="hidden" name="routineId" value="${routine.id}">
        <input type="hidden" name="date" value="${attr(day.date)}">
        <div class="field full">
          <label for="memo-${routine.id}">메모${day.date === todayIso() ? "" : ` (${escapeHtml(day.spoken)}로 적힘)`}</label>
          <textarea id="memo-${routine.id}" name="body" required ${day.future ? "disabled placeholder=\"오늘 뒤 날에는 적을 수 없습니다.\"" : ""}></textarea>
        </div>
        <div class="actions field full">
          <button type="submit" ${day.future ? "disabled" : ""}>메모 저장</button>
          <button type="button" data-action="edit-routine" data-id="${routine.id}">수정</button>
          <button class="danger" type="button" data-action="delete-routine" data-id="${routine.id}">삭제</button>
        </div>
      </form>
      ${memos.length ? `<div class="itemList">${memos.slice(0, 4).map(memoCard).join("")}</div>` : ""}
    </article>
  `;
}

/** 루틴 고치기 창의 요일 차례 — 월요일부터(앱 `RoutineStatsCalculator.WEEK_ORDER`). ISO 번호입니다. */
const routineWeekOrder = [1, 2, 3, 4, 5, 6, 7];

/** 요일 줄에서 오늘 앞(과 뒤)에 놓는 날 수. 앱 `RoutineDays.DAYS_AROUND`와 같습니다. */
const routineDaysAround = 3;

/** 오늘을 가운데 둔 줄에서 [offset]주 떨어진 줄의 첫날(앱 `RoutineDays.rowStart`). */
function routineRowStart(today, offset) {
  return shiftIso(today, -routineDaysAround + offset * 7);
}

/** "16일(월)". 그날을 부르는 말(앱 `RoutineDays.label`). */
function routineDayLabel(iso) {
  return `${Number(iso.slice(8, 10))}일(${weekdayLabels[new Date(`${iso}T00:00:00`).getDay()]})`;
}

/**
 * 줄 위에 적는 그 줄의 이름(앱 `RoutineDays.rowLabel`) — "오늘 앞뒤 · 11월 19일 ~ 25일", "1주 전 · 11월 12일 ~ 18일".
 * 해는 오늘과 다를 때만 적고, 줄이 해를 넘기면 끝날에도 붙입니다.
 */
function routineRowLabel(rowStart, today) {
  const weeksAgo = Math.round((new Date(`${routineRowStart(today, 0)}T00:00:00`) - new Date(`${rowStart}T00:00:00`)) / (7 * 86400000));
  const name = weeksAgo === 0 ? "오늘 앞뒤" : weeksAgo > 0 ? `${weeksAgo}주 전` : `${-weeksAgo}주 뒤`;
  const end = shiftIso(rowStart, 6);
  const [sy, sm, sd] = rowStart.split("-").map(Number);
  const [ey, em, ed] = end.split("-").map(Number);
  const from = `${sy !== Number(today.slice(0, 4)) ? `${sy}년 ` : ""}${sm}월 ${sd}일`;
  const to = ey !== sy ? `${ey}년 ${em}월 ${ed}일` : em !== sm ? `${em}월 ${ed}일` : `${ed}일`;
  return `${name} · ${from} ~ ${to}`;
}

/** 고른 날. 고른 날이 지금 줄에 없으면(줄을 넘겼으면) 그 줄에서 같은 요일의 날입니다. */
function routineDayView(today) {
  if (state.routineDay === "ALL") {
    return { all: true, date: today, label: "전체", spoken: "오늘", future: false };
  }
  const rowStart = routineRowStart(today, state.routineRowOffset);
  const days = Array.from({ length: 7 }, (_, step) => shiftIso(rowStart, step));
  let date = state.routineDay && days.includes(state.routineDay) ? state.routineDay : null;
  if (!date) {
    const wanted = isoWeekdayOf(state.routineDay || today);
    date = days.find((candidate) => isoWeekdayOf(candidate) === wanted);
  }
  const spoken = date === today ? "오늘" : routineDayLabel(date);
  return { all: false, date, label: spoken, spoken, future: date > today };
}

/** ‹ 일곱 날 › 전체. 앞으로는 오늘 가운데 줄까지만 갑니다(앱과 같게). */
function routineDayRow(today, day) {
  const rowStart = routineRowStart(today, state.routineRowOffset);
  const days = Array.from({ length: 7 }, (_, step) => shiftIso(rowStart, step));
  return `
    <div class="dayRow" role="group" aria-label="요일 줄">
      <button type="button" data-action="routine-row-prev" title="이레 앞으로" aria-label="이레 앞으로">‹</button>
      ${days.map((iso) => `
        <button type="button" class="dayPill${!day.all && iso === day.date ? " selected" : ""}${iso === today ? " today" : ""}${iso > today ? " future" : ""}"
          data-action="routine-day" data-date="${attr(iso)}" aria-pressed="${!day.all && iso === day.date}">
          <span>${weekdayLabels[new Date(`${iso}T00:00:00`).getDay()]}</span><strong>${Number(iso.slice(8, 10))}</strong>
        </button>`).join("")}
      <button type="button" data-action="routine-row-next" title="이레 뒤로" aria-label="이레 뒤로" ${state.routineRowOffset >= 0 ? "disabled" : ""}>›</button>
      <button type="button" class="dayPill all${day.all ? " selected" : ""}" data-action="routine-day" data-date="ALL" aria-pressed="${day.all}">전체</button>
    </div>
    <p class="hint">${escapeHtml(routineRowLabel(rowStart, today))}</p>
  `;
}

function memoCard(memo) {
  return `
    <div class="item">
      <p>${escapeHtml(memo.body)}</p>
      <div class="actions">
        <span class="chip">${formatDate(memo.createdAt)}</span>
        <button class="danger" type="button" data-action="delete-memo" data-id="${memo.id}">삭제</button>
      </div>
    </div>
  `;
}

function eventCard(event) {
  return `
    <article class="item">
      <div class="itemHeader">
        <div>
          <h3>${escapeHtml(event.contentTitle || "제목 없음")}</h3>
          <div class="meta">
            <span class="chip">${labelForEvent(event.eventType)}</span>
            <span class="chip">${labelForType(event.contentType)}</span>
            <span class="chip">${formatDate(event.occurredAt)}</span>
          </div>
        </div>
        <button class="danger" type="button" data-action="delete-event" data-id="${event.id}">삭제</button>
      </div>
    </article>
  `;
}

function todaySummary() {
  const confirmedIds = new Set();
  const counts = new Map();
  for (const event of state.snapshot.exposureEvents) {
    if (!isToday(event.occurredAt)) continue;
    if (event.eventType === "CONFIRMED") confirmedIds.add(event.contentItemId);
    if (event.eventType === "SHOWN" || event.eventType === "CONFIRMED") {
      const key = event.contentTitle || "제목 없음";
      counts.set(key, (counts.get(key) || 0) + 1);
    }
  }
  const lines = [...counts.entries()]
    .sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]))
    .map(([title, count]) => ({ title, count }));
  return { confirmedIds, lines };
}

/** 오늘까지 마감인데 아직 안 끝낸 일. 지난 일도 오늘 할 일로 봅니다. */
function remainingTodayTodos() {
  const today = todayIso();
  return state.snapshot.todos.filter((todo) => !todo.doneAt && Boolean(todo.dueDate) && todo.dueDate <= today);
}

function summaryLine(line) {
  return `
    <div class="item">
      <div class="itemHeader">
        <h3>${escapeHtml(line.title)}</h3>
        <span class="chip">${line.count}회</span>
      </div>
    </div>
  `;
}

function filteredItems() {
  const query = state.query.trim().toLowerCase();
  return [...state.snapshot.items]
    .filter((item) => !ownTabTypes.includes(item.type))
    .filter((item) => state.typeFilter === "ALL" || item.type === state.typeFilter)
    .filter((item) => !state.categoryFilter || item.category === state.categoryFilter)
    .filter((item) => {
      if (!query) return true;
      const memoBodies = state.snapshot.contentMemos
        .filter((memo) => memo.contentItemId === item.id)
        .map((memo) => memo.body);
      return [item.title, item.body, item.author, item.category, ...(item.tags || []), ...memoBodies]
        .join(" ")
        .toLowerCase()
        .includes(query);
    })
    .sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0));
}

function categoryOptions() {
  return [...new Set(state.snapshot.items.map((item) => item.category).filter(Boolean))].sort((a, b) =>
    a.localeCompare(b),
  );
}

/**
 * 루틴을 하루에 밟는 차례대로 늘어놓습니다.
 *
 * 서버 `sortedRoutines`·앱 `RoutineOrder.sorted`와 같은 줄이어야 합니다.
 * 번호가 겹치면(두 기기에서 각각 만든 루틴이 만난 경우) 만든 지 오래된 쪽이 앞입니다.
 */
function sortedRoutines(routines) {
  // syncId는 글자 코드 그대로 견줍니다. 지역 규칙(localeCompare)을 쓰면 앞의 두 곳과 줄이 어긋납니다.
  const compareText = (a, b) => {
    const left = String(a || "");
    const right = String(b || "");
    if (left === right) return 0;
    return left < right ? -1 : 1;
  };
  return [...(routines || [])].sort(
    (a, b) =>
      (Number(a.orderIndex) || 0) - (Number(b.orderIndex) || 0) ||
      (Number(a.createdAt) || 0) - (Number(b.createdAt) || 0) ||
      compareText(a.syncId, b.syncId),
  );
}

function groupBy(items, key) {
  const grouped = new Map();
  for (const item of items) {
    const value = item[key];
    if (!grouped.has(value)) grouped.set(value, []);
    grouped.get(value).push(item);
  }
  return grouped;
}

function findById(items, id) {
  return items.find((item) => Number(item.id) === Number(id));
}

function stat(label, value) {
  return `<div class="stat"><strong>${escapeHtml(String(value))}</strong><span>${escapeHtml(label)}</span></div>`;
}

function empty(message) {
  return `<div class="empty">${escapeHtml(message)}</div>`;
}

function option(value, label, selected) {
  return `<option value="${attr(value)}" ${String(value) === String(selected ?? "") ? "selected" : ""}>${escapeHtml(label)}</option>`;
}

function splitCsv(value) {
  return String(value || "")
    .split(",")
    .map((part) => part.trim())
    .filter(Boolean);
}

function isToday(timestamp) {
  const date = new Date(timestamp || 0);
  const now = new Date();
  return (
    date.getFullYear() === now.getFullYear() &&
    date.getMonth() === now.getMonth() &&
    date.getDate() === now.getDate()
  );
}

/** 앱과 같은 `yyyy-MM-dd`. toISOString은 UTC라 저녁에 하루 밀리므로 쓰지 않습니다. */
function todayIso() {
  const now = new Date();
  return `${now.getFullYear()}-${pad2(now.getMonth() + 1)}-${pad2(now.getDate())}`;
}

/** datetime-local 입력은 지역 시각 문자열입니다. 저장은 epoch millis로 합니다. */
function toLocalInput(timestamp) {
  if (!timestamp) return "";
  const date = new Date(timestamp);
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}T${pad2(date.getHours())}:${pad2(date.getMinutes())}`;
}

function fromLocalInput(value) {
  const text = String(value || "").trim();
  if (!text) return null;
  const parsed = new Date(text).getTime();
  return Number.isFinite(parsed) ? parsed : null;
}

function pad2(value) {
  return String(value).padStart(2, "0");
}

function formatDate(timestamp) {
  if (!timestamp) return "";
  return new Intl.DateTimeFormat("ko-KR", {
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
  }).format(new Date(timestamp));
}

function labelForType(type) {
  return { QUOTE: "글귀", IDEA: "아이디어", LINK: "링크", VIDEO: "영상", INBOX: "임시저장소", MEMO: "메모", NOT_TO_DO: "금지", CONCEPT: "개념", PRINCIPLE: "원칙", VISION: "이상향", GOAL: "목표", ROLE_MODEL: "롤모델", HAPPY_MOMENT: "행복한 순간", LIKE: "좋아하는 것" }[type] || type || "";
}

function labelForEvent(type) {
  return { SURFACED: "노출", SHOWN: "열람", CONFIRMED: "확인" }[type] || type || "";
}

function downloadSnapshot() {
  const blob = new Blob([JSON.stringify(state.snapshot, null, 2)], { type: "application/json" });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = `app-good-words-server-${new Date().toISOString().slice(0, 10)}.json`;
  anchor.click();
  URL.revokeObjectURL(url);
}

function showToast(message) {
  toast.textContent = message;
  toast.classList.add("show");
  window.clearTimeout(showToast.timer);
  showToast.timer = window.setTimeout(() => toast.classList.remove("show"), 1800);
}

function escapeHtml(value = "") {
  return String(value)
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#039;");
}

function attr(value = "") {
  return escapeHtml(value);
}

/**
 * 원문 주소. http·https만 링크로 겁니다(보안 점검, 2026-12-16) — `javascript:` 주소를 링크로 걸면 누르는 순간 이
 * 화면에서 스크립트가 돌아, 브라우저에 둔 접속 키를 가져갈 수 있습니다. 공유로 들어온 글도 여기에 옵니다.
 * 다른 꼴은 글자로만 보입니다.
 */
function sourceLink(url) {
  const raw = String(url || "").trim();
  let safe = false;
  try {
    safe = ["http:", "https:"].includes(new URL(raw).protocol);
  } catch {
    safe = false;
  }
  return safe
    ? `<a href="${attr(raw)}" target="_blank" rel="noopener noreferrer">${escapeHtml(raw)}</a>`
    : `<span>${escapeHtml(raw)}</span>`;
}

/**
 * 톡 찍어 둔 기분.
 *
 * 여기서는 읽기만 합니다. 기분은 그날 그때 찍는 것이라, 나중에 웹에서 고쳐 넣으면
 * 그때 어땠는지가 아니라 지금 기억하는 것이 남습니다.
 */
/**
 * 걷기(사용자가 정함, 2026-11-07). 앱이 Health Connect에서 읽은 날마다의 걸음 수와 기록한 걷기를 보여 줍니다.
 *
 * **지도 타일은 불러오지 않고 지나온 길의 모양만 그립니다.** 브라우저가 바깥 지도 서버에 타일을 청하면 이 서버의
 * 주소(Tailscale 이름)가 함께 전해집니다. 읽기만 합니다 — 지우기는 앱의 걷기 화면에서 합니다.
 */
function renderWalks() {
  const days = walkDays(state.snapshot.stepCounts || [], state.snapshot.walks || []);
  app.innerHTML = `
    <section>
      <h2 class="sectionTitle">걷기 ${days.length}일</h2>
      <p class="meta">앱이 Health Connect에서 읽은 걸음 수와 기록한 걷기입니다. 지나온 길은 지도 없이 모양만 그립니다.</p>
      <div class="itemList">
        ${days.length ? days.map(([date, day]) => `
          <article class="item">
            <h3>${escapeHtml(date)}</h3>
            ${day.steps > 0 ? `<p>${escapeHtml(formatWalkSteps(day.steps))}</p>` : ""}
            ${day.walks.map(walkCard).join("")}
          </article>
        `).join("") : empty("아직 걷기 기록이 없습니다.")}
      </div>
    </section>
  `;
}

/**
 * 날짜별로 묶습니다. 최근 날이 먼저, 하루 안의 걷기는 시작한 차례입니다.
 * 같은 날 걸음 수가 둘이면 큰 쪽입니다(앱 `Walking.stepsByDate`와 같게 — 같은 하루를 두 기기가 따로 읽은 것).
 */
function walkDays(stepCounts, walks) {
  const days = new Map();
  const dayOf = (date) => {
    if (!days.has(date)) days.set(date, { steps: 0, walks: [] });
    return days.get(date);
  };
  for (const count of stepCounts) {
    const date = String(count.date || "");
    if (!date) continue;
    const entry = dayOf(date);
    entry.steps = Math.max(entry.steps, Number(count.steps) || 0);
  }
  for (const walk of walks) {
    if (!(walk.startedAt > 0) || !(walk.endedAt >= walk.startedAt)) continue;
    dayOf(walkLocalDate(walk.startedAt)).walks.push(walk);
  }
  for (const entry of days.values()) entry.walks.sort((a, b) => a.startedAt - b.startedAt);
  return [...days].sort(([a], [b]) => (a < b ? 1 : a > b ? -1 : 0));
}

function walkLocalDate(millis) {
  const at = new Date(millis);
  return `${at.getFullYear()}-${String(at.getMonth() + 1).padStart(2, "0")}-${String(at.getDate()).padStart(2, "0")}`;
}

function walkClock(millis) {
  const at = new Date(millis);
  return `${String(at.getHours()).padStart(2, "0")}:${String(at.getMinutes()).padStart(2, "0")}`;
}

function walkCard(walk) {
  const points = decodePolyline(String(walk.path || ""));
  const numbers = [
    formatWalkDistance(Number(walk.distanceMeters) || 0),
    formatWalkDuration(walk.endedAt - walk.startedAt),
    ...(walk.steps > 0 ? [formatWalkSteps(walk.steps)] : []),
  ].join(" · ");
  return `
    <div class="walk">
      ${points.length >= 2 ? walkSketch(points) : ""}
      <p class="meta">${escapeHtml(walkClock(walk.startedAt))}–${escapeHtml(walkClock(walk.endedAt))} · ${escapeHtml(numbers)}</p>
    </div>`;
}

/** 앱 `Walking.formatSteps`와 같은 꼴(`6,240걸음`). */
function formatWalkSteps(steps) {
  return `${Number(steps).toLocaleString("ko-KR")}걸음`;
}

/** 앱 `Walking.formatDistance`와 같은 꼴. 1km 아래는 미터, 위는 소수 한 자리 km. */
function formatWalkDistance(meters) {
  return meters < 1000 ? `${Math.max(0, Math.trunc(meters))}m` : `${(meters / 1000).toFixed(1)}km`;
}

/** 앱 `Walking.formatDuration`과 같은 꼴(`32분`, `1시간 5분`). 1분이 안 되면 1분입니다. */
function formatWalkDuration(millis) {
  const minutes = Math.max(1, Math.floor(millis / 60000));
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  if (hours === 0) return `${rest}분`;
  return rest === 0 ? `${hours}시간` : `${hours}시간 ${rest}분`;
}

/** 앱 `WalkPath.decode`와 같은 풀이(구글 polyline, 소수 다섯째 자리). 깨진 곳이 있으면 거기까지만입니다. */
function decodePolyline(path) {
  const points = [];
  let index = 0;
  let lat = 0;
  let lng = 0;
  const next = () => {
    let result = 0;
    let shift = 0;
    for (;;) {
      if (index >= path.length || shift > 30) return null;
      const chunk = path.charCodeAt(index) - 63;
      index += 1;
      if (chunk < 0 || chunk > 63) return null;
      result |= (chunk & 0x1f) << shift;
      shift += 5;
      if (chunk < 0x20) break;
    }
    return result & 1 ? ~(result >> 1) : result >> 1;
  };
  while (index < path.length) {
    const dLat = next();
    if (dLat === null) break;
    const dLng = next();
    if (dLng === null) break;
    lat += dLat;
    lng += dLng;
    points.push([lat / 1e5, lng / 1e5]);
  }
  return points;
}

/** 앱 `MapTiles.project`와 같은 메르카토르로 길의 모양만 그립니다. 지도 타일은 없습니다. */
function walkSketch(points) {
  const width = 320;
  const height = 200;
  const pad = 14;
  const world = points.map(([lat, lng]) => {
    const rad = (Math.max(-85.05112878, Math.min(85.05112878, lat)) * Math.PI) / 180;
    return [(lng + 180) / 360, (1 - Math.log(Math.tan(rad) + 1 / Math.cos(rad)) / Math.PI) / 2];
  });
  const xs = world.map(([x]) => x);
  const ys = world.map(([, y]) => y);
  const minX = Math.min(...xs);
  const minY = Math.min(...ys);
  const spanX = Math.max(...xs) - minX || 1e-9;
  const spanY = Math.max(...ys) - minY || 1e-9;
  const scale = Math.min((width - 2 * pad) / spanX, (height - 2 * pad) / spanY);
  const offsetX = (width - spanX * scale) / 2;
  const offsetY = (height - spanY * scale) / 2;
  const at = ([x, y]) => [offsetX + (x - minX) * scale, offsetY + (y - minY) * scale];
  const line = world.map((point) => at(point).map((value) => value.toFixed(1)).join(",")).join(" ");
  const [startX, startY] = at(world[0]);
  const [endX, endY] = at(world[world.length - 1]);
  return `<svg class="walkSketch" viewBox="0 0 ${width} ${height}" role="img" aria-label="지나온 길">` +
    `<polyline points="${line}" fill="none" stroke="#0ea5e9" stroke-width="3" stroke-linejoin="round" stroke-linecap="round"/>` +
    `<circle cx="${startX.toFixed(1)}" cy="${startY.toFixed(1)}" r="5" fill="#2e7d32"/>` +
    `<circle cx="${endX.toFixed(1)}" cy="${endY.toFixed(1)}" r="5" fill="#0ea5e9"/></svg>`;
}

function renderMoods() {
  const days = moodDays(state.snapshot.moodLogs || []);
  app.innerHTML = `
    <section>
      <h2 class="sectionTitle">기분 ${days.length}일</h2>
      <p class="meta">앱에서 찍어 둔 기분입니다. 하루 안의 흐름을 시각순으로 봅니다.</p>
      <div class="itemList">
        ${days.length ? days.map(([date, logs]) => `
          <article class="item">
            <h3>${escapeHtml(date)}</h3>
            ${logs.map(moodCard).join("")}
          </article>
        `).join("") : empty("아직 찍어 둔 기분이 없습니다.")}
      </div>
    </section>
  `;
}

/** 날짜는 최근 것이 먼저, 하루 안은 누른 차례입니다(사용자가 정함, 2026-10-29). */
function moodDays(logs) {
  const days = new Map();
  const ordered = [...logs].sort((a, b) =>
    // 앱 DayMood와 같이 updatedAt·createdAt·syncId 순입니다. localeCompare는 기기 언어마다
    // 동률의 차례가 달라질 수 있어 syncId는 코드 단위로 견줍니다.
    (a.updatedAt - b.updatedAt) || (a.createdAt - b.createdAt) ||
    (a.syncId < b.syncId ? -1 : a.syncId > b.syncId ? 1 : 0),
  );
  for (const log of ordered) {
    const date = String(log.entryDate || "");
    if (!days.has(date)) days.set(date, []);
    days.get(date).push(log);
  }
  return [...days].sort(([a], [b]) => a < b ? 1 : a > b ? -1 : 0);
}

function moodTime(log) {
  // 옛 기록은 고칠 때 updatedAt만 바뀌었습니다. 남아 있는 기분을 고른 때를 표시합니다(앱 DayMood와 같게).
  const at = new Date(log.updatedAt);
  return `${String(at.getHours()).padStart(2, "0")}:${String(at.getMinutes()).padStart(2, "0")}`;
}

function moodCard(log) {
  const option = moodOptions.find((choice) => choice.code === log.mood);
  return `
    <p><span class="chip">${escapeHtml(moodTime(log))}</span>
      ${escapeHtml(option ? `${option.emoji} ${option.label}` : log.mood || "")}</p>
  `;
}

/**
 * AI가 써 준 돌아보기.
 *
 * 여기서는 읽기만 합니다. 만드는 것은 앱이 합니다. 무엇을 보낼지(일기 본문을 실을지 같은 것)는
 * 사용자가 앱에서 정해 두는데, 웹에서 따로 부르면 그 뜻이 조용히 뒤집힐 수 있습니다.
 */
function renderGrowth() {
  const reports = [...(state.snapshot.growthReports || [])].sort(
    (a, b) => (Number(b.createdAt) || 0) - (Number(a.createdAt) || 0),
  );
  app.innerHTML = `
    <section>
      <h2 class="sectionTitle">돌아보기 ${reports.length}편</h2>
      <p class="meta">앱에서 받아 둔 글입니다. 새로 받는 것은 앱에서 합니다.</p>
      <div class="itemList">
        ${reports.length ? reports.map(growthCard).join("") : empty("아직 받은 돌아보기가 없습니다.")}
      </div>
    </section>
  `;
}

function growthCard(report) {
  const lines = (title, values) =>
    values && values.length
      ? `<p><strong>${title}</strong></p><ul>${values.map((line) => `<li>${escapeHtml(line)}</li>`).join("")}</ul>`
      : "";
  return `
    <article class="item">
      <div class="itemHeader">
        <div>
          <h3>${escapeHtml(report.period || "")} 돌아보기</h3>
          <div class="meta">
            <span class="chip">${escapeHtml(report.periodStart)} ~ ${escapeHtml(report.periodEnd)}</span>
            ${report.model ? `<span class="chip">${escapeHtml(report.model)}</span>` : ""}
          </div>
        </div>
      </div>
      ${lines("잘한 점", report.strengths)}
      ${lines("다음 걸음", report.improvements)}
      ${report.suggestedQuote ? `<p><strong>추천 글귀</strong><br>${escapeHtml(report.suggestedQuote)}</p>` : ""}
      ${lines("해 볼 만한 루틴", report.suggestedRoutines)}
      ${report.guide ? `<p><strong>가이드</strong><br>${escapeHtml(report.guide)}</p>` : ""}
    </article>
  `;
}
