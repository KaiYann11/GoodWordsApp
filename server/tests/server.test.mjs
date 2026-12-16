import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { chmod, mkdir, mkdtemp, rm, writeFile } from "node:fs/promises";
import { createServer } from "node:http";
import { tmpdir } from "node:os";
import { delimiter, dirname, join } from "node:path";
import { after, before, describe, it } from "node:test";
import { fileURLToPath } from "node:url";

const serverScript = join(dirname(fileURLToPath(import.meta.url)), "..", "app_good_words_server.mjs");
const apiKey = "test-api-key";

let child;
let workDir;
let baseUrl;
/** 가짜 `claude`·`codex`가 놓인 폴더. 진짜 CLI를 돌리면 시험마다 값이 들고 답이 매번 다릅니다. */
let fakeCliDir;
/** 가짜 Ollama. 진짜에 물으면 한 번에 1분이 걸리고 답이 매번 다릅니다. */
let fakeOllama;
let serverCount = 0;

/**
 * 서버를 띄우고 붙은 주소를 돌려줍니다.
 *
 * 포트는 OS가 고릅니다(`--port 0`). 고정 포트를 쓰면 이 PC에 설치된 서버(8765)와 겹칠 수
 * 있고, 그러면 시험이 남의 DB에 요청을 보냅니다. 환경 변수를 달리 주어야 하는 시험(CLI를
 * 못 찾는 경우 등)은 하나 더 띄우고 다 쓰면 `stop()`을 부릅니다.
 */
async function startServer(env = {}) {
  const label = `server${serverCount++ || ""}`;
  const process_ = spawn(
    process.execPath,
    [serverScript, "--host", "127.0.0.1", "--port", "0", "--db", join(workDir, `${label}.db.json`), "--api-key", apiKey],
    { stdio: ["ignore", "pipe", "pipe"], env: { ...process.env, ...env } },
  );
  process_.stderr.on("data", (chunk) => console.error(`[${label}] ${chunk}`));
  const url = await new Promise((resolvePort, rejectPort) => {
    let output = "";
    process_.stdout.on("data", (chunk) => {
      output += chunk;
      const match = output.match(/running at (http:\/\/127\.0\.0\.1:\d+)/);
      if (match) resolvePort(match[1]);
    });
    process_.on("exit", (code) => rejectPort(new Error(`서버가 먼저 끝났습니다(${code}).`)));
  });
  await waitForServer(url);
  return { url, stop: () => process_.kill() };
}

/**
 * 진짜 Ollama 대신 돌 가짜를 띄웁니다.
 *
 * 서버가 Ollama에 보낸 본문을 그대로 답 글로 돌려주어, 시험이 무엇이 나갔는지 볼 수 있게 합니다.
 * 받아 둔 모델 목록에는 가장 최근에 받은 임베딩 모델을 끼워 둡니다 — 대화를 못 하는 모델이라
 * 서버가 기본으로 고르면 안 됩니다.
 */
async function startFakeOllama() {
  const server = createServer(async (request, response) => {
    const send = (status, body) => {
      response.writeHead(status, { "Content-Type": "application/json" });
      response.end(JSON.stringify(body));
    };
    if (request.method === "GET" && request.url === "/api/tags") {
      send(200, {
        models: [
          { name: "llama3.2:3b", modified_at: "2026-03-01T10:00:00+09:00", capabilities: ["completion"] },
          { name: "nomic-embed-text:latest", modified_at: "2026-10-01T09:00:00.123456789+09:00", capabilities: ["embedding"] },
          { name: "qwen3.6:27b", modified_at: "2026-06-26T00:45:45.72457708+09:00", capabilities: ["completion", "thinking"] },
        ],
      });
      return;
    }
    if (request.method === "POST" && request.url === "/api/chat") {
      let raw = "";
      for await (const chunk of request) raw += chunk;
      const body = JSON.parse(raw);
      // 답하지 않고 붙들고 있습니다. 서버가 시간을 넘기면 끊어야 합니다.
      if (body.model === "slow-model") return;
      if (body.model === "missing-model") {
        send(404, { error: 'model "missing-model" not found, try pulling it first' });
        return;
      }
      send(200, {
        model: body.model,
        message: { role: "assistant", content: JSON.stringify(body), thinking: "생각한 내용" },
        done: true,
      });
      return;
    }
    send(404, { error: "not found" });
  });
  await new Promise((resolveListen) => server.listen(0, "127.0.0.1", resolveListen));
  return {
    url: `http://127.0.0.1:${server.address().port}`,
    stop: () => {
      server.closeAllConnections();
      server.close();
    },
  };
}

/**
 * 열쇠로 부르는 두 API(Claude·OpenAI)의 가짜. 뿌리 주소를 `/anthropic`·`/openai`로 나눠 한 서버가 둘 다 받습니다
 * (`APP_GOOD_WORDS_ANTHROPIC_BASE_URL`·`APP_GOOD_WORDS_OPENAI_BASE_URL`).
 *
 * 받은 요청은 `seen`에 남겨 무엇이 어떤 머리말로 나갔는지 시험이 볼 수 있게 합니다. 열쇠가 다르면 진짜처럼 401을 줍니다.
 */
async function startFakeApis() {
  const seen = [];
  const server = createServer(async (request, response) => {
    const send = (status, body) => {
      response.writeHead(status, { "Content-Type": "application/json" });
      response.end(JSON.stringify(body));
    };
    const url = new URL(request.url, "http://fake");
    let raw = "";
    for await (const chunk of request) raw += chunk;
    const body = raw ? JSON.parse(raw) : null;
    seen.push({ method: request.method, path: url.pathname, query: Object.fromEntries(url.searchParams), headers: request.headers, body });

    if (url.pathname.startsWith("/anthropic/") && request.headers["x-api-key"] !== "test-anthropic-key") {
      send(401, { type: "error", error: { type: "authentication_error", message: "invalid x-api-key" } });
      return;
    }
    if (url.pathname.startsWith("/openai/") && request.headers.authorization !== "Bearer test-openai-key") {
      send(401, { error: { message: "Incorrect API key provided" } });
      return;
    }
    if (request.method === "GET" && url.pathname === "/anthropic/v1/models") {
      // 두 쪽으로 나눠 준다. 서버가 last_id로 다음 쪽을 받아야 Sonnet·Haiku가 보인다.
      if (url.searchParams.get("after_id") === "claude-opus-5-5") {
        send(200, {
          data: [
            { type: "model", id: "claude-sonnet-5-5", display_name: "Claude Sonnet 5.5", created_at: "2026-09-01T00:00:00Z" },
            { type: "model", id: "claude-haiku-4-5-20251001", display_name: "Claude Haiku 4.5", created_at: "2025-10-01T00:00:00Z" },
          ],
          has_more: false,
          first_id: "claude-sonnet-5-5",
          last_id: "claude-haiku-4-5-20251001",
        });
      } else {
        send(200, {
          data: [
            { type: "model", id: "claude-fable-5-2", display_name: "Claude Fable 5.2", created_at: "2026-11-01T00:00:00Z" },
            { type: "model", id: "claude-opus-5-5", display_name: "Claude Opus 5.5", created_at: "2026-10-01T00:00:00Z" },
          ],
          has_more: true,
          first_id: "claude-fable-5-2",
          last_id: "claude-opus-5-5",
        });
      }
      return;
    }
    if (request.method === "POST" && url.pathname === "/anthropic/v1/messages") {
      send(200, {
        type: "message",
        role: "assistant",
        model: body.model,
        content: [{ type: "text", text: JSON.stringify({ system: body.system, model: body.model }) }],
        stop_reason: "end_turn",
      });
      return;
    }
    if (request.method === "GET" && url.pathname === "/openai/v1/models") {
      // 진짜 목록처럼 그림·임베딩·실시간 모델이 섞여 있고 차례도 뒤죽박죽이다.
      send(200, {
        object: "list",
        data: [
          { id: "gpt-6-luna", object: "model", created: 100 },
          { id: "text-embedding-3-large", object: "model", created: 300 },
          { id: "gpt-6.1-terra", object: "model", created: 200 },
          { id: "gpt-image-1", object: "model", created: 400 },
          { id: "o4-mini", object: "model", created: 50 },
          { id: "gpt-4o-realtime-preview", object: "model", created: 500 },
        ],
      });
      return;
    }
    if (request.method === "POST" && url.pathname === "/openai/v1/chat/completions") {
      // 별칭으로 물어도 답에는 날짜가 붙은 실제 판이 온다.
      send(200, {
        model: `${body.model}-2026-11-01`,
        choices: [{ message: { role: "assistant", content: JSON.stringify({ model: body.model }) } }],
      });
      return;
    }
    send(404, { error: { message: "not found" } });
  });
  await new Promise((resolveListen) => server.listen(0, "127.0.0.1", resolveListen));
  return {
    url: `http://127.0.0.1:${server.address().port}`,
    seen,
    stop: () => {
      server.closeAllConnections();
      server.close();
    },
  };
}

/** Codex CLI가 받아 두는 모델 목록 파일을 흉내 낸 폴더를 만듭니다(`CODEX_HOME`). 계정 칸도 진짜처럼 넣어 둡니다. */
async function writeFakeCodexHome(dir) {
  await mkdir(dir, { recursive: true });
  await writeFile(
    join(dir, "models_cache.json"),
    JSON.stringify({
      fetched_at: "2026-11-25T00:00:00Z",
      identity: "someone@example.com",
      models: [
        { slug: "gpt-6-luna", display_name: "GPT-6-Luna", visibility: "list", priority: 6 },
        { slug: "gpt-reserve", display_name: "GPT-Reserve", visibility: "hide", priority: 2 },
        { slug: "gpt-6.1-terra", display_name: "GPT-6.1 Terra", visibility: "list", priority: 1 },
        { slug: "no-priority", visibility: "list" },
      ],
    }),
    "utf8",
  );
}

/**
 * 진짜 CLI 대신 돌 가짜를 만듭니다.
 *
 * 서버가 CLI에 무엇을 어떻게 건네는지(표준 입력·파일·인자)를 그대로 되돌려 주어 시험이 볼 수
 * 있게 합니다. Windows에서는 `.cmd`가 있어야 서버가 찾고 `cmd.exe`를 거쳐 돌기 때문에,
 * 실제 배포와 같은 길을 밟습니다.
 */
async function writeFakeClis(dir) {
  await mkdir(dir, { recursive: true });
  const fakeClaude = `
const fs = require("node:fs");
const args = process.argv.slice(2);
const stdin = fs.readFileSync(0, "utf8");
const flag = (name) => { const index = args.indexOf(name); return index >= 0 ? args[index + 1] : undefined; };
const model = flag("--model") || "";
if (model === "broken-model") {
  console.log(JSON.stringify({ type: "result", is_error: true, result: "모델을 찾을 수 없습니다" }));
  process.exit(1);
}
// 답을 영영 주지 않는 CLI. 서버가 기다리다 끝내는지 본다.
if (model === "slow-model") {
  setTimeout(() => {}, 60_000);
} else {
  const system = flag("--system-prompt-file") ? fs.readFileSync(flag("--system-prompt-file"), "utf8") : "";
  const output = {
    type: "result", subtype: "success", is_error: false,
    result: JSON.stringify({ system, user: stdin, model, args, cwd: process.cwd() }),
  };
  // 진짜 CLI처럼 별칭·기본 모델을 실제 이름으로 풀어 modelUsage에 싣는다. 곁일에 작은 모델을 조금 쓰기도 한다.
  // "no-usage"는 쓴 모델을 알려 주지 않는 옛 CLI다.
  const answered = { opus: "claude-opus-5-5", sonnet: "claude-sonnet-5-5", haiku: "claude-haiku-5-5", "": "claude-sonnet-5-5" }[model] || model;
  if (model !== "no-usage") {
    output.modelUsage = {
      "claude-haiku-5-5": { inputTokens: 40, outputTokens: 3 },
      [answered]: { inputTokens: 900, outputTokens: 120 },
    };
  }
  console.log(JSON.stringify(output));
}
`;
  const fakeCodex = `
const fs = require("node:fs");
const args = process.argv.slice(2);
const stdin = fs.readFileSync(0, "utf8");
const flag = (name) => { const index = args.indexOf(name); return index >= 0 ? args[index + 1] : undefined; };
const model = flag("--model") || "";
if (model === "broken-model") {
  process.stderr.write("OpenAI Codex v0.0.0\\n--------\\n");
  process.stderr.write('ERROR: {"type":"error","error":{"message":"이 모델은 쓸 수 없습니다"}}\\n');
  process.exit(1);
}
// 진짜 CLI처럼 머리말에 쓸 모델을 찍는다. --model 없이 돌리면 CLI의 기본 모델이다.
process.stderr.write("OpenAI Codex v0.0.0\\n--------\\nworkdir: " + process.cwd() + "\\nmodel: " + (model || "gpt-6.1-terra") + "\\nprovider: openai\\n--------\\n");
fs.writeFileSync(flag("--output-last-message"), JSON.stringify({ input: stdin, model, args, cwd: process.cwd() }));
console.log("done");
`;
  for (const [name, script] of [["claude", fakeClaude], ["codex", fakeCodex]]) {
    await writeFile(join(dir, `${name}.cjs`), script, "utf8");
    if (process.platform === "win32") {
      await writeFile(join(dir, `${name}.cmd`), `@echo off\r\nnode "%~dp0${name}.cjs" %*\r\n`, "utf8");
    } else {
      const launcher = join(dir, name);
      await writeFile(launcher, `#!/bin/sh\nexec node "$(dirname "$0")/${name}.cjs" "$@"\n`, "utf8");
      await chmod(launcher, 0o755);
    }
  }
}

function fakeCliPath(name) {
  return join(fakeCliDir, process.platform === "win32" ? `${name}.cmd` : name);
}

/** 서버가 요청을 받을 준비가 될 때까지 /api/health를 짧게 재시도한다. */
async function waitForServer(url, timeoutMs = 15_000) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    try {
      const response = await fetch(`${url}/api/health`);
      if (response.ok) return;
    } catch {
      // 아직 리스닝 전이면 다시 시도한다.
    }
    await new Promise((resolve) => setTimeout(resolve, 100));
  }
  throw new Error("서버가 시간 안에 시작되지 않았습니다.");
}

function api(path, { method = "GET", body, key = apiKey, headers: extra = {} } = {}) {
  const headers = { ...extra };
  if (key) headers["X-API-Key"] = key;
  if (body !== undefined) headers["Content-Type"] = "application/json";
  return fetch(`${baseUrl}${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
}

function emptySnapshot(overrides = {}) {
  return {
    schemaVersion: 8,
    // 앱은 항상 값을 보낸다. 여기서 빠뜨리면 서버가 현재 시각으로 채워
    // 이후 병합의 작은 타임스탬프가 절대 이기지 못한다.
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
    ...overrides,
  };
}

before(async () => {
  workDir = await mkdtemp(join(tmpdir(), "appgoodwords-test-"));
  fakeCliDir = join(workDir, "fake-cli");
  await writeFakeClis(fakeCliDir);
  fakeOllama = await startFakeOllama();
  child = await startServer({
    // 이 PC에 진짜 CLI·Ollama가 있어도 가짜를 쓴다.
    APP_GOOD_WORDS_CLAUDE_CLI: fakeCliPath("claude"),
    APP_GOOD_WORDS_CODEX_CLI: fakeCliPath("codex"),
    APP_GOOD_WORDS_OLLAMA_URL: fakeOllama.url,
    APP_GOOD_WORDS_OLLAMA_MODEL: "",
  });
  baseUrl = child.url;
});

after(async () => {
  if (child) child.stop();
  if (fakeOllama) fakeOllama.stop();
  if (workDir) await rm(workDir, { recursive: true, force: true });
});

describe("인증", () => {
  it("health는 API 키 없이도 열려 있다", async () => {
    const response = await fetch(`${baseUrl}/api/health`);
    const payload = await response.json();

    assert.equal(response.status, 200);
    assert.equal(payload.ok, true);
    assert.equal(typeof payload.schemaVersion, "number");
  });

  it("키가 없으면 snapshot은 401을 준다", async () => {
    const response = await api("/api/snapshot", { key: "" });

    assert.equal(response.status, 401);
  });

  it("키가 틀리면 snapshot은 401을 준다", async () => {
    const response = await api("/api/snapshot", { key: "wrong-key" });

    assert.equal(response.status, 401);
  });

  it("Bearer 토큰으로도 인증된다", async () => {
    const response = await fetch(`${baseUrl}/api/snapshot`, {
      headers: { Authorization: `Bearer ${apiKey}` },
    });

    assert.equal(response.status, 200);
  });

  // 보안 점검(2026-12-16): 열쇠는 시간이 새지 않게 견줍니다. 길이가 같은 틀린 열쇠·틀린 Bearer·꼴이 다른 머리도 막습니다.
  it("길이가 같은 틀린 열쇠와 틀린 Bearer는 401을 준다", async () => {
    const sameLength = "x".repeat(apiKey.length);
    assert.equal((await api("/api/snapshot", { key: sameLength })).status, 401);
    for (const authorization of [`Bearer ${sameLength}`, `Bearer`, `Basic ${apiKey}`, apiKey]) {
      const response = await fetch(`${baseUrl}/api/snapshot`, { headers: { Authorization: authorization } });
      assert.equal(response.status, 401, authorization);
    }
  });
});

describe("요청 크기 상한", () => {
  let small;
  before(async () => {
    small = await startServer({ APP_GOOD_WORDS_MAX_JSON: "2048" });
  });
  after(() => small?.stop());

  const post = (body, init = {}) =>
    fetch(`${small.url}/api/content`, {
      method: "POST",
      headers: { "X-API-Key": apiKey, "Content-Type": "application/json" },
      body,
      ...init,
    });

  it("상한을 넘는 JSON은 413을 주고 저장하지 않는다", async () => {
    const response = await post(JSON.stringify({ type: "QUOTE", title: "큼", body: "가".repeat(4000) }));
    assert.equal(response.status, 413);
    assert.match((await response.json()).error, /너무 큽니다/);

    const list = await (await fetch(`${small.url}/api/content`, { headers: { "X-API-Key": apiKey } })).json();
    assert.equal(list.items.length, 0);
  });

  it("길이를 밝히지 않고 조각으로 보내도 상한에서 끊는다", async () => {
    const chunk = new TextEncoder().encode(`{"type":"QUOTE","body":"${"a".repeat(1000)}`);
    const stream = new ReadableStream({
      start(controller) {
        for (let index = 0; index < 4; index += 1) controller.enqueue(chunk);
        controller.enqueue(new TextEncoder().encode('"}'));
        controller.close();
      },
    });
    const response = await post(stream, { duplex: "half" });
    assert.equal(response.status, 413);
  });

  it("상한 안의 JSON은 그대로 저장한다", async () => {
    const response = await post(JSON.stringify({ type: "QUOTE", title: "작음", body: "짧은 글귀" }));
    assert.equal(response.status, 201);
  });
});

describe("CORS", () => {
  // 사용자가 정함(2026-12-16): 다른 사이트에서 이 API를 부르지 못하게 CORS 머리를 붙이지 않습니다.
  it("API와 첨부와 미리 묻기(OPTIONS)에 CORS 허락 머리가 없다", async () => {
    const origin = { Origin: "https://evil.example" };
    const responses = [
      await fetch(`${baseUrl}/api/snapshot`, { headers: { ...origin, "X-API-Key": apiKey } }),
      await fetch(`${baseUrl}/api/health`, { headers: origin }),
      await fetch(`${baseUrl}/api/snapshot`, {
        method: "OPTIONS",
        headers: { ...origin, "Access-Control-Request-Method": "GET", "Access-Control-Request-Headers": "x-api-key" },
      }),
    ];
    for (const response of responses) {
      assert.equal(response.headers.get("access-control-allow-origin"), null, response.url);
      assert.equal(response.headers.get("access-control-allow-headers"), null, response.url);
      await response.arrayBuffer();
    }
    assert.equal(responses[0].status, 200, "같은 주소의 웹·앱은 그대로 됩니다");
  });
});

describe("화면 보안 머리", () => {
  it("화면은 이 서버의 스크립트만 돌고 다른 사이트의 틀에 들어가지 않는다", async () => {
    for (const path of ["/", "/app.js", "/없는-화면"]) {
      const response = await fetch(`${baseUrl}${path}`);
      assert.equal(response.status, 200, path);
      const csp = response.headers.get("content-security-policy") || "";
      assert.match(csp, /script-src 'self'(;|$)/, path);
      assert.match(csp, /frame-ancestors 'none'/, path);
      assert.match(csp, /img-src 'self' blob: data:/, path);
      assert.equal(response.headers.get("x-frame-options"), "DENY", path);
      assert.equal(response.headers.get("x-content-type-options"), "nosniff", path);
      assert.equal(response.headers.get("referrer-policy"), "no-referrer", path);
      await response.arrayBuffer();
    }
  });
});

describe("스냅샷 동기화", () => {
  it("PUT은 서버 데이터를 통째로 교체한다", async () => {
    const uploaded = emptySnapshot({
      items: [
        {
          id: 1,
          type: "QUOTE",
          title: "교체된 항목",
          body: "업로드한 본문",
          category: "테스트",
          tags: ["태그"],
          createdAt: 1_700_000_000_000,
          showCount: 2,
          isFavorite: true,
        },
      ],
      routines: [{ id: 5, title: "교체된 루틴", note: "", category: "", reminderEnabled: true, createdAt: 1_700_000_000_000 }],
    });

    const putResponse = await api("/api/snapshot", { method: "PUT", body: uploaded });
    assert.equal(putResponse.status, 200);

    const stored = await (await api("/api/snapshot")).json();
    assert.equal(stored.items.length, 1);
    assert.equal(stored.items[0].title, "교체된 항목");
    assert.equal(stored.items[0].isFavorite, true);
    assert.deepEqual(stored.items[0].tags, ["태그"]);
    assert.equal(stored.routines.length, 1);
    assert.equal(stored.routines[0].title, "교체된 루틴");
  });

  it("빈 스냅샷을 올리면 서버가 비워진다", async () => {
    await api("/api/snapshot", {
      method: "PUT",
      body: emptySnapshot({ items: [{ id: 1, type: "QUOTE", title: "지워질 항목", body: "본문" }] }),
    });

    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });

    const stored = await (await api("/api/snapshot")).json();
    assert.equal(stored.items.length, 0);
    assert.equal(stored.routines.length, 0);
  });

  it("스냅샷 응답은 앱이 읽는 키를 모두 포함한다", async () => {
    const stored = await (await api("/api/snapshot")).json();

    for (const key of ["schemaVersion", "settings", "items", "exposureEvents", "routines", "routineChecks", "routineMemos"]) {
      assert.ok(key in stored, `${key}가 응답에 없습니다.`);
    }
  });
});

describe("병합 동기화", () => {
  function item(overrides) {
    return {
      id: 1,
      syncId: "item-1",
      updatedAt: 1000,
      type: "QUOTE",
      title: "제목",
      body: "본문",
      createdAt: 1000,
      ...overrides,
    };
  }

  async function resetServer() {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ deletions: [] }) });
  }

  it("양쪽에만 있는 레코드를 모두 남긴다", async () => {
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [item({ syncId: "a", title: "서버쪽" })] }) });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({ items: [item({ syncId: "b", title: "기기쪽" })] }),
      })
    ).json();

    assert.deepEqual(new Set(merged.items.map((entry) => entry.syncId)), new Set(["a", "b"]));
  });

  it("두 기기가 같은 숫자 id를 써도 서로 덮어쓰지 않는다", async () => {
    // 숫자 id는 기기마다 따로 증가하므로 A기기 id=1과 B기기 id=1은 다른 항목이다.
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [item({ id: 1, syncId: "a", title: "A기기" })] }) });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({ items: [item({ id: 1, syncId: "b", title: "B기기" })] }),
      })
    ).json();

    assert.equal(merged.items.length, 2);
    assert.equal(new Set(merged.items.map((entry) => entry.id)).size, 2, "id가 겹치면 안 된다");
  });

  it("id를 다시 매겨도 이벤트는 원래 항목을 가리킨다", async () => {
    await resetServer();
    await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({
        items: [item({ id: 1, syncId: "a", title: "A기기" })],
        exposureEvents: [
          {
            id: 1,
            syncId: "event-a",
            contentItemId: 1,
            contentItemSyncId: "a",
            contentTitle: "A기기",
            contentType: "QUOTE",
            eventType: "SURFACED",
            trigger: "MANUAL_REFRESH",
            occurredAt: 1000,
          },
        ],
      }),
    });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          items: [item({ id: 1, syncId: "b", title: "B기기" })],
          exposureEvents: [
            {
              id: 1,
              syncId: "event-b",
              contentItemId: 1,
              contentItemSyncId: "b",
              contentTitle: "B기기",
              contentType: "QUOTE",
              eventType: "SURFACED",
              trigger: "MANUAL_REFRESH",
              occurredAt: 2000,
            },
          ],
        }),
      })
    ).json();

    const itemIdBySyncId = new Map(merged.items.map((entry) => [entry.syncId, entry.id]));
    for (const event of merged.exposureEvents) {
      assert.equal(event.contentItemId, itemIdBySyncId.get(event.contentItemSyncId), "이벤트가 다른 항목에 붙었다");
    }
  });

  it("구버전 레코드의 항목 참조를 잃지 않는다", async () => {
    // 9 이전 앱은 contentItemSyncId 없이 숫자 id로만 항목을 가리킨다.
    await resetServer();
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          items: [item({ id: 5, syncId: "a", title: "구버전 항목" })],
          exposureEvents: [
            {
              id: 1,
              syncId: "event-old",
              contentItemId: 5,
              contentTitle: "구버전 항목",
              contentType: "QUOTE",
              eventType: "SURFACED",
              trigger: "MANUAL_REFRESH",
              occurredAt: 1000,
            },
          ],
        }),
      })
    ).json();

    assert.equal(merged.exposureEvents[0].contentItemSyncId, "a", "참조를 syncId로 옮겨 둬야 한다");
    assert.equal(merged.exposureEvents[0].contentItemId, merged.items[0].id);
  });

  it("루틴을 잃은 메모는 남기지 않는다", async () => {
    await resetServer();
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          routineMemos: [
            {
              id: 1,
              syncId: "memo-1",
              updatedAt: 1000,
              routineId: 9,
              routineSyncId: "사라진-루틴",
              routineTitle: "루틴",
              body: "메모",
              createdAt: 1000,
            },
          ],
        }),
      })
    ).json();

    assert.equal(merged.routineMemos.length, 0);
  });

  it("오래된 삭제 표식은 정리하고 최근 것은 남긴다", async () => {
    // 표식을 그냥 두면 끝없이 쌓이고, 너무 일찍 지우면 지운 항목이 되살아난다.
    await resetServer();
    const day = 24 * 60 * 60 * 1000;
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          deletions: [
            { syncId: "오래됨", entityType: "CONTENT_ITEM", deletedAt: Date.now() - 91 * day },
            { syncId: "최근", entityType: "CONTENT_ITEM", deletedAt: Date.now() - day },
          ],
        }),
      })
    ).json();

    assert.deepEqual(merged.deletions.map((entry) => entry.syncId), ["최근"]);
  });

  it("정리된 표식은 항목을 더 이상 막지 않는다", async () => {
    await resetServer();
    const day = 24 * 60 * 60 * 1000;
    await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({
        deletions: [{ syncId: "a", entityType: "CONTENT_ITEM", deletedAt: Date.now() - 91 * day }],
      }),
    });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({ items: [item({ syncId: "a", title: "다시 만든 항목", updatedAt: 1000 })] }),
      })
    ).json();

    assert.equal(merged.items.length, 1);
  });

  it("같은 레코드는 updatedAt이 최신인 쪽이 남는다", async () => {
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [item({ title: "예전", updatedAt: 1000 })] }) });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({ items: [item({ title: "최신", updatedAt: 5000 })] }),
      })
    ).json();

    assert.equal(merged.items.length, 1);
    assert.equal(merged.items[0].title, "최신");
  });

  it("더 오래된 수정은 최신 레코드를 덮지 않는다", async () => {
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [item({ title: "최신", updatedAt: 5000 })] }) });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({ items: [item({ title: "예전", updatedAt: 1000 })] }),
      })
    ).json();

    assert.equal(merged.items[0].title, "최신");
  });

  it("삭제 표식이 있으면 서버에 남아 있어도 지워진다", async () => {
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [item({ syncId: "a", updatedAt: 1000 })] }) });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          // 정리 기간 안이어야 표식이 남는다. 1970년대 값을 쓰면 오래된 표식으로 걸러진다.
          deletions: [{ syncId: "a", entityType: "CONTENT_ITEM", deletedAt: Date.now() }],
        }),
      })
    ).json();

    assert.equal(merged.items.length, 0);
    assert.equal(merged.deletions.length, 1);
  });

  it("지운 뒤의 수정은 삭제를 이긴다", async () => {
    await resetServer();
    // 표식이 정리 기간 안에 살아 있어야 "수정이 이긴다"를 실제로 확인할 수 있다.
    const deletedAt = Date.now() - 60_000;
    await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({ deletions: [{ syncId: "a", entityType: "CONTENT_ITEM", deletedAt }] }),
    });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({ items: [item({ syncId: "a", title: "되살림", updatedAt: deletedAt + 1000 })] }),
      })
    ).json();

    assert.equal(merged.items.length, 1);
    assert.equal(merged.items[0].title, "되살림");
  });

  it("이벤트는 합집합으로 쌓이고 중복되지 않는다", async () => {
    await resetServer();
    const event = (id) => ({
      syncId: id,
      contentItemId: 1,
      contentTitle: "제목",
      contentType: "QUOTE",
      eventType: "CONFIRMED",
      trigger: "MANUAL_REFRESH",
      occurredAt: 1000,
    });

    await api("/api/sync", { method: "POST", body: emptySnapshot({ exposureEvents: [event("e1"), event("e2")] }) });
    const merged = await (
      await api("/api/sync", { method: "POST", body: emptySnapshot({ exposureEvents: [event("e2"), event("e3")] }) })
    ).json();

    assert.deepEqual(new Set(merged.exposureEvents.map((entry) => entry.syncId)), new Set(["e1", "e2", "e3"]));
  });

  it("syncId 없이 온 구버전 레코드도 받아들인다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({ items: [{ id: 7, type: "QUOTE", title: "구버전", body: "본문", createdAt: 1000 }] }),
      })
    ).json();

    assert.equal(merged.items.length, 1);
    assert.ok(merged.items[0].syncId, "서버가 syncId를 채워야 합니다.");
    assert.equal(merged.items[0].updatedAt, 1000);
  });

  it("동시에 들어온 병합 요청이 서로를 덮어쓰지 않는다", async () => {
    await resetServer();

    await Promise.all(
      ["p1", "p2", "p3", "p4", "p5"].map((id) =>
        api("/api/sync", { method: "POST", body: emptySnapshot({ items: [item({ syncId: id, title: id })] }) }),
      ),
    );

    const stored = await (await api("/api/snapshot")).json();
    assert.deepEqual(
      new Set(stored.items.map((entry) => entry.syncId)),
      new Set(["p1", "p2", "p3", "p4", "p5"]),
    );
  });

  it("설정은 최근에 손댄 쪽을 따른다", async () => {
    await resetServer();
    await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({ settings: { intervalMinutes: 60 }, settingsUpdatedAt: 1000 }),
    });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({ settings: { intervalMinutes: 240 }, settingsUpdatedAt: 9000 }),
      })
    ).json();

    assert.equal(merged.settings.intervalMinutes, 240);
  });
});

describe("콘텐츠 API", () => {
  it("POST로 만든 항목을 GET으로 다시 읽고 DELETE로 지운다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });

    const created = await (
      await api("/api/content", {
        method: "POST",
        body: { type: "QUOTE", title: "새 항목", body: "본문", category: "테스트" },
      })
    ).json();
    assert.ok(created.id > 0);

    const listed = await (await api("/api/content")).json();
    assert.equal(listed.items.length, 1);
    assert.equal(listed.items[0].title, "새 항목");

    const deleted = await api(`/api/content/${created.id}`, { method: "DELETE" });
    assert.equal(deleted.status, 200);

    const afterDelete = await (await api("/api/content")).json();
    assert.equal(afterDelete.items.length, 0);
  });
});

describe("글귀 빈도", () => {
  // 앱의 더 자주·덜 자주·그만 보기(사용자가 정함, 2026-12-09). 서버가 이 칸을 버리면 동기화마다 "그만 보기"가 풀린다.
  it("동기화가 빈도를 지키고, 모르는 값은 보통으로 읽는다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ deletions: [] }) });
    const quote = (syncId, rotation) => ({
      id: 0, syncId, updatedAt: 1000, type: "QUOTE", title: syncId, body: `본문 ${syncId}`, createdAt: 1000,
      ...(rotation === undefined ? {} : { rotation }),
    });
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({ items: [quote("q-off", "OFF"), quote("q-more", "MORE"), quote("q-odd", "SOMETIMES"), quote("q-old")] }),
      })
    ).json();
    const bySyncId = Object.fromEntries(merged.items.map((item) => [item.syncId, item.rotation]));
    assert.deepEqual(bySyncId, { "q-off": "OFF", "q-more": "MORE", "q-odd": "NORMAL", "q-old": "NORMAL" });
  });

  it("웹에서 글귀를 고쳐도 앱에서 정한 빈도가 그대로다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ deletions: [] }) });
    const created = await (
      await api("/api/content", { method: "POST", body: { type: "QUOTE", title: "그만 볼 글귀", body: "본문", rotation: "OFF" } })
    ).json();
    assert.equal(created.rotation, "OFF");

    // 웹 고치기 칸에는 빈도가 없다. 보내지 않은 칸은 있던 값을 지켜야 한다.
    const edited = await (
      await api(`/api/content/${created.id}`, { method: "PUT", body: { type: "QUOTE", title: "고친 제목", body: "본문" } })
    ).json();
    assert.equal(edited.rotation, "OFF");
  });
});

describe("루틴 API", () => {
  async function resetServer() {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
  }

  async function createRoutine(title) {
    return (await api("/api/routines", { method: "POST", body: { title } })).json();
  }

  function titlesOf(routines) {
    return routines.map((routine) => routine.title);
  }

  it("새 루틴은 하루의 맨 뒤에 붙는다", async () => {
    await resetServer();
    await createRoutine("기상 후 물 한 컵");
    await createRoutine("스트레칭");
    await createRoutine("책 한 쪽");

    const listed = await (await api("/api/routines")).json();

    assert.deepEqual(titlesOf(listed.routines), ["기상 후 물 한 컵", "스트레칭", "책 한 쪽"]);
    assert.deepEqual(listed.routines.map((routine) => routine.orderIndex), [0, 1, 2]);
  });

  it("한 칸 위로 옮기면 앞 루틴과 자리를 바꾼다", async () => {
    await resetServer();
    await createRoutine("가");
    await createRoutine("나");
    const third = await createRoutine("다");

    const moved = await (
      await api(`/api/routines/${third.id}/move`, { method: "POST", body: { direction: "up" } })
    ).json();
    const stored = await (await api("/api/snapshot")).json();

    assert.equal(moved.moved, true);
    assert.deepEqual(titlesOf(moved.routines), ["가", "다", "나"]);
    // 스냅샷도 같은 줄이어야 기기가 같은 차례를 받는다.
    assert.deepEqual(titlesOf(stored.routines), ["가", "다", "나"]);
    assert.deepEqual(stored.routines.map((routine) => routine.orderIndex), [0, 1, 2]);
  });

  it("맨 위에서 더 올려도 줄이 흐트러지지 않는다", async () => {
    await resetServer();
    const first = await createRoutine("가");
    await createRoutine("나");

    const response = await api(`/api/routines/${first.id}/move`, {
      method: "POST",
      body: { direction: "up" },
    });
    const moved = await response.json();
    const stored = await (await api("/api/snapshot")).json();

    assert.equal(response.status, 200);
    assert.equal(moved.moved, false);
    assert.deepEqual(titlesOf(stored.routines), ["가", "나"]);
  });

  it("차례가 그대로인 루틴은 새 리비전을 받지 않는다", async () => {
    // 안 바뀐 것까지 번호가 오르면 증분 동기화가 매번 루틴 전부를 실어 나른다.
    await resetServer();
    await createRoutine("가");
    await createRoutine("나");
    await createRoutine("다");
    const fourth = await createRoutine("라");
    const before = await (await api("/api/snapshot")).json();
    const revOf = (snapshot, title) => snapshot.routines.find((routine) => routine.title === title).rev;

    await api(`/api/routines/${fourth.id}/move`, { method: "POST", body: { direction: "up" } });
    const after = await (await api("/api/snapshot")).json();

    assert.equal(revOf(after, "가"), revOf(before, "가"));
    assert.equal(revOf(after, "나"), revOf(before, "나"));
    assert.ok(revOf(after, "다") > revOf(before, "다"));
    assert.ok(revOf(after, "라") > revOf(before, "라"));
  });

  it("루틴 이름을 고쳐도 차례는 그대로다", async () => {
    await resetServer();
    await createRoutine("가");
    const second = await createRoutine("나");

    await api(`/api/routines/${second.id}`, { method: "PUT", body: { title: "나(고침)" } });
    const stored = await (await api("/api/snapshot")).json();

    assert.deepEqual(titlesOf(stored.routines), ["가", "나(고침)"]);
    assert.equal(stored.routines[1].orderIndex, 1);
  });

  it("맨 위로는 한 번에 첫 자리로 올린다", async () => {
    // 한 칸씩만 되면 서른 번째 루틴을 맨 위로 올리는 데 스물아홉 번을 불러야 한다.
    await resetServer();
    await createRoutine("가");
    await createRoutine("나");
    await createRoutine("다");
    const fourth = await createRoutine("라");

    const moved = await (
      await api(`/api/routines/${fourth.id}/move`, { method: "POST", body: { direction: "top" } })
    ).json();
    const stored = await (await api("/api/snapshot")).json();

    assert.equal(moved.moved, true);
    assert.deepEqual(titlesOf(stored.routines), ["라", "가", "나", "다"]);
    assert.deepEqual(stored.routines.map((routine) => routine.orderIndex), [0, 1, 2, 3]);
  });

  it("맨 아래로는 한 번에 끝자리로 내린다", async () => {
    await resetServer();
    const first = await createRoutine("가");
    await createRoutine("나");
    await createRoutine("다");

    await api(`/api/routines/${first.id}/move`, { method: "POST", body: { direction: "bottom" } });
    const stored = await (await api("/api/snapshot")).json();

    assert.deepEqual(titlesOf(stored.routines), ["나", "다", "가"]);
  });

  it("position으로 화면에 적힌 자리를 그대로 부를 수 있다", async () => {
    await resetServer();
    await createRoutine("가");
    await createRoutine("나");
    await createRoutine("다");
    const fourth = await createRoutine("라");

    // 1부터 세는 자리다. 2를 부르면 두 번째가 된다.
    await api(`/api/routines/${fourth.id}/move`, { method: "POST", body: { position: 2 } });
    const stored = await (await api("/api/snapshot")).json();

    assert.deepEqual(titlesOf(stored.routines), ["가", "라", "나", "다"]);
  });

  it("줄 밖의 자리는 끝으로 당겨 붙인다", async () => {
    await resetServer();
    const first = await createRoutine("가");
    await createRoutine("나");

    await api(`/api/routines/${first.id}/move`, { method: "POST", body: { position: 999 } });
    const stored = await (await api("/api/snapshot")).json();

    assert.deepEqual(titlesOf(stored.routines), ["나", "가"]);
  });

  it("맨 위 루틴을 맨 위로 올려도 리비전이 오르지 않는다", async () => {
    await resetServer();
    const first = await createRoutine("가");
    await createRoutine("나");
    const before = await (await api("/api/snapshot")).json();

    const moved = await (
      await api(`/api/routines/${first.id}/move`, { method: "POST", body: { direction: "top" } })
    ).json();
    const after = await (await api("/api/snapshot")).json();

    assert.equal(moved.moved, false);
    assert.deepEqual(
      after.routines.map((routine) => routine.rev),
      before.routines.map((routine) => routine.rev),
    );
  });

  it("direction이 없거나 모르는 값이면 옮기지 않는다", async () => {
    await resetServer();
    const routine = await createRoutine("가");

    const missing = await api(`/api/routines/${routine.id}/move`, { method: "POST", body: {} });
    const unknown = await api(`/api/routines/${routine.id}/move`, {
      method: "POST",
      body: { direction: "sideways" },
    });
    const zero = await api(`/api/routines/${routine.id}/move`, { method: "POST", body: { position: 0 } });

    assert.equal(missing.status, 400);
    assert.equal(unknown.status, 400);
    // 자리는 1부터 센다. 0을 조용히 첫 자리로 받아 주면 앱과 셈이 어긋난다.
    assert.equal(zero.status, 400);
  });

  it("메모를 저장하면 수행도 한 번 기록한다", async () => {
    await resetServer();
    const routine = await (
      await api("/api/routines", { method: "POST", body: { title: "물 마시기" } })
    ).json();

    const response = await api(`/api/routines/${routine.id}/memos`, {
      method: "POST",
      body: { body: "한 컵 마심" },
    });
    const memo = await response.json();
    const stored = await (await api("/api/snapshot")).json();

    assert.equal(response.status, 201);
    assert.equal(memo.body, "한 컵 마심");
    assert.equal(stored.routineMemos.length, 1);
    assert.equal(stored.routineChecks.length, 1);
    assert.equal(stored.routineMemos[0].routineId, routine.id);
    assert.equal(stored.routineChecks[0].routineId, routine.id);
    assert.equal(stored.routineChecks[0].routineSyncId, routine.syncId);
    assert.equal(stored.routineChecks[0].routineTitle, routine.title);
  });

  it("빈 메모는 메모도 수행도 기록하지 않는다", async () => {
    await resetServer();
    const routine = await (
      await api("/api/routines", { method: "POST", body: { title: "물 마시기" } })
    ).json();

    const response = await api(`/api/routines/${routine.id}/memos`, {
      method: "POST",
      body: { body: "   " },
    });
    const stored = await (await api("/api/snapshot")).json();

    assert.equal(response.status, 400);
    assert.equal(stored.routineMemos.length, 0);
    assert.equal(stored.routineChecks.length, 0);
  });

  it("루틴의 요일·시각은 병합을 지나고, 웹에서 고쳐도 남는다", async () => {
    await resetServer();
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          routines: [{ syncId: "gym", updatedAt: 1000, title: "헬스장", createdAt: 1000, weekdays: [5, 1, 3, 3], time: "19:00" }],
        }),
      })
    ).json();
    const routine = merged.routines.find((candidate) => candidate.syncId === "gym");
    // 서버가 칸을 모르면 여기서 빠지고, 다음 동기화가 기기의 루틴까지 매일·상시로 되돌린다.
    assert.deepEqual(routine.weekdays, [1, 3, 5]);
    assert.equal(routine.time, "19:00");

    // 웹은 요일·시각 칸 없이 고칩니다. 있던 값이 그대로 남아야 합니다({...existing, ...payload}).
    const edited = await (
      await api(`/api/routines/${routine.id}`, { method: "PUT", body: { title: "헬스장 가기", note: "", category: "운동", reminderEnabled: true } })
    ).json();
    assert.equal(edited.title, "헬스장 가기");
    assert.deepEqual(edited.weekdays, [1, 3, 5]);
    assert.equal(edited.time, "19:00");

    // 웹에서 새로 만든 루틴은 매일·상시다(사용자가 정한 기본값).
    const fresh = await createRoutine("물 한 컵");
    assert.deepEqual(fresh.weekdays, [1, 2, 3, 4, 5, 6, 7]);
    assert.equal(fresh.time, "");
  });

  it("요일·시각이 없거나 틀린 루틴은 매일·상시로 읽는다", async () => {
    await resetServer();
    const routines = [
      { syncId: "old", title: "옛 루틴" },
      { syncId: "none", title: "요일 없음", weekdays: [] },
      { syncId: "bad", title: "틀린 요일", weekdays: [0, 9, "x"], time: "25:00" },
      { syncId: "short", title: "짧은 시각", weekdays: [7], time: "7:05" },
      { syncId: "null", title: "빈 시각", time: null },
    ].map((routine, index) => ({ updatedAt: 1000 + index, createdAt: 1000 + index, ...routine }));
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ routines }) });
    const stored = await (await api("/api/snapshot")).json();
    const bySync = (syncId) => stored.routines.find((routine) => routine.syncId === syncId);

    // 요일이 생기기 전의 루틴도, 하나도 고르지 않은 값도 매일이다 — 어느 날에도 안 보이는 루틴은 고칠 수도 없게 숨는다.
    for (const syncId of ["old", "none", "bad", "null"]) {
      assert.deepEqual(bySync(syncId).weekdays, [1, 2, 3, 4, 5, 6, 7], syncId);
    }
    assert.deepEqual(bySync("short").weekdays, [7]);
    assert.equal(bySync("old").time, "");
    assert.equal(bySync("bad").time, "");
    assert.equal(bySync("null").time, "");
    assert.equal(bySync("short").time, "07:05");
  });

  it("같은 이름의 루틴이라도 요일이나 시각이 다르면 합치지 않는다", async () => {
    await resetServer();
    const routine = (syncId, updatedAt, weekdays, time) => ({ syncId, updatedAt, createdAt: updatedAt, title: "기상", weekdays, time });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          routines: [
            routine("weekday", 1000, [1, 2, 3, 4, 5], "06:30"),
            routine("weekend", 2000, [6, 7], "08:00"),
            routine("weekday-copy", 3000, [1, 2, 3, 4, 5], "06:30"),
          ],
        }),
      })
    ).json();

    // 평일 06:30과 주말 08:00의 "기상"은 다른 루틴이다. 합치면 한쪽이 지워진다. 요일·시각까지 같은 것은 하나로 합친다(앱과 같게).
    assert.equal(merged.routines.length, 2);
    assert.deepEqual(
      merged.routines.map((candidate) => `${candidate.weekdays.join(",")}|${candidate.time}`).sort(),
      ["1,2,3,4,5|06:30", "6,7|08:00"],
    );
  });
});

describe("일기와 할 일 API", () => {
  async function resetServer() {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
  }

  it("웹에서 만든 일기를 다시 읽고 고치고 지운다", async () => {
    await resetServer();

    const created = await (
      await api("/api/diaries", {
        method: "POST",
        body: { entryDate: "2026-08-17", title: "웹에서 쓴 일기", body: "본문", weather: "RAIN", mood: "GOOD" },
      })
    ).json();
    assert.ok(created.id > 0);
    assert.equal(created.weather, "RAIN");
    assert.equal(created.mood, "GOOD");
    assert.ok(created.syncId, "기기와 짝지을 syncId가 없습니다.");

    const listed = await (await api("/api/diaries")).json();
    assert.equal(listed.diaries.length, 1);

    const updated = await (
      await api(`/api/diaries/${created.id}`, { method: "PUT", body: { mood: "SAD" } })
    ).json();
    // 고친 항목만 바뀌고 나머지는 남아야 한다.
    assert.equal(updated.mood, "SAD");
    assert.equal(updated.body, "본문");
    assert.equal(updated.syncId, created.syncId, "고칠 때 syncId가 바뀌면 다른 일기가 됩니다.");

    await api(`/api/diaries/${created.id}`, { method: "DELETE" });
    const afterDelete = await (await api("/api/diaries")).json();
    assert.equal(afterDelete.diaries.length, 0);
  });

  it("웹에서 지운 일기는 삭제 표식을 남겨 되살아나지 않는다", async () => {
    await resetServer();
    const created = await (
      await api("/api/diaries", { method: "POST", body: { entryDate: "2026-08-17", body: "지울 일기" } })
    ).json();
    await api(`/api/diaries/${created.id}`, { method: "DELETE" });

    // 아직 그 일기를 들고 있는 기기가 병합을 걸어 온 상황.
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          diaries: [
            { syncId: created.syncId, updatedAt: 1000, entryDate: "2026-08-17", body: "지울 일기", createdAt: 1000 },
          ],
        }),
      })
    ).json();

    assert.equal(merged.diaries.length, 0, "웹에서 지운 일기가 다음 병합에 되살아났습니다.");
  });

  it("웹에서 고친 내용이 기기의 옛 사본에 밀리지 않는다", async () => {
    await resetServer();
    const created = await (
      await api("/api/diaries", { method: "POST", body: { entryDate: "2026-08-17", body: "웹에서 고친 본문" } })
    ).json();

    // 기기에는 같은 일기의 예전 사본이 남아 있다.
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          diaries: [
            { syncId: created.syncId, updatedAt: 1000, entryDate: "2026-08-17", body: "기기의 옛 본문", createdAt: 1000 },
          ],
        }),
      })
    ).json();

    assert.equal(merged.diaries[0].body, "웹에서 고친 본문");
  });

  it("웹에서 만든 할 일을 완료하고 되돌린다", async () => {
    await resetServer();

    const created = await (
      await api("/api/todos", { method: "POST", body: { title: "우체국 가기", dueDate: "2026-08-17" } })
    ).json();
    assert.equal(created.doneAt, null);

    const done = await (await api(`/api/todos/${created.id}/toggle-done`, { method: "POST" })).json();
    assert.ok(done.doneAt > 0);

    const undone = await (await api(`/api/todos/${created.id}/toggle-done`, { method: "POST" })).json();
    // 0으로 돌아오면 1970년에 끝낸 일이 된다.
    assert.equal(undone.doneAt, null);
  });

  it("이름이나 마감이 없는 할 일은 무엇이 빠졌는지 알려 준다", async () => {
    await resetServer();

    const noTitle = await api("/api/todos", { method: "POST", body: { dueDate: "2026-08-17" } });
    assert.equal(noTitle.status, 400);
    assert.match((await noTitle.json()).error, /이름/);

    const noDueDate = await api("/api/todos", { method: "POST", body: { title: "마감 없음" } });
    assert.equal(noDueDate.status, 400);
    assert.match((await noDueDate.json()).error, /날짜/);
  });

  it("아무것도 안 적은 일기는 저장하지 않는다", async () => {
    await resetServer();

    const response = await api("/api/diaries", { method: "POST", body: { entryDate: "2026-08-17" } });

    assert.equal(response.status, 400);
  });

  it("날씨나 기분만 골라도 일기가 저장된다", async () => {
    await resetServer();

    // 글 쓸 기운은 없어도 기분만 남기고 싶은 날이 있다. 앱과 같은 기준이어야 한다.
    const created = await (
      await api("/api/diaries", { method: "POST", body: { entryDate: "2026-08-17", mood: "TIRED" } })
    ).json();

    assert.equal(created.mood, "TIRED");
  });

  it("할 일 목록은 마감이 빠른 것부터 준다", async () => {
    await resetServer();
    await api("/api/todos", { method: "POST", body: { title: "나중", dueDate: "2026-08-20" } });
    await api("/api/todos", { method: "POST", body: { title: "먼저", dueDate: "2026-08-18" } });

    const listed = await (await api("/api/todos")).json();

    assert.deepEqual(
      listed.todos.map((todo) => todo.title),
      ["먼저", "나중"],
    );
  });
});

describe("바뀐 것만 주고받기", () => {
  async function resetServer() {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
  }

  function quote(syncId, title, updatedAt = 1000) {
    return { syncId, updatedAt, type: "QUOTE", title, body: `${title} 본문`, createdAt: updatedAt };
  }

  it("처음 붙는 기기는 전체를 받는다", async () => {
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("a", "첫 글귀")] }) });

    const full = await (await api("/api/sync", { method: "POST", body: emptySnapshot() })).json();

    assert.equal(full.partial, false);
    assert.equal(full.items.length, 1);
    assert.ok(full.rev > 0, "리비전 번호가 없습니다.");
  });

  it("본 번호 뒤에 바뀐 것만 돌려준다", async () => {
    await resetServer();
    const first = await (
      await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("a", "예전 글귀")] }) })
    ).json();

    const delta = await (
      await api(`/api/sync?since=${first.rev}`, {
        method: "POST",
        body: emptySnapshot({ items: [quote("b", "새 글귀", 2000)] }),
      })
    ).json();

    assert.equal(delta.partial, true);
    // 예전 글귀는 그대로라 다시 보낼 이유가 없다.
    assert.deepEqual(delta.items.map((item) => item.syncId), ["b"]);
    // 전체 개수는 알려 준다. 기기가 얼마나 맞았는지 확인할 수 있어야 한다.
    assert.equal(delta.itemCount, 2);
  });

  it("아무것도 안 바뀌었으면 빈 목록을 준다", async () => {
    await resetServer();
    const first = await (
      await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("a", "글귀")] }) })
    ).json();

    const delta = await (
      await api(`/api/sync?since=${first.rev}`, { method: "POST", body: emptySnapshot() })
    ).json();

    assert.equal(delta.items.length, 0);
    assert.equal(delta.exposureEvents.length, 0);
    assert.equal(delta.rev, first.rev, "바뀐 게 없는데 번호가 올랐습니다.");
  });

  it("안 바뀐 레코드는 번호를 그대로 지킨다", async () => {
    await resetServer();
    const first = await (
      await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("a", "그대로 둘 글귀")] }) })
    ).json();
    const before = first.items.find((item) => item.syncId === "a").rev;

    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("b", "새 글귀", 2000)] }) });

    const stored = await (await api("/api/snapshot")).json();
    const after = stored.items.find((item) => item.syncId === "a").rev;
    // 여기서 번호가 오르면 안 바뀐 레코드까지 매번 다시 보내게 된다.
    assert.equal(after, before);
  });

  it("한 건이 늘어도 앞선 레코드의 숫자 id가 밀리지 않는다", async () => {
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("a", "먼저 담은 글귀")] }) });
    const first = await (await api("/api/snapshot")).json();
    const idBefore = first.items.find((item) => item.syncId === "a").id;

    // 목록 정렬상 새 글귀가 앞에 오는 상황. 예전에는 이때 뒤쪽 번호가 전부 밀렸다.
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("b", "나중 글귀", 9000)] }) });

    const stored = await (await api("/api/snapshot")).json();
    assert.equal(stored.items.find((item) => item.syncId === "a").id, idBefore);
  });

  it("이력이 쌓여도 새로 생긴 것만 보낸다", async () => {
    await resetServer();
    const seeded = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          items: [quote("a", "글귀")],
          exposureEvents: Array.from({ length: 50 }, (_, index) => ({
            syncId: `event-${index}`,
            contentItemSyncId: "a",
            contentTitle: "글귀",
            contentType: "QUOTE",
            eventType: "SHOWN",
            trigger: "APP_LAUNCH",
            occurredAt: 1000 + index,
          })),
        }),
      })
    ).json();
    assert.equal(seeded.exposureEvents.length, 50);

    const delta = await (
      await api(`/api/sync?since=${seeded.rev}`, {
        method: "POST",
        body: emptySnapshot({
          exposureEvents: [
            {
              syncId: "event-new",
              contentItemSyncId: "a",
              contentTitle: "글귀",
              contentType: "QUOTE",
              eventType: "SHOWN",
              trigger: "APP_LAUNCH",
              occurredAt: 9999,
            },
          ],
        }),
      })
    ).json();

    // 이력이 수천 건 쌓여도 매번 전부 실어 보내면 안 된다.
    assert.deepEqual(delta.exposureEvents.map((event) => event.syncId), ["event-new"]);
    assert.equal(delta.eventCount, 51);
  });

  it("지운 것은 삭제 표식으로 따라온다", async () => {
    await resetServer();
    const first = await (
      await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("a", "지울 글귀")] }) })
    ).json();
    const created = (await (await api("/api/snapshot")).json()).items.find((item) => item.syncId === "a");

    await api(`/api/content/${created.id}`, { method: "DELETE" });

    const delta = await (
      await api(`/api/sync?since=${first.rev}`, { method: "POST", body: emptySnapshot() })
    ).json();

    // 부분 응답에는 남은 것만 오므로, 사라졌다는 사실은 표식으로 들어야 한다.
    assert.ok(delta.deletions.some((entry) => entry.syncId === "a"), "삭제 표식이 오지 않았습니다.");
  });

  it("합쳐서 사라진 쪽도 삭제 표식을 남긴다", async () => {
    await resetServer();
    const first = await (
      await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("a", "같은 글귀")] }) })
    ).json();

    // 다른 기기가 같은 내용을 다른 syncId로 보내 오면 하나로 합쳐진다.
    const delta = await (
      await api(`/api/sync?since=${first.rev}`, {
        method: "POST",
        body: emptySnapshot({ items: [quote("b", "같은 글귀", 2000)] }),
      })
    ).json();

    assert.equal(delta.itemCount, 1);
    // 기기에는 아직 a가 있다. 표식이 없으면 영영 남는다.
    assert.ok(delta.deletions.some((entry) => entry.syncId === "a"), "합쳐서 사라진 쪽의 표식이 없습니다.");
  });

  it("서버가 통째로 교체되면 전체를 다시 보낸다", async () => {
    await resetServer();
    const first = await (
      await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("a", "글귀")] }) })
    ).json();

    // 업로드는 서버를 한 기기 데이터로 통째로 바꾼다. 그 뒤 번호는 다른 세대의 것이라 뜻이 없다.
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ items: [quote("b", "새 기준 글귀")] }) });

    const delta = await (
      await api(`/api/sync?since=${first.rev}&epoch=${first.epoch}`, { method: "POST", body: emptySnapshot() })
    ).json();

    assert.equal(delta.partial, false, "세대가 바뀌었는데 부분만 보냈습니다.");
    assert.deepEqual(delta.items.map((item) => item.syncId), ["b"]);
  });

  it("같은 세대면 계속 부분만 보낸다", async () => {
    await resetServer();
    const first = await (
      await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("a", "글귀")] }) })
    ).json();

    const delta = await (
      await api(`/api/sync?since=${first.rev}&epoch=${first.epoch}`, { method: "POST", body: emptySnapshot() })
    ).json();

    assert.equal(delta.partial, true);
    assert.equal(delta.items.length, 0);
  });

  it("서버 번호보다 앞선 번호를 받으면 전체를 보낸다", async () => {
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("a", "글귀")] }) });

    // 서버 DB를 새로 깔면 번호가 0부터 다시 시작한다. 그때 기기가 들고 있던 큰 번호가 이 경우다.
    const delta = await (
      await api("/api/sync?since=999999", { method: "POST", body: emptySnapshot() })
    ).json();

    assert.equal(delta.partial, false);
    assert.equal(delta.items.length, 1);
  });

  it("스냅샷 내려받기도 since를 받는다", async () => {
    await resetServer();
    const first = await (
      await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("a", "글귀")] }) })
    ).json();

    const delta = await (await api(`/api/snapshot?since=${first.rev}`)).json();

    assert.equal(delta.partial, true);
    assert.equal(delta.items.length, 0);
  });
});

describe("독서", () => {
  async function resetServer() {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
  }

  async function addBook(body) {
    return (await (await api("/api/books", { method: "POST", body })).json());
  }

  it("책을 담고 진도를 고친다", async () => {
    await resetServer();

    const created = await addBook({ title: "아주 작은 습관의 힘", author: "제임스 클리어", totalPages: 320 });
    assert.ok(created.id > 0);
    assert.ok(created.syncId, "기기와 짝지을 syncId가 없습니다.");
    assert.equal(created.status, "READING");
    assert.equal(created.currentPage, 0);

    const updated = await (
      await api(`/api/books/${created.id}`, { method: "PUT", body: { currentPage: 120 } })
    ).json();

    assert.equal(updated.currentPage, 120);
    assert.equal(updated.title, "아주 작은 습관의 힘", "고칠 때 다른 값이 지워졌습니다.");
    assert.equal(updated.syncId, created.syncId, "고칠 때 syncId가 바뀌면 다른 책이 됩니다.");
  });

  it("전체 쪽수를 넘는 진도는 마지막 쪽으로 맞춘다", async () => {
    await resetServer();
    const created = await addBook({ title: "쪽수 있는 책", totalPages: 100 });

    const updated = await (
      await api(`/api/books/${created.id}`, { method: "PUT", body: { currentPage: 999 } })
    ).json();

    // 넘겨 두면 화면이 100%를 넘겨 그린다.
    assert.equal(updated.currentPage, 100);
  });

  it("다 읽음으로 바꾸면 완독 시각이 남는다", async () => {
    await resetServer();
    const created = await addBook({ title: "다 읽을 책", totalPages: 200, currentPage: 50 });

    const finished = await (
      await api(`/api/books/${created.id}`, { method: "PUT", body: { status: "FINISHED" } })
    ).json();
    assert.ok(finished.finishedAt > 0);
    assert.equal(finished.currentPage, 200, "다 읽었는데 진도가 중간에 멈춰 있습니다.");

    const reopened = await (
      await api(`/api/books/${created.id}`, { method: "PUT", body: { status: "READING" } })
    ).json();
    // 다시 읽는 중인데 완독 시각이 남아 있으면 목록에서 다 읽은 책으로 샙니다.
    assert.equal(reopened.finishedAt, null);
  });

  it("제목 없는 책은 받지 않는다", async () => {
    await resetServer();

    const response = await api("/api/books", { method: "POST", body: { author: "저자만" } });

    assert.equal(response.status, 400);
  });

  it("책에서 뽑은 글귀가 보관함에 들어가고 출처가 남는다", async () => {
    await resetServer();
    const book = await addBook({ title: "출처 있는 책", author: "지은이", totalPages: 300, currentPage: 10 });

    const quote = await (
      await api(`/api/books/${book.id}/quotes`, {
        method: "POST",
        body: { body: "행동이 먼저다.", page: 42 },
      })
    ).json();

    assert.equal(quote.type, "QUOTE");
    assert.equal(quote.body, "행동이 먼저다.");
    // 저자와 제목을 사용자가 다시 적지 않아도 되게 책에서 채운다.
    assert.equal(quote.author, "지은이");
    assert.equal(quote.title, "출처 있는 책");
    assert.equal(quote.bookSyncId, book.syncId);
    assert.equal(quote.bookPage, 42);

    // 뽑았다는 것은 거기까지 읽었다는 뜻이다.
    const after = await (await api(`/api/books/${book.id}`)).json();
    assert.equal(after.currentPage, 42);
  });

  it("지금 진도보다 앞쪽 글귀를 뽑아도 진도가 뒤로 가지 않는다", async () => {
    await resetServer();
    const book = await addBook({ title: "되돌아가지 않는 책", totalPages: 300, currentPage: 200 });

    await api(`/api/books/${book.id}/quotes`, { method: "POST", body: { body: "앞쪽 문장", page: 30 } });

    const after = await (await api(`/api/books/${book.id}`)).json();
    assert.equal(after.currentPage, 200);
  });

  it("빈 글귀는 뽑지 않는다", async () => {
    await resetServer();
    const book = await addBook({ title: "빈 글귀 책" });

    const response = await api(`/api/books/${book.id}/quotes`, { method: "POST", body: { body: "   " } });

    assert.equal(response.status, 400);
  });

  it("책을 지워도 뽑아 둔 글귀는 남는다", async () => {
    await resetServer();
    const book = await addBook({ title: "지울 책" });
    await api(`/api/books/${book.id}/quotes`, { method: "POST", body: { body: "남아야 하는 문장" } });

    await api(`/api/books/${book.id}`, { method: "DELETE" });

    const stored = await (await api("/api/snapshot")).json();
    assert.equal(stored.books.length, 0);
    // 책을 정리했다고 밑줄 그은 문장까지 사라지면 안 된다.
    assert.equal(stored.items.filter((item) => item.body === "남아야 하는 문장").length, 1);
  });

  it("웹에서 지운 책은 삭제 표식을 남겨 되살아나지 않는다", async () => {
    await resetServer();
    const book = await addBook({ title: "되살아나면 안 되는 책" });
    await api(`/api/books/${book.id}`, { method: "DELETE" });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          books: [{ syncId: book.syncId, updatedAt: 1000, title: "되살아나면 안 되는 책", createdAt: 1000 }],
        }),
      })
    ).json();

    assert.equal(merged.books.length, 0);
  });

  it("두 기기가 같은 책을 담으면 하나로 합치고 진도는 최신을 따른다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          books: [
            { syncId: "b1", updatedAt: 1000, title: "같은 책", author: "같은 저자", currentPage: 30, createdAt: 1000 },
            { syncId: "b2", updatedAt: 2000, title: "같은 책", author: "같은 저자", currentPage: 80, createdAt: 2000 },
          ],
        }),
      })
    ).json();

    // 진도가 다르다고 다른 책이 되면 목록에 같은 책이 두 벌 남는다.
    assert.equal(merged.books.length, 1);
    assert.equal(merged.books[0].currentPage, 80);
  });

  it("사라진 책을 가리키던 글귀는 남은 책으로 옮겨 붙는다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          books: [
            { syncId: "b1", updatedAt: 1000, title: "합쳐질 책", author: "저자", createdAt: 1000 },
            { syncId: "b2", updatedAt: 2000, title: "합쳐질 책", author: "저자", createdAt: 2000 },
          ],
          items: [
            {
              syncId: "q1",
              updatedAt: 1000,
              type: "QUOTE",
              title: "합쳐질 책",
              body: "출처를 잃으면 안 되는 문장",
              bookSyncId: "b1",
              bookPage: 12,
              createdAt: 1000,
            },
          ],
        }),
      })
    ).json();

    assert.equal(merged.books.length, 1);
    const quote = merged.items.find((item) => item.syncId === "q1");
    assert.equal(quote.bookSyncId, merged.books[0].syncId, "글귀가 출처를 잃었습니다.");
    assert.equal(quote.bookPage, 12);
  });

  it("업로드는 책도 통째로 교체한다", async () => {
    await api("/api/snapshot", {
      method: "PUT",
      body: emptySnapshot({
        books: [{ syncId: "book-old", updatedAt: 1000, title: "예전 책", createdAt: 1000 }],
      }),
    });

    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });

    // 여기서 남으면 사용자가 지운 책이 다음 병합에 서버에서 되살아난다.
    const stored = await (await api("/api/snapshot")).json();
    assert.equal(stored.books.length, 0);
  });

  it("여러 기기에서 온 같은 숫자 id를 서로 덮어쓰지 않는다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          books: [
            { id: 1, syncId: "device-a", updatedAt: 1000, title: "A기기 책", createdAt: 1000 },
            { id: 1, syncId: "device-b", updatedAt: 1000, title: "B기기 책", createdAt: 1000 },
          ],
        }),
      })
    ).json();

    assert.equal(merged.books.length, 2);
    assert.deepEqual(merged.books.map((book) => book.id).sort(), [1, 2]);
  });
});

describe("첨부 파일", () => {
  // 1x1 PNG. 내용이 무엇이든 상관없지만 진짜 바이트여야 해시가 의미 있다.
  const onePixelPng = Buffer.from(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==",
    "base64",
  );

  function upload(body, mime) {
    const headers = { "Content-Type": mime };
    if (apiKey) headers["X-API-Key"] = apiKey;
    return fetch(`${baseUrl}/api/attachments`, { method: "POST", headers, body });
  }

  it("올린 사진을 그대로 다시 받는다", async () => {
    const created = await (await upload(onePixelPng, "image/png")).json();

    assert.match(created.id, /^[a-f0-9]{64}\.png$/);
    assert.equal(created.uri, `appgoodwords://attachment/${created.id}`);
    assert.equal(created.size, onePixelPng.length);

    const fetched = await api(`/api/attachments/${created.id}`);
    assert.equal(fetched.status, 200);
    assert.equal(fetched.headers.get("content-type"), "image/png");
    // 형식을 브라우저가 다시 추측하면 막아 둔 보람이 없다.
    assert.equal(fetched.headers.get("x-content-type-options"), "nosniff");
    assert.deepEqual(Buffer.from(await fetched.arrayBuffer()), onePixelPng);
  });

  it("올린 영상을 조각으로도 받는다(앱이 서버 영상을 틀며 앞뒤로 넘길 때)", async () => {
    // mp4 머리처럼 보이는 바이트. 서버는 내용을 보지 않고 형식만 지키므로 진짜 영상일 필요는 없다.
    const video = Buffer.concat([Buffer.from([0, 0, 0, 0x18]), Buffer.from("ftypmp42"), Buffer.alloc(64, 7)]);
    const created = await (await upload(video, "video/mp4")).json();
    assert.match(created.id, /\.mp4$/);

    const whole = await api(`/api/attachments/${created.id}`);
    assert.equal(whole.status, 200);
    assert.equal(whole.headers.get("accept-ranges"), "bytes");
    assert.equal(whole.headers.get("content-type"), "video/mp4");
    assert.equal(whole.headers.get("x-content-type-options"), "nosniff");
    assert.match(whole.headers.get("cache-control"), /immutable/);
    assert.deepEqual(Buffer.from(await whole.arrayBuffer()), video);

    const part = await api(`/api/attachments/${created.id}`, { headers: { Range: "bytes=4-11" } });
    assert.equal(part.status, 206);
    assert.equal(part.headers.get("content-range"), `bytes 4-11/${video.length}`);
    assert.equal(part.headers.get("content-type"), "video/mp4");
    assert.deepEqual(Buffer.from(await part.arrayBuffer()), video.subarray(4, 12));

    const beyond = await api(`/api/attachments/${created.id}`, { headers: { Range: `bytes=${video.length}-` } });
    assert.equal(beyond.status, 416);

    // 키 없이는 조각도 못 꺼낸다.
    const noKey = await api(`/api/attachments/${created.id}`, { key: "", headers: { Range: "bytes=0-3" } });
    assert.equal(noKey.status, 401);
  });

  it("같은 파일을 다시 올려도 한 벌만 쌓인다", async () => {
    const first = await (await upload(onePixelPng, "image/png")).json();
    const second = await (await upload(onePixelPng, "image/png")).json();

    assert.equal(first.id, second.id);
    assert.equal(second.reused, true);
  });

  it("사진·동영상·소리가 아니면 받지 않는다", async () => {
    // 아무 파일이나 받으면 서버가 파일 창고가 된다.
    const response = await upload(Buffer.from("#!/bin/sh\necho hi\n"), "application/x-sh");

    assert.equal(response.status, 415);
  });

  it("브라우저에서 스크립트가 도는 형식은 막는다", async () => {
    const svg = Buffer.from('<svg xmlns="http://www.w3.org/2000/svg"><script>alert(1)</script></svg>');

    const response = await upload(svg, "image/svg+xml");

    assert.equal(response.status, 415);
  });

  it("빈 파일은 받지 않는다", async () => {
    const response = await upload(Buffer.alloc(0), "image/png");

    assert.equal(response.status, 400);
  });

  it("이상한 주소로 다른 파일을 꺼내갈 수 없다", async () => {
    for (const id of ["..%2F..%2Fapp-good-words.db.json", "not-a-hash.png", "a".repeat(64)]) {
      const response = await api(`/api/attachments/${id}`);
      assert.equal(response.status, 400, `${id}가 통과했습니다.`);
    }
  });

  it("키 없이는 첨부를 꺼내갈 수 없다", async () => {
    const created = await (await upload(onePixelPng, "image/png")).json();

    // 주소만 알면 누구나 사진을 볼 수 있으면 안 된다.
    const response = await api(`/api/attachments/${created.id}`, { key: "" });

    assert.equal(response.status, 401);
  });

  it("없는 첨부는 404를 준다", async () => {
    const response = await api(`/api/attachments/${"0".repeat(64)}.png`);

    assert.equal(response.status, 404);
  });

  it("어느 기록도 안 가리키는 첨부를 세어 준다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
    const created = await (await upload(onePixelPng, "image/png")).json();

    const before = await (await api("/api/attachments")).json();
    assert.ok(before.unusedCount >= 1, "안 쓰는 첨부를 세지 못했습니다.");

    await api("/api/diaries", {
      method: "POST",
      body: { entryDate: "2026-08-17", body: "사진 붙인 일기", imageUris: [created.uri] },
    });

    const after = await (await api("/api/attachments")).json();
    assert.equal(after.unusedCount, before.unusedCount - 1);
  });

  it("첨부 주소는 병합을 그대로 통과한다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
    const created = await (await upload(onePixelPng, "image/png")).json();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          diaries: [
            {
              syncId: "diary-attach",
              updatedAt: 1000,
              entryDate: "2026-08-17",
              body: "기기에서 올린 사진",
              imageUris: [created.uri],
              createdAt: 1000,
            },
          ],
        }),
      })
    ).json();

    // 주소가 바뀌면 다른 기기에서 첨부를 못 찾는다.
    assert.deepEqual(merged.diaries[0].imageUris, [created.uri]);
  });

  it("할 일에 붙인 사진도 쓰이는 첨부로 센다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
    // 다른 시험과 겹치지 않는 파일이어야 셈이 이 할 일만의 것이 된다(1x1 PNG 뒤에 바이트를 붙여도 받는다).
    const photo = Buffer.concat([onePixelPng, Buffer.from(`todo-${Date.now()}`)]);
    const created = await (await upload(photo, "image/png")).json();
    const before = await (await api("/api/attachments")).json();

    await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({
        todos: [{ syncId: "todo-photo-used", updatedAt: 1000, title: "영수증 챙기기", dueDate: "2026-11-16", createdAt: 1000, imageUris: [created.uri] }],
      }),
    });

    // 할 일의 사진을 안 쓰는 것으로 세면, 숫자를 보고 지우는 사람이 살아 있는 사진을 지운다.
    const after = await (await api("/api/attachments")).json();
    assert.equal(after.unusedCount, before.unusedCount - 1);
  });

  it("할 일의 사진은 병합을 지나고, 웹에서 고치거나 완료해도 남는다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
    const created = await (await upload(onePixelPng, "image/png")).json();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          todos: [{ syncId: "todo-photo", updatedAt: 1000, title: "반품하기", dueDate: "2026-11-16", createdAt: 1000, imageUris: [created.uri] }],
        }),
      })
    ).json();
    const todo = merged.todos.find((candidate) => candidate.syncId === "todo-photo");
    // 서버가 칸을 모르면 여기서 사진이 빠지고, 다음 동기화가 기기의 사진까지 지운다.
    assert.deepEqual(todo.imageUris, [created.uri]);

    // 웹은 사진 칸 없이 고칩니다. 있던 사진이 그대로 남아야 합니다({...existing, ...payload}).
    const edited = await (
      await api(`/api/todos/${todo.id}`, { method: "PUT", body: { title: "택배 반품하기", dueDate: "2026-11-17", note: "" } })
    ).json();
    assert.equal(edited.title, "택배 반품하기");
    assert.deepEqual(edited.imageUris, [created.uri]);
    const done = await (await api(`/api/todos/${todo.id}/toggle-done`, { method: "POST" })).json();
    assert.deepEqual(done.imageUris, [created.uri]);

    // 웹에서 새로 만든 할 일은 사진이 빈 목록이다(없는 칸이 아니라).
    const fresh = await (await api("/api/todos", { method: "POST", body: { title: "물 사기", dueDate: "2026-11-16" } })).json();
    assert.deepEqual(fresh.imageUris, []);
  });

  it("반복하는 할 일은 병합을 지나고, 웹에서 끝내면 같은 규칙으로 다음 회차가 한 번만 생긴다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
    // 오늘보다 한참 뒤의 날을 씁니다 — 다음 회차는 "오늘이나 그 뒤의 첫 회차"라 지난 날이면 시험 날짜에 따라 달라집니다.
    const remindAt = new Date(2099, 0, 30, 21, 30).getTime(); // 마감 전날 저녁
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          todos: [{
            syncId: "rent", updatedAt: 1000, title: "월세 내기", note: "계좌", dueDate: "2099-01-31", createdAt: 1000,
            remindAt, imageUris: [], repeatRule: "MONTHLY:31",
          }],
        }),
      })
    ).json();
    const rent = merged.todos.find((todo) => todo.syncId === "rent");
    // 서버가 칸을 모르면 여기서 반복이 빠지고, 다음 동기화가 기기의 반복까지 지운다.
    assert.equal(rent.repeatRule, "MONTHLY:31");
    assert.equal(rent.repeatedAt, null);

    const done = await (await api(`/api/todos/${rent.id}/toggle-done`, { method: "POST" })).json();
    assert.ok(done.doneAt > 0);
    assert.ok(done.repeatedAt > 0);
    // 1월 31일의 매달은 2월에는 마지막 날입니다. 알람은 같은 날 차이(전날)·같은 시각으로 따라갑니다.
    assert.equal(done.nextTodo.dueDate, "2099-02-28");
    assert.equal(done.nextTodo.repeatRule, "MONTHLY:31");
    assert.equal(done.nextTodo.remindAt, new Date(2099, 1, 27, 21, 30).getTime());
    assert.equal(done.nextTodo.note, "계좌");
    assert.equal(done.nextTodo.doneAt, null);
    assert.notEqual(done.nextTodo.syncId, "rent");

    // 끝냄을 거뒀다 다시 끝내도 다음 회차는 하나뿐입니다.
    await api(`/api/todos/${rent.id}/toggle-done`, { method: "POST" });
    const again = await (await api(`/api/todos/${rent.id}/toggle-done`, { method: "POST" })).json();
    assert.equal(again.nextTodo, undefined);
    const stored = await (await api("/api/snapshot")).json();
    assert.equal(stored.todos.length, 2);

    // 2월 28일 회차를 끝내면 3월에는 다시 31일입니다.
    const february = stored.todos.find((todo) => todo.dueDate === "2099-02-28");
    const third = await (await api(`/api/todos/${february.id}/toggle-done`, { method: "POST" })).json();
    assert.equal(third.nextTodo.dueDate, "2099-03-31");
  });

  it("웹에서 반복 칸 없이 고쳐도 반복은 남고, 날짜를 옮기면 매달의 날도 옮겨 간다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
    const monthly = await (
      await api("/api/todos", { method: "POST", body: { title: "카드값", dueDate: "2099-05-10", repeatRule: "MONTHLY:10" } })
    ).json();
    const renamed = await (
      await api(`/api/todos/${monthly.id}`, { method: "PUT", body: { title: "카드값 이체", dueDate: "2099-05-10", note: "" } })
    ).json();
    assert.equal(renamed.repeatRule, "MONTHLY:10");
    const moved = await (
      await api(`/api/todos/${monthly.id}`, { method: "PUT", body: { title: "카드값 이체", dueDate: "2099-05-20", note: "" } })
    ).json();
    assert.equal(moved.repeatRule, "MONTHLY:20");

    // 매주는 요일이 날짜에서 나오므로 규칙이 그대로입니다. 2주마다 회차는 14일 뒤입니다.
    const biweekly = await (
      await api("/api/todos", { method: "POST", body: { title: "분리수거", dueDate: "2099-05-07", repeatRule: "BIWEEKLY" } })
    ).json();
    const shifted = await (
      await api(`/api/todos/${biweekly.id}`, { method: "PUT", body: { title: "분리수거", dueDate: "2099-05-08", note: "" } })
    ).json();
    assert.equal(shifted.repeatRule, "BIWEEKLY");
    const next = (await (await api(`/api/todos/${biweekly.id}/toggle-done`, { method: "POST" })).json()).nextTodo;
    assert.equal(next.dueDate, "2099-05-22");
  });

  it("읽을 수 없는 반복과 날짜 없는 반복은 버리고, 반복이 다르면 같은 날 같은 이름도 다른 할 일이다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          todos: [
            { syncId: "daily", updatedAt: 1000, title: "약 먹기", dueDate: "2099-01-01", createdAt: 1000, repeatRule: "DAILY" },
            { syncId: "someday", updatedAt: 1000, title: "여행", dueDate: "", createdAt: 1000, repeatRule: "YEARLY:05-01" },
            { syncId: "leap", updatedAt: 1000, title: "생일", dueDate: "2096-02-29", createdAt: 1000, repeatRule: "YEARLY:02-29" },
            { syncId: "once", updatedAt: 1000, title: "월세", dueDate: "2099-03-05", createdAt: 1000 },
            { syncId: "monthly", updatedAt: 1000, title: "월세", dueDate: "2099-03-05", createdAt: 1000, repeatRule: "MONTHLY:5" },
            // 휴대폰과 웹이 같은 회차를 끝내 둘 다 다음 회차를 만든 경우 — 반복까지 같으면 하나로 합친다.
            { syncId: "round-a", updatedAt: 1000, title: "분리수거", dueDate: "2099-03-12", createdAt: 1000, repeatRule: "WEEKLY" },
            { syncId: "round-b", updatedAt: 1001, title: "분리수거", dueDate: "2099-03-12", createdAt: 1001, repeatRule: "WEEKLY" },
          ],
        }),
      })
    ).json();
    const bySyncId = Object.fromEntries(merged.todos.map((todo) => [todo.syncId, todo]));
    assert.equal(bySyncId.daily.repeatRule, "");
    assert.equal(bySyncId.someday.repeatRule, "");
    assert.equal(bySyncId.leap.repeatRule, "YEARLY:02-29");
    assert.equal(bySyncId.once.repeatRule, "");
    assert.equal(bySyncId.monthly.repeatRule, "MONTHLY:5");
    assert.equal(merged.todos.filter((todo) => todo.title === "분리수거").length, 1);

    // 2월 29일의 매년은 윤년이 아닌 해에 28일입니다.
    const leap = await (await api(`/api/todos/${bySyncId.leap.id}/toggle-done`, { method: "POST" })).json();
    assert.ok(leap.nextTodo.dueDate >= "2097-02-28");
    assert.match(leap.nextTodo.dueDate, /-02-2[89]$/);
  });
});

describe("라우팅", () => {
  it("없는 엔드포인트는 404를 준다", async () => {
    const response = await api("/api/nope");

    assert.equal(response.status, 404);
  });
});

describe("설치 파일 내주기", () => {
  // 앱은 설치 파일을 안드로이드 DownloadManager로 받습니다. 끊긴 데서 이어 받으려면 크기·ETag·Range가 있어야 합니다.
  // 이 PC에 게시해 둔 설치 파일을 건드리지 않도록 화면 자리를 따로 만들어 서버를 하나 더 띄웁니다.
  let updateServer;
  const apk = Buffer.from(Array.from({ length: 70_000 }, (_, index) => (index * 31 + 7) % 256));
  const fileName = "app-good-words-9.9.9-999-abcdef12.apk";

  before(async () => {
    const webRoot = join(workDir, "web-root");
    await mkdir(join(webRoot, "update"), { recursive: true });
    await writeFile(join(webRoot, "index.html"), "<!doctype html><title>화면</title>", "utf8");
    await writeFile(join(webRoot, "update", fileName), apk);
    updateServer = await startServer({ APP_GOOD_WORDS_WEB_ROOT: webRoot });
  });

  after(() => {
    if (updateServer) updateServer.stop();
  });

  const get = (path, headers = {}) => fetch(`${updateServer.url}${path}`, { headers });

  it("통째로 줄 때 크기와 ETag와 이어 받기를 알린다", async () => {
    const response = await get(`/update/${fileName}`);

    assert.equal(response.status, 200);
    assert.equal(response.headers.get("content-type"), "application/vnd.android.package-archive");
    assert.equal(response.headers.get("content-length"), String(apk.length));
    assert.equal(response.headers.get("accept-ranges"), "bytes");
    assert.match(response.headers.get("etag"), /^"[0-9a-f]+-[0-9a-f]+"$/);
    assert.deepEqual(Buffer.from(await response.arrayBuffer()), apk);
  });

  it("받은 데부터 이어 받으면 나머지만 206으로 준다", async () => {
    const etag = (await get(`/update/${fileName}`)).headers.get("etag");

    const response = await get(`/update/${fileName}`, { Range: "bytes=50000-", "If-Match": etag });

    assert.equal(response.status, 206);
    assert.equal(response.headers.get("content-range"), `bytes 50000-${apk.length - 1}/${apk.length}`);
    assert.equal(response.headers.get("content-length"), String(apk.length - 50_000));
    assert.deepEqual(Buffer.from(await response.arrayBuffer()), apk.subarray(50_000));
  });

  it("끝을 정한 조각과 끝에서 센 조각도 준다", async () => {
    const middle = await get(`/update/${fileName}`, { Range: "bytes=10-19" });
    assert.equal(middle.status, 206);
    assert.deepEqual(Buffer.from(await middle.arrayBuffer()), apk.subarray(10, 20));

    const tail = await get(`/update/${fileName}`, { Range: "bytes=-5" });
    assert.equal(tail.status, 206);
    assert.deepEqual(Buffer.from(await tail.arrayBuffer()), apk.subarray(apk.length - 5));
  });

  it("그사이 파일이 바뀌었으면 412로 이어 받기를 막는다", async () => {
    // 앞부분과 뒷부분이 다른 파일에서 오면 해시가 맞을 리 없고, 앱은 처음부터 다시 받습니다.
    const response = await get(`/update/${fileName}`, { Range: "bytes=100-", "If-Match": '"0-0"' });

    assert.equal(response.status, 412);
  });

  it("If-Range가 지금 파일이 아니면 조각이 아니라 통째로 준다", async () => {
    const response = await get(`/update/${fileName}`, { Range: "bytes=100-", "If-Range": '"0-0"' });

    assert.equal(response.status, 200);
    assert.equal(response.headers.get("content-length"), String(apk.length));
    await response.arrayBuffer();
  });

  it("파일 끝을 넘는 조각은 416이다", async () => {
    const response = await get(`/update/${fileName}`, { Range: `bytes=${apk.length}-` });

    assert.equal(response.status, 416);
    assert.equal(response.headers.get("content-range"), `bytes */${apk.length}`);
  });

  it("없는 설치 파일은 화면 대신 404다", async () => {
    // 화면 주소처럼 index.html을 주면 앱이 그것을 설치 파일로 받아 "해시가 다르다"는 엉뚱한 말을 합니다.
    const missing = await get("/update/app-good-words-0.0.0-1-00000000.apk");
    assert.equal(missing.status, 404);
    await missing.arrayBuffer();

    // 화면의 다른 주소는 지금처럼 index.html로 갑니다.
    const page = await get("/goals");
    assert.equal(page.status, 200);
    assert.match(await page.text(), /<title>화면<\/title>/);
  });
});

describe("일기와 할 일 병합", () => {
  async function resetServer() {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
  }

  it("일기를 보내면 서버에 남고 첨부 목록도 함께 온다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          diaries: [
            {
              syncId: "diary-1",
              updatedAt: 1000,
              entryDate: "2026-08-12",
              title: "오늘",
              body: "적어 둔 내용",
              imageUris: ["content://photo/1"],
              audioUris: ["content://audio/1"],
              createdAt: 1000,
            },
          ],
        }),
      })
    ).json();

    assert.equal(merged.diaries.length, 1);
    assert.equal(merged.diaries[0].entryDate, "2026-08-12");
    assert.deepEqual(merged.diaries[0].imageUris, ["content://photo/1"]);
    assert.deepEqual(merged.diaries[0].audioUris, ["content://audio/1"]);
    assert.deepEqual(merged.diaries[0].videoUris, []);
  });

  it("일기의 날씨와 기분도 함께 오간다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          diaries: [
            {
              syncId: "diary-weather",
              updatedAt: 1000,
              entryDate: "2026-08-17",
              body: "비 오는 날",
              weather: "RAIN",
              mood: "GOOD",
              createdAt: 1000,
            },
          ],
        }),
      })
    ).json();

    assert.equal(merged.diaries[0].weather, "RAIN");
    assert.equal(merged.diaries[0].mood, "GOOD");
  });

  it("고르지 않은 날씨와 기분은 빈 값으로 남는다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          diaries: [{ syncId: "diary-plain", updatedAt: 1000, entryDate: "2026-08-17", body: "그냥 하루", createdAt: 1000 }],
        }),
      })
    ).json();

    // null이나 undefined가 되면 앱이 읽을 때 "null"이라는 날씨가 생긴다.
    assert.equal(merged.diaries[0].weather, "");
    assert.equal(merged.diaries[0].mood, "");
  });

  it("서버가 모르는 날씨 값도 지우지 않고 그대로 둔다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          diaries: [
            {
              syncId: "diary-future",
              updatedAt: 1000,
              entryDate: "2026-08-17",
              body: "새 앱이 보낸 일기",
              weather: "AURORA",
              createdAt: 1000,
            },
          ],
        }),
      })
    ).json();

    // 서버가 선택지를 검사하면, 앱이 새 날씨를 추가할 때마다 서버도 같이 고쳐야 한다.
    assert.equal(merged.diaries[0].weather, "AURORA");
  });

  it("감사·반성 일기의 종류와 답이 기기 사이를 오간다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          diaries: [
            {
              syncId: "diary-gratitude",
              updatedAt: 1000,
              entryDate: "2026-08-18",
              kind: "GRATITUDE",
              // 가운데 빈칸. 자리를 잃으면 마지막 답이 첫 물음의 답이 된다.
              answers: ["따뜻한 커피", "", "비 그친 하늘"],
              createdAt: 1000,
            },
          ],
        }),
      })
    ).json();

    assert.equal(merged.diaries[0].kind, "GRATITUDE");
    assert.deepEqual(merged.diaries[0].answers, ["따뜻한 커피", "", "비 그친 하늘"]);
  });

  it("종류가 없던 시절의 일기는 자유 일기가 된다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          diaries: [{ syncId: "diary-old", updatedAt: 1000, entryDate: "2026-08-17", body: "예전 일기", createdAt: 1000 }],
        }),
      })
    ).json();

    // 빈 값으로 두면 앱에서 아무 종류도 고르지 않은 일기가 된다.
    assert.equal(merged.diaries[0].kind, "FREE");
    assert.deepEqual(merged.diaries[0].answers, []);
  });

  it("서버가 모르는 일기 종류도 지우지 않고 그대로 둔다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          diaries: [
            {
              syncId: "diary-future-kind",
              updatedAt: 1000,
              entryDate: "2026-08-17",
              kind: "MORNING_PAGE",
              answers: ["새 앱이 보낸 답"],
              createdAt: 1000,
            },
          ],
        }),
      })
    ).json();

    assert.equal(merged.diaries[0].kind, "MORNING_PAGE");
  });

  it("같은 날 쓴 감사 일기와 반성 일기는 합쳐지지 않는다", async () => {
    await resetServer();

    // 앱 SyncDeduplicator와 같은 기준이어야 한다. 종류를 안 보면 한쪽이 사라진다.
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          diaries: [
            {
              syncId: "diary-g",
              updatedAt: 1000,
              entryDate: "2026-08-18",
              kind: "GRATITUDE",
              answers: ["커피"],
              createdAt: 1000,
            },
            {
              syncId: "diary-r",
              updatedAt: 2000,
              entryDate: "2026-08-18",
              kind: "REFLECTION",
              answers: ["커피"],
              createdAt: 2000,
            },
          ],
        }),
      })
    ).json();

    assert.equal(merged.diaries.length, 2);
  });

  it("답만 적은 일기도 저장한다", async () => {
    await resetServer();

    // 감사 일기는 본문 없이 답만 적는 날이 흔하다. 앱의 hasSomethingToSave와 같은 기준이어야 한다.
    const created = await (
      await api("/api/diaries", {
        method: "POST",
        body: { entryDate: "2026-08-18", kind: "GRATITUDE", answers: ["", "고마운 사람"] },
      })
    ).json();

    assert.deepEqual(created.answers, ["", "고마운 사람"]);
  });

  it("답이 모두 비어 있으면 저장하지 않는다", async () => {
    await resetServer();

    const response = await api("/api/diaries", {
      method: "POST",
      body: { entryDate: "2026-08-18", kind: "GRATITUDE", answers: ["", "  "] },
    });

    assert.equal(response.status, 400);
  });

  it("날짜가 없는 일기는 놓을 자리가 없어 버린다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          diaries: [{ syncId: "diary-bad", updatedAt: 1000, body: "날짜 없음", createdAt: 1000 }],
        }),
      })
    ).json();

    assert.equal(merged.diaries.length, 0);
  });

  it("할 일의 완료 표시는 최근에 누른 쪽을 따른다", async () => {
    await resetServer();
    await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({
        todos: [
          {
            syncId: "todo-1",
            updatedAt: 1000,
            title: "우체국 가기",
            dueDate: "2026-08-12",
            doneAt: null,
            createdAt: 1000,
          },
        ],
      }),
    });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          todos: [
            {
              syncId: "todo-1",
              updatedAt: 5000,
              title: "우체국 가기",
              dueDate: "2026-08-12",
              doneAt: 4900,
              createdAt: 1000,
            },
          ],
        }),
      })
    ).json();

    assert.equal(merged.todos.length, 1);
    assert.equal(merged.todos[0].doneAt, 4900);
  });

  it("알람과 완료 시각이 없으면 0이 아니라 null로 남는다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          todos: [{ syncId: "todo-2", updatedAt: 1000, title: "물 사기", dueDate: "2026-08-12", createdAt: 1000 }],
        }),
      })
    ).json();

    // 0으로 바뀌면 1970년에 울린 알람, 1970년에 끝낸 일이 된다.
    assert.equal(merged.todos[0].remindAt, null);
    assert.equal(merged.todos[0].doneAt, null);
  });

  it("삭제 표식을 보내면 일기와 할 일도 지워진다", async () => {
    await resetServer();
    await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({
        diaries: [{ syncId: "diary-del", updatedAt: 1000, entryDate: "2026-08-12", body: "지울 일기", createdAt: 1000 }],
        todos: [{ syncId: "todo-del", updatedAt: 1000, title: "지울 할 일", dueDate: "2026-08-12", createdAt: 1000 }],
      }),
    });

    const now = Date.now();
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          deletions: [
            { syncId: "diary-del", entityType: "DIARY", deletedAt: now },
            { syncId: "todo-del", entityType: "TODO", deletedAt: now },
          ],
        }),
      })
    ).json();

    assert.equal(merged.diaries.length, 0);
    assert.equal(merged.todos.length, 0);
  });

  it("업로드는 일기와 할 일도 통째로 교체한다", async () => {
    await api("/api/snapshot", {
      method: "PUT",
      body: emptySnapshot({
        diaries: [{ syncId: "diary-old", updatedAt: 1000, entryDate: "2026-08-01", body: "예전 일기", createdAt: 1000 }],
        todos: [{ syncId: "todo-old", updatedAt: 1000, title: "예전 할 일", dueDate: "2026-08-01", createdAt: 1000 }],
      }),
    });

    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });

    // 여기서 남으면 사용자가 지운 일기가 다음 병합에 서버에서 되살아난다.
    const stored = await (await api("/api/snapshot")).json();
    assert.equal(stored.diaries.length, 0);
    assert.equal(stored.todos.length, 0);
  });

  it("여러 기기에서 온 같은 숫자 id를 서로 덮어쓰지 않는다", async () => {
    await resetServer();
    await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({
        todos: [{ id: 1, syncId: "todo-a", updatedAt: 1000, title: "A기기 할 일", dueDate: "2026-08-12", createdAt: 1000 }],
      }),
    });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          todos: [{ id: 1, syncId: "todo-b", updatedAt: 1000, title: "B기기 할 일", dueDate: "2026-08-12", createdAt: 1000 }],
        }),
      })
    ).json();

    assert.equal(merged.todos.length, 2);
    assert.deepEqual(
      merged.todos.map((todo) => todo.id).sort(),
      [1, 2],
      "번호를 다시 매기지 않으면 둘 다 id=1이라 하나가 사라진다"
    );
  });
});

describe("같은 내용 합치기", () => {
  async function resetServer() {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
  }

  function quote(syncId, title, body, updatedAt = 1000) {
    return { syncId, updatedAt, type: "QUOTE", title, body, createdAt: updatedAt };
  }

  it("처음 붙일 때 앱과 서버의 같은 기본 글귀가 두 벌이 되지 않는다", async () => {
    await resetServer();
    await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({ items: [quote("server-1", "오늘의 기준", "행동은 감정이 따라올 때까지 기다리면 늘 늦다.")] }),
    });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({ items: [quote("app-1", "오늘의 기준", "행동은 감정이 따라올 때까지 기다리면 늘 늦다.")] }),
      })
    ).json();

    assert.equal(merged.items.length, 1);
  });

  it("사라진 쪽을 가리키던 이력은 남은 쪽으로 옮겨 붙는다", async () => {
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("server-1", "제목", "본문", 2000)] }) });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          items: [quote("app-1", "제목", "본문", 1000)],
          exposureEvents: [
            {
              syncId: "event-1",
              contentItemId: 1,
              contentItemSyncId: "app-1",
              contentTitle: "제목",
              contentType: "QUOTE",
              eventType: "SURFACED",
              trigger: "MANUAL_REFRESH",
              occurredAt: 1000,
            },
          ],
        }),
      })
    ).json();

    const survivor = merged.items.find((entry) => entry.syncId === "server-1");
    assert.ok(survivor, "최근에 손댄 쪽이 남아야 합니다.");
    // 부모를 잃으면 이력이 어느 글귀 것인지 알 수 없게 된다.
    assert.equal(merged.exposureEvents[0].contentItemSyncId, "server-1");
    assert.equal(merged.exposureEvents[0].contentItemId, survivor.id);
  });

  it("이력 자체는 합치지 않는다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          items: [quote("item-1", "제목", "본문")],
          exposureEvents: ["e1", "e2"].map((syncId) => ({
            syncId,
            contentItemId: 1,
            contentItemSyncId: "item-1",
            contentTitle: "제목",
            contentType: "QUOTE",
            eventType: "SURFACED",
            trigger: "MANUAL_REFRESH",
            occurredAt: 1000,
          })),
        }),
      })
    ).json();

    // 같은 글귀를 두 번 본 것은 진짜로 두 번 본 것이다.
    assert.equal(merged.exposureEvents.length, 2);
  });

  it("내용이 다르면 합치지 않는다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          items: [quote("a", "오늘의 기준", "본문 하나"), quote("b", "오늘의 기준", "본문 둘")],
        }),
      })
    ).json();

    assert.equal(merged.items.length, 2);
  });

  it("서버가 고른 승자는 앱이 고른 승자와 같다", async () => {
    // 시각이 같으면 순서만 뒤집혀도 승자가 달라질 수 있다.
    // 그러면 두 기기가 병합할 때마다 서로를 고쳐 영원히 끝나지 않는다.
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({ items: [quote("aaa", "제목", "본문", 1000), quote("bbb", "제목", "본문", 1000)] }),
      })
    ).json();

    assert.equal(merged.items.length, 1);
    // 앱의 SyncDeduplicator도 같은 시각이면 syncId가 큰 쪽을 남긴다.
    assert.equal(merged.items[0].syncId, "bbb");
  });

  it("같은 날 글 없이 사진만 올린 일기는 각각 남는다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          diaries: [
            { syncId: "d1", updatedAt: 1000, entryDate: "2026-08-12", imageUris: ["content://a"], createdAt: 1000 },
            { syncId: "d2", updatedAt: 2000, entryDate: "2026-08-12", imageUris: ["content://b"], createdAt: 2000 },
          ],
        }),
      })
    ).json();

    // 합치면 한쪽 사진이 사라진다.
    assert.equal(merged.diaries.length, 2);
  });

  it("같은 날 기분만 다른 일기는 각각 남는다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          diaries: [
            { syncId: "d1", updatedAt: 1000, entryDate: "2026-08-17", mood: "GOOD", createdAt: 1000 },
            { syncId: "d2", updatedAt: 2000, entryDate: "2026-08-17", mood: "SAD", createdAt: 2000 },
          ],
        }),
      })
    ).json();

    // 합치면 한쪽 기분이 사라진다. 앱의 SyncDeduplicator와 같은 판정이어야 한다.
    assert.equal(merged.diaries.length, 2);
  });

  it("날씨와 기분까지 같은 일기는 하나로 합친다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          diaries: [
            { syncId: "d1", updatedAt: 1000, entryDate: "2026-08-17", body: "같은 하루", weather: "RAIN", mood: "GOOD", createdAt: 1000 },
            { syncId: "d2", updatedAt: 2000, entryDate: "2026-08-17", body: "같은 하루", weather: "RAIN", mood: "GOOD", createdAt: 2000 },
          ],
        }),
      })
    ).json();

    assert.equal(merged.diaries.length, 1);
    assert.equal(merged.diaries[0].syncId, "d2");
  });

  it("두 기기가 같은 할 일을 만들면 하나로 합친다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          todos: [
            { syncId: "t1", updatedAt: 1000, title: "우체국 가기", dueDate: "2026-08-12", createdAt: 1000 },
            { syncId: "t2", updatedAt: 2000, title: "우체국 가기", dueDate: "2026-08-12", createdAt: 2000 },
          ],
        }),
      })
    ).json();

    assert.equal(merged.todos.length, 1);
  });

  it("같은 날 같은 이름의 할 일이라도 붙인 사진이 다르면 합치지 않는다", async () => {
    await resetServer();
    const receipt = (letter) => `appgoodwords://attachment/${letter.repeat(64)}.jpg`;

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          todos: [
            { syncId: "t1", updatedAt: 1000, title: "반품하기", dueDate: "2026-11-16", createdAt: 1000, imageUris: [receipt("a")] },
            { syncId: "t2", updatedAt: 2000, title: "반품하기", dueDate: "2026-11-16", createdAt: 2000, imageUris: [receipt("b")] },
            { syncId: "t3", updatedAt: 3000, title: "반품하기", dueDate: "2026-11-16", createdAt: 3000, imageUris: [receipt("b")] },
          ],
        }),
      })
    ).json();

    // 영수증이 다른 두 반품은 다른 할 일이다. 합치면 한쪽 사진이 사라진다. 사진까지 같은 것은 하나로 합친다(앱과 같게).
    assert.deepEqual(
      merged.todos.map((todo) => todo.imageUris[0]).sort(),
      [receipt("a"), receipt("b")],
    );
  });

  it("합친 뒤 다시 보내도 결과가 흔들리지 않는다", async () => {
    await resetServer();
    const body = emptySnapshot({
      items: [quote("server-1", "제목", "본문", 2000), quote("app-1", "제목", "본문", 1000)],
    });

    const first = await (await api("/api/sync", { method: "POST", body })).json();
    const second = await (await api("/api/sync", { method: "POST", body })).json();

    // 매번 결과가 달라지면 두 기기가 영원히 서로를 고친다.
    assert.equal(first.items.length, 1);
    assert.equal(second.items.length, 1);
    assert.equal(first.items[0].syncId, second.items[0].syncId);
  });
});

describe("AI 돌아보기", () => {
  function report(overrides = {}) {
    return {
      id: 1,
      syncId: "report-1",
      updatedAt: 1_000,
      period: "WEEKLY",
      periodStart: "2026-08-17",
      periodEnd: "2026-08-23",
      model: "gpt-4o-mini",
      strengths: ["이레 내내 물을 마셨습니다."],
      improvements: [],
      suggestedQuote: "작게 시작하라.",
      suggestedQuoteAuthor: "",
      suggestedRoutines: ["자기 전 스트레칭"],
      guide: "천천히 가도 됩니다.",
      createdAt: 1_000,
      ...overrides,
    };
  }

  it("받아 둔 돌아보기가 스냅샷에 그대로 남는다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ growthReports: [report()] }) });

    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.growthReports.length, 1);
    assert.equal(stored.growthReports[0].guide, "천천히 가도 됩니다.");
    assert.deepEqual(stored.growthReports[0].suggestedRoutines, ["자기 전 스트레칭"]);
    assert.equal(stored.growthReportCount, 1);
  });

  it("알맹이가 없는 것은 받아 두지 않는다", async () => {
    // 화면에 놓아도 빈 카드만 보인다.
    await api("/api/snapshot", {
      method: "PUT",
      body: emptySnapshot({
        growthReports: [report({ strengths: [], improvements: [], suggestedRoutines: [], suggestedQuote: "", guide: "" })],
      }),
    });

    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.growthReports.length, 0);
  });

  it("같은 기간을 두고 두 기기가 각각 받은 것은 하나로 합친다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ growthReports: [report()] }) });

    // 글은 달라도 같은 주를 두고 쓴 것이다. 본문까지 견주면 늘 다른 것이 되어 쌓이기만 한다.
    await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({
        growthReports: [
          report({ id: 9, syncId: "report-2", updatedAt: 2_000, createdAt: 2_000, guide: "다르게 쓴 글" }),
        ],
      }),
    });
    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.growthReports.length, 1);
    // 최신 updatedAt이 남는다.
    assert.equal(stored.growthReports[0].guide, "다르게 쓴 글");
    // 사라진 쪽에는 삭제 표식을 남겨야, 바뀐 것만 받는 기기도 사라진 사실을 안다.
    assert.ok(stored.deletions.some((entry) => entry.entityType === "GROWTH_REPORT"));
  });

  it("서버에 AI 열쇠가 없으면 왜 안 되는지 알려 준다", async () => {
    const response = await api("/api/growth-feedback", {
      method: "POST",
      body: { system: "코치입니다", user: "기록입니다", model: "gpt-6-luna" },
    });
    const body = await response.json();

    assert.equal(response.status, 503);
    assert.ok(body.error.includes("OPENAI_API_KEY"), body.error);
  });

  it("물어볼 내용이 비어 있으면 부르지 않는다", async () => {
    const response = await api("/api/growth-feedback", { method: "POST", body: { system: "코치입니다" } });

    // 열쇠를 보기 전에 막는다. 빈 물음은 열쇠가 있어도 보낼 것이 없다.
    assert.equal(response.status, 400);
  });

  it("클로드로 물으면 클로드 열쇠를 찾는다", async () => {
    // 열쇠가 둘로 나뉘어 있다. 어느 쪽을 넣어야 하는지 사유에 적히지 않으면 사용자가 알 수 없다.
    const response = await api("/api/growth-feedback", {
      method: "POST",
      body: { system: "코치입니다", user: "기록입니다", provider: "anthropic", model: "claude-opus-5-5" },
    });
    const body = await response.json();

    assert.equal(response.status, 503);
    assert.ok(body.error.includes("ANTHROPIC_API_KEY"), body.error);
  });

  it("모르는 공급자는 조용히 다른 곳으로 보내지 않는다", async () => {
    // OpenAI로 슬쩍 돌리면 사용자가 고른 곳이 아닌 데로 기록이 나간다.
    const response = await api("/api/growth-feedback", {
      method: "POST",
      body: { system: "코치입니다", user: "기록입니다", provider: "gemini" },
    });

    assert.equal(response.status, 400);
  });

  it("공급자를 안 보내는 옛 앱은 OpenAI로 읽는다", async () => {
    const response = await api("/api/growth-feedback", {
      method: "POST",
      body: { system: "코치입니다", user: "기록입니다" },
    });
    const body = await response.json();

    assert.equal(response.status, 503);
    assert.ok(body.error.includes("OPENAI_API_KEY"), body.error);
  });

  it("Claude CLI에는 물음을 표준 입력과 파일로 건네고 도구 없이 돌린다", async () => {
    // 물음을 인자로 넘기면 ps로 남에게 보이고, 따옴표·줄바꿈이 셸에서 깨진다.
    const system = "코치입니다.\n\"따옴표\"와 %PATH% 같은 글자도 그대로 가야 합니다.";
    const user = "기록입니다.\n둘째 줄 & 셋째 | 줄";
    const response = await api("/api/growth-feedback", {
      method: "POST",
      body: { system, user, provider: "claude_cli", model: "claude-opus-5-5" },
    });
    const body = await response.json();

    assert.equal(response.status, 200, JSON.stringify(body));
    const seen = JSON.parse(body.text);
    assert.equal(seen.system, system);
    assert.equal(seen.user, user);
    assert.equal(seen.model, "claude-opus-5-5");
    assert.ok(seen.args.includes("-p"), seen.args.join(" "));
    assert.ok(seen.args.includes("--safe-mode"), seen.args.join(" "));
    assert.ok(seen.args.includes("--no-session-persistence"), seen.args.join(" "));
    // 도구를 끄는 빈 인자가 cmd.exe를 거쳐도 살아 있어야 한다. 사라지면 다음 옵션이 도구 이름이 된다.
    assert.equal(seen.args[seen.args.indexOf("--tools") + 1], "", seen.args.join(" "));
    // 서버 폴더가 아니라 빈 임시 폴더에서 돈다. 서버 DB 옆에서 돌면 CLAUDE.md든 DB든 손에 닿는다.
    assert.ok(seen.cwd.includes("appgoodwords-ai-"), seen.cwd);
  });

  it("Codex CLI에는 일러 주는 말을 앞에 붙여 표준 입력으로 건네고 답은 파일로 받는다", async () => {
    const response = await api("/api/growth-feedback", {
      method: "POST",
      body: { system: "코치입니다", user: "기록입니다", provider: "codex_cli", model: "gpt-6.1-sol" },
    });
    const body = await response.json();

    assert.equal(response.status, 200, JSON.stringify(body));
    const seen = JSON.parse(body.text);
    assert.equal(seen.input, "코치입니다\n\n기록입니다");
    assert.equal(seen.model, "gpt-6.1-sol");
    assert.equal(seen.args[0], "exec");
    assert.ok(seen.args.includes("--ephemeral"), seen.args.join(" "));
    assert.ok(seen.args.includes("--ignore-user-config"), seen.args.join(" "));
    assert.equal(seen.args.at(-1), "-");
    assert.ok(seen.cwd.includes("appgoodwords-ai-"), seen.cwd);
  });

  it("생각 깊이는 CLI 옵션으로 넘기고, 기본·모르는 값이면 넘기지 않는다", async () => {
    // 앱 1.35.0 설정 → AI의 생각 깊이(사용자가 정함, 2026-12-09). Codex는 기본이면 예전처럼 medium.
    const ask = async (provider, effort) => {
      const response = await api("/api/growth-feedback", {
        method: "POST",
        body: { system: "코치입니다", user: "기록입니다", provider, model: "", ...(effort === undefined ? {} : { effort }) },
      });
      const body = await response.json();
      assert.equal(response.status, 200, JSON.stringify(body));
      return JSON.parse(body.text).args;
    };
    const claudeHigh = await ask("claude_cli", "high");
    assert.equal(claudeHigh[claudeHigh.indexOf("--effort") + 1], "high", claudeHigh.join(" "));
    assert.ok(!(await ask("claude_cli")).includes("--effort"));
    // 다섯 단계 밖의 값(옛 앱·고친 요청)은 버린다. 인자로 나가는 글자라 더 그렇다.
    assert.ok(!(await ask("claude_cli", "ultra; rm -rf /")).includes("--effort"));
    assert.ok((await ask("codex_cli")).includes('model_reasoning_effort="medium"'));
    assert.ok((await ask("codex_cli", "max")).includes('model_reasoning_effort="max"'));
  });

  it("모델을 비워 보내면 CLI의 기본 모델을 쓴다", async () => {
    const response = await api("/api/growth-feedback", {
      method: "POST",
      body: { system: "코치입니다", user: "기록입니다", provider: "claude_cli", model: "" },
    });
    const body = await response.json();

    assert.equal(response.status, 200, JSON.stringify(body));
    const seen = JSON.parse(body.text);
    assert.ok(!seen.args.includes("--model"), seen.args.join(" "));
  });

  it("셸이 다르게 읽을 글자가 든 모델 이름은 CLI에 넘기지 않는다", async () => {
    // 모델 이름은 인자로 나가는 유일한 사용자 값이다.
    const response = await api("/api/growth-feedback", {
      method: "POST",
      body: { system: "코치입니다", user: "기록입니다", provider: "claude_cli", model: 'opus" && echo pwned' },
    });

    assert.equal(response.status, 400);
  });

  it("CLI가 실패하면 그 사유를 돌려준다", async () => {
    const claude = await api("/api/growth-feedback", {
      method: "POST",
      body: { system: "코치입니다", user: "기록입니다", provider: "claude_cli", model: "broken-model" },
    });
    const claudeBody = await claude.json();
    assert.equal(claude.status, 502);
    assert.ok(claudeBody.error.includes("모델을 찾을 수 없습니다"), claudeBody.error);

    // Codex는 사유를 stderr에 `ERROR: {json}`으로 찍는다. 배너에 묻히지 않게 message만 뽑는다.
    const codex = await api("/api/growth-feedback", {
      method: "POST",
      body: { system: "코치입니다", user: "기록입니다", provider: "codex_cli", model: "broken-model" },
    });
    const codexBody = await codex.json();
    assert.equal(codex.status, 502);
    assert.ok(codexBody.error.includes("이 모델은 쓸 수 없습니다"), codexBody.error);
  });

  it("서버에 CLI가 없으면 어디에 넣어야 하는지 알려 준다", async () => {
    const server = await startServer({ APP_GOOD_WORDS_CLAUDE_CLI: join(workDir, "no-such-claude") });
    try {
      const response = await fetch(`${server.url}/api/growth-feedback`, {
        method: "POST",
        headers: { "X-API-Key": apiKey, "Content-Type": "application/json" },
        body: JSON.stringify({ system: "코치입니다", user: "기록입니다", provider: "claude_cli" }),
      });
      const body = await response.json();

      assert.equal(response.status, 503);
      assert.ok(body.error.includes("APP_GOOD_WORDS_CLAUDE_CLI"), body.error);
    } finally {
      server.stop();
    }
  });

  it("CLI가 답을 주지 않으면 기다리다 끝내고 504를 돌려준다", async () => {
    // 영영 붙들고 있으면 앱은 사유 없이 시간 초과만 보고, 서버에는 CLI 프로세스가 쌓인다.
    const server = await startServer({
      APP_GOOD_WORDS_CLAUDE_CLI: fakeCliPath("claude"),
      APP_GOOD_WORDS_AI_TIMEOUT_MS: "1500",
    });
    try {
      const startedAt = Date.now();
      const response = await fetch(`${server.url}/api/growth-feedback`, {
        method: "POST",
        headers: { "X-API-Key": apiKey, "Content-Type": "application/json" },
        body: JSON.stringify({ system: "코치입니다", user: "기록입니다", provider: "claude_cli", model: "slow-model" }),
      });
      const body = await response.json();

      assert.equal(response.status, 504, JSON.stringify(body));
      assert.ok(body.error.includes("답하지 않았습니다"), body.error);
      assert.ok(Date.now() - startedAt < 20_000, "시간 안에 끝내지 않았다");
    } finally {
      server.stop();
    }
  });

  it("경로를 따로 주지 않으면 PATH에서 CLI를 찾는다", async () => {
    // Windows에서는 `claude.cmd`처럼 확장자가 붙어 있어 spawn이 알아서 찾지 못한다.
    // Windows의 환경 변수 이름은 `Path`일 수 있어, 있는 이름 그대로 덮어쓴다.
    const pathKey = Object.keys(process.env).find((key) => key.toUpperCase() === "PATH") || "PATH";
    const server = await startServer({
      APP_GOOD_WORDS_CLAUDE_CLI: "",
      [pathKey]: `${fakeCliDir}${delimiter}${process.env[pathKey] || ""}`,
    });
    try {
      const response = await fetch(`${server.url}/api/growth-feedback`, {
        method: "POST",
        headers: { "X-API-Key": apiKey, "Content-Type": "application/json" },
        body: JSON.stringify({ system: "코치입니다", user: "기록입니다", provider: "claude_cli" }),
      });
      const body = await response.json();

      assert.equal(response.status, 200, JSON.stringify(body));
      assert.equal(JSON.parse(body.text).user, "기록입니다");
    } finally {
      server.stop();
    }
  });

  it("Ollama에는 열쇠 없이 JSON으로 묻고 생각 모드를 끈다", async () => {
    const response = await api("/api/growth-feedback", {
      method: "POST",
      body: { system: "코치입니다", user: "기록입니다", provider: "ollama", model: "llama3.2:3b" },
    });
    const body = await response.json();

    assert.equal(response.status, 200, JSON.stringify(body));
    const seen = JSON.parse(body.text);
    assert.equal(seen.model, "llama3.2:3b");
    assert.deepEqual(seen.messages, [
      { role: "system", content: "코치입니다" },
      { role: "user", content: "기록입니다" },
    ]);
    // 앱은 답을 JSON으로 읽는다. 스트리밍이면 조각 여러 줄이 와서 읽을 수 없다.
    assert.equal(seen.format, "json");
    assert.equal(seen.stream, false);
    // 켜 두면 PC 한 대로는 생각하는 데만 시간을 다 쓴다.
    assert.equal(seen.think, false);
    // 생각한 내용은 답 글에 섞지 않는다.
    assert.ok(!body.text.includes("생각한 내용"), body.text);
  });

  it("생각 깊이를 보통 이상으로 고르면 Ollama의 생각 모드를 켠다", async () => {
    const think = async (effort) => {
      const response = await api("/api/growth-feedback", {
        method: "POST",
        body: { system: "코치입니다", user: "기록입니다", provider: "ollama", model: "llama3.2:3b", effort },
      });
      const body = await response.json();
      assert.equal(response.status, 200, JSON.stringify(body));
      return JSON.parse(body.text).think;
    };
    assert.equal(await think("low"), false);
    assert.equal(await think("medium"), true);
    assert.equal(await think("max"), true);
  });

  it("모델을 비워 보내면 Ollama에 받아 둔 것 중 글을 쓰는 가장 최근 모델을 쓴다", async () => {
    // 앱은 이 PC에 무엇이 받아져 있는지 모른다. 가장 최근 것이 임베딩 모델이면 건너뛴다.
    const response = await api("/api/growth-feedback", {
      method: "POST",
      body: { system: "코치입니다", user: "기록입니다", provider: "ollama", model: "" },
    });
    const body = await response.json();

    assert.equal(response.status, 200, JSON.stringify(body));
    assert.equal(JSON.parse(body.text).model, "qwen3.6:27b");
  });

  it("서버에 Ollama 모델을 정해 두면 비워 보낸 요청은 그 모델을 쓴다", async () => {
    const server = await startServer({
      APP_GOOD_WORDS_OLLAMA_URL: `${fakeOllama.url}/`,
      APP_GOOD_WORDS_OLLAMA_MODEL: "llama3.2:3b",
    });
    try {
      const ask = async (model) => {
        const response = await fetch(`${server.url}/api/growth-feedback`, {
          method: "POST",
          headers: { "X-API-Key": apiKey, "Content-Type": "application/json" },
          body: JSON.stringify({ system: "코치입니다", user: "기록입니다", provider: "ollama", model }),
        });
        const body = await response.json();
        assert.equal(response.status, 200, JSON.stringify(body));
        return JSON.parse(body.text).model;
      };

      assert.equal(await ask(""), "llama3.2:3b");
      // 기기가 고른 모델이 있으면 그것이 먼저다.
      assert.equal(await ask("qwen3.6:27b"), "qwen3.6:27b");
    } finally {
      server.stop();
    }
  });

  it("Ollama가 실패하면 그 사유를 돌려준다", async () => {
    // Ollama는 사유를 객체가 아니라 글 한 줄로 싣는다. 놓치면 "실패했습니다(404)"만 남는다.
    const response = await api("/api/growth-feedback", {
      method: "POST",
      body: { system: "코치입니다", user: "기록입니다", provider: "ollama", model: "missing-model" },
    });
    const body = await response.json();

    assert.equal(response.status, 502);
    assert.ok(body.error.includes("not found"), body.error);
  });

  it("Ollama가 꺼져 있으면 어디를 봐야 하는지 알려 준다", async () => {
    const probe = createServer();
    await new Promise((resolveListen) => probe.listen(0, "127.0.0.1", resolveListen));
    const closedUrl = `http://127.0.0.1:${probe.address().port}`;
    await new Promise((resolveClose) => probe.close(resolveClose));

    const server = await startServer({ APP_GOOD_WORDS_OLLAMA_URL: closedUrl, APP_GOOD_WORDS_OLLAMA_MODEL: "" });
    try {
      // 모델을 비워 보내면 목록부터 묻고, 고른 모델이 있으면 바로 대화를 청한다. 어느 쪽이 막혀도 같은 사유다.
      for (const model of ["", "qwen3.6:27b"]) {
        const response = await fetch(`${server.url}/api/growth-feedback`, {
          method: "POST",
          headers: { "X-API-Key": apiKey, "Content-Type": "application/json" },
          body: JSON.stringify({ system: "코치입니다", user: "기록입니다", provider: "ollama", model }),
        });
        const body = await response.json();

        assert.equal(response.status, 503, JSON.stringify(body));
        assert.ok(body.error.includes("APP_GOOD_WORDS_OLLAMA_URL"), body.error);
      }
    } finally {
      server.stop();
    }
  });

  it("Ollama가 답을 주지 않으면 기다리다 끝내고 504를 돌려준다", async () => {
    const server = await startServer({
      APP_GOOD_WORDS_OLLAMA_URL: fakeOllama.url,
      APP_GOOD_WORDS_AI_TIMEOUT_MS: "1500",
    });
    try {
      const startedAt = Date.now();
      const response = await fetch(`${server.url}/api/growth-feedback`, {
        method: "POST",
        headers: { "X-API-Key": apiKey, "Content-Type": "application/json" },
        body: JSON.stringify({ system: "코치입니다", user: "기록입니다", provider: "ollama", model: "slow-model" }),
      });
      const body = await response.json();

      assert.equal(response.status, 504, JSON.stringify(body));
      assert.ok(body.error.includes("답하지 않았습니다"), body.error);
      assert.ok(Date.now() - startedAt < 20_000, "시간 안에 끝내지 않았다");
    } finally {
      server.stop();
    }
  });
});

describe("AI 모델 목록과 답한 모델", () => {
  // 열쇠가 있는 서버. 두 API는 가짜로, Codex 목록은 가짜 폴더로 붙인다(이 PC의 진짜 ~/.codex를 읽지 않게).
  let fakeApis;
  let keyed;
  const askKeyed = (path, init = {}) =>
    fetch(`${keyed.url}${path}`, {
      ...init,
      headers: { "X-API-Key": apiKey, "Content-Type": "application/json", ...(init.headers || {}) },
    });

  before(async () => {
    fakeApis = await startFakeApis();
    const codexHome = join(workDir, "codex-home");
    await writeFakeCodexHome(codexHome);
    keyed = await startServer({
      OPENAI_API_KEY: "test-openai-key",
      ANTHROPIC_API_KEY: "test-anthropic-key",
      APP_GOOD_WORDS_OPENAI_BASE_URL: `${fakeApis.url}/openai/`,
      APP_GOOD_WORDS_ANTHROPIC_BASE_URL: `${fakeApis.url}/anthropic`,
      CODEX_HOME: codexHome,
    });
  });

  after(() => {
    if (keyed) keyed.stop();
    if (fakeApis) fakeApis.stop();
  });

  it("모델 목록도 API 키가 있어야 준다", async () => {
    const response = await api("/api/ai-models?provider=ollama", { key: "" });

    assert.equal(response.status, 401);
  });

  it("모르는 공급자의 목록은 다른 곳 것으로 채우지 않고 400을 준다", async () => {
    const response = await api("/api/ai-models?provider=gemini");

    assert.equal(response.status, 400);
  });

  it("Ollama 목록은 받아 둔 글 모델을 최근 것부터 준다", async () => {
    const response = await api("/api/ai-models?provider=ollama");
    const body = await response.json();

    assert.equal(response.status, 200, JSON.stringify(body));
    assert.equal(body.provider, "ollama");
    // 임베딩 모델은 대화를 못 해서 빠진다. 기본으로 고르는 것과 같은 차례다.
    assert.deepEqual(
      body.models.map((model) => model.id),
      ["qwen3.6:27b", "llama3.2:3b"],
    );
    assert.equal(typeof body.fetchedAt, "number");
  });

  it("Claude CLI는 목록을 내줄 길이 없어 빈 목록을 준다", async () => {
    // 앱은 별칭(opus·sonnet·haiku)으로 고르고, 답한 모델은 답과 함께 받는다.
    const response = await api("/api/ai-models?provider=claude_cli");
    const body = await response.json();

    assert.equal(response.status, 200, JSON.stringify(body));
    assert.deepEqual(body.models, []);
  });

  it("Codex 목록은 CLI가 보여 주는 것만 그 차례로 주고 계정 칸은 싣지 않는다", async () => {
    const response = await askKeyed("/api/ai-models?provider=codex_cli");
    const raw = await response.text();
    const body = JSON.parse(raw);

    assert.equal(response.status, 200, raw);
    assert.deepEqual(body.models, [
      { id: "gpt-6.1-terra", label: "GPT-6.1 Terra", createdAt: 0 },
      { id: "gpt-6-luna", label: "GPT-6-Luna", createdAt: 0 },
      // 차례가 없는 것은 맨 뒤로 간다.
      { id: "no-priority", label: "no-priority", createdAt: 0 },
    ]);
    assert.ok(!raw.includes("example.com"), raw);
  });

  it("Codex 목록 파일이 없으면 어떻게 생기는지 알려 준다", async () => {
    const emptyHome = join(workDir, "codex-empty");
    await mkdir(emptyHome, { recursive: true });
    const server = await startServer({ CODEX_HOME: emptyHome });
    try {
      const response = await fetch(`${server.url}/api/ai-models?provider=codex_cli`, { headers: { "X-API-Key": apiKey } });
      const body = await response.json();

      assert.equal(response.status, 503, JSON.stringify(body));
      assert.ok(body.error.includes("models_cache.json"), body.error);
    } finally {
      server.stop();
    }
  });

  it("Claude 목록은 다음 쪽까지 다 받고 열쇠와 판을 실어 보낸다", async () => {
    fakeApis.seen.length = 0;
    const response = await askKeyed("/api/ai-models?provider=anthropic");
    const body = await response.json();

    assert.equal(response.status, 200, JSON.stringify(body));
    assert.deepEqual(
      body.models.map((model) => model.id),
      ["claude-fable-5-2", "claude-opus-5-5", "claude-sonnet-5-5", "claude-haiku-4-5-20251001"],
    );
    assert.equal(body.models[0].label, "Claude Fable 5.2");
    assert.equal(body.models[0].createdAt, Date.parse("2026-11-01T00:00:00Z"));

    const pages = fakeApis.seen.filter((request) => request.path === "/anthropic/v1/models");
    assert.equal(pages.length, 2);
    assert.equal(pages[0].query.limit, "1000");
    assert.equal(pages[1].query.after_id, "claude-opus-5-5");
    assert.equal(pages[0].headers["x-api-key"], "test-anthropic-key");
    assert.equal(pages[0].headers["anthropic-version"], "2023-06-01");
  });

  it("OpenAI 목록은 글 모델만 새로 나온 것부터 준다", async () => {
    const response = await askKeyed("/api/ai-models?provider=openai");
    const body = await response.json();

    assert.equal(response.status, 200, JSON.stringify(body));
    // 그림·임베딩·실시간 모델을 고르면 돌아보기가 "지원하지 않는 모델"로만 끝난다.
    assert.deepEqual(
      body.models.map((model) => model.id),
      ["gpt-6.1-terra", "gpt-6-luna", "o4-mini"],
    );
  });

  it("서버에 열쇠가 없으면 목록도 부르지 않고 어떤 열쇠인지 알려 준다", async () => {
    for (const [provider, envName] of [
      ["anthropic", "ANTHROPIC_API_KEY"],
      ["openai", "OPENAI_API_KEY"],
    ]) {
      const response = await api(`/api/ai-models?provider=${provider}`);
      const body = await response.json();

      assert.equal(response.status, 503, JSON.stringify(body));
      assert.ok(body.error.includes(envName), body.error);
    }
  });

  it("열쇠가 틀리면 공급자가 준 사유만 돌려준다", async () => {
    const server = await startServer({
      ANTHROPIC_API_KEY: "wrong-anthropic-key",
      APP_GOOD_WORDS_ANTHROPIC_BASE_URL: `${fakeApis.url}/anthropic`,
    });
    try {
      const response = await fetch(`${server.url}/api/ai-models?provider=anthropic`, { headers: { "X-API-Key": apiKey } });
      const body = await response.json();

      assert.equal(response.status, 502, JSON.stringify(body));
      assert.ok(body.error.includes("401") && body.error.includes("invalid x-api-key"), body.error);
      assert.ok(!body.error.includes("wrong-anthropic-key"), body.error);
    } finally {
      server.stop();
    }
  });

  it("Claude CLI에 별칭이나 기본으로 물으면 실제로 답한 모델을 돌려준다", async () => {
    const ask = async (model) => {
      const response = await api("/api/growth-feedback", {
        method: "POST",
        body: { system: "코치입니다", user: "기록입니다", provider: "claude_cli", model },
      });
      const body = await response.json();
      assert.equal(response.status, 200, JSON.stringify(body));
      return body.model;
    };

    // 곁일에 쓴 작은 모델이 아니라 글을 쓴 모델이다.
    assert.equal(await ask("sonnet"), "claude-sonnet-5-5");
    assert.equal(await ask("opus"), "claude-opus-5-5");
    assert.equal(await ask(""), "claude-sonnet-5-5");
    // 쓴 모델을 알려 주지 않는 CLI면 물은 이름을 그대로 돌려준다.
    assert.equal(await ask("no-usage"), "no-usage");
  });

  it("Codex CLI는 머리말에 찍은 모델을 돌려준다", async () => {
    const ask = async (model) => {
      const response = await api("/api/growth-feedback", {
        method: "POST",
        body: { system: "코치입니다", user: "기록입니다", provider: "codex_cli", model },
      });
      const body = await response.json();
      assert.equal(response.status, 200, JSON.stringify(body));
      return body.model;
    };

    assert.equal(await ask(""), "gpt-6.1-terra");
    assert.equal(await ask("gpt-6-luna"), "gpt-6-luna");
  });

  it("Ollama는 서버가 고른 모델을 돌려준다", async () => {
    const response = await api("/api/growth-feedback", {
      method: "POST",
      body: { system: "코치입니다", user: "기록입니다", provider: "ollama", model: "" },
    });
    const body = await response.json();

    assert.equal(response.status, 200, JSON.stringify(body));
    assert.equal(body.model, "qwen3.6:27b");
  });

  it("열쇠로 부른 Claude·OpenAI도 답에 실린 모델을 돌려준다", async () => {
    fakeApis.seen.length = 0;
    const claude = await askKeyed("/api/growth-feedback", {
      method: "POST",
      body: JSON.stringify({ system: "코치입니다", user: "기록입니다", provider: "anthropic", model: "claude-opus-5-5" }),
    });
    const claudeBody = await claude.json();

    assert.equal(claude.status, 200, JSON.stringify(claudeBody));
    assert.equal(claudeBody.model, "claude-opus-5-5");
    assert.equal(JSON.parse(claudeBody.text).system, "코치입니다");
    const sent = fakeApis.seen.find((request) => request.path === "/anthropic/v1/messages");
    assert.equal(sent.body.fallbacks, "default");
    assert.equal(sent.headers["anthropic-beta"], "server-side-fallback-2026-07-01");

    const openAi = await askKeyed("/api/growth-feedback", {
      method: "POST",
      body: JSON.stringify({ system: "코치입니다", user: "기록입니다", provider: "openai", model: "gpt-6-luna" }),
    });
    const openAiBody = await openAi.json();

    assert.equal(openAi.status, 200, JSON.stringify(openAiBody));
    assert.equal(openAiBody.model, "gpt-6-luna-2026-11-01");
  });

  it("생각 깊이는 Claude에 output_config.effort, OpenAI에 reasoning_effort로 싣고 기본이면 싣지 않는다", async () => {
    const sentBody = async (provider, model, effort) => {
      fakeApis.seen.length = 0;
      const response = await askKeyed("/api/growth-feedback", {
        method: "POST",
        body: JSON.stringify({ system: "코치입니다", user: "기록입니다", provider, model, ...(effort ? { effort } : {}) }),
      });
      assert.equal(response.status, 200, await response.text());
      return fakeApis.seen.find((request) => request.method === "POST").body;
    };
    assert.deepEqual((await sentBody("anthropic", "claude-opus-5-5", "max")).output_config, { effort: "max" });
    assert.equal((await sentBody("anthropic", "claude-opus-5-5")).output_config, undefined);
    assert.equal((await sentBody("openai", "gpt-6-luna", "xhigh")).reasoning_effort, "xhigh");
    assert.equal((await sentBody("openai", "gpt-6-luna")).reasoning_effort, undefined);
  });
});

describe("모델 이름 알아보기", () => {
  // 앱 설정 → AI의 "모델 정보 받아오기". 별칭·기본이 지금 어느 모델인지 서버가 알아 온다(사용자가 정함, 2026-11-25).
  const resolve = (body, key) => api("/api/ai-models/resolve", { method: "POST", body, key });

  it("API 키가 있어야 한다", async () => {
    const response = await resolve({ provider: "claude_cli", models: ["sonnet"] }, "");

    assert.equal(response.status, 401);
  });

  it("Claude CLI는 칸마다 짧게 물어 별칭과 기본을 실제 이름으로 바꾼다", async () => {
    const response = await resolve({ provider: "claude_cli", models: ["", "opus", "sonnet", "haiku", "sonnet"] });
    const body = await response.json();

    assert.equal(response.status, 200, JSON.stringify(body));
    assert.equal(body.provider, "claude_cli");
    assert.equal(typeof body.resolvedAt, "number");
    // 같은 것을 두 번 보내도 한 번만 묻는다. 곁일에 쓴 작은 모델이 아니라 답을 쓴 모델이다.
    assert.deepEqual(body.models, [
      { requested: "", model: "claude-sonnet-5-5", error: "" },
      { requested: "opus", model: "claude-opus-5-5", error: "" },
      { requested: "sonnet", model: "claude-sonnet-5-5", error: "" },
      { requested: "haiku", model: "claude-haiku-5-5", error: "" },
    ]);
  });

  it("알아내지 못한 칸은 사유를 싣고 나머지는 돌려준다", async () => {
    const response = await resolve({ provider: "claude_cli", models: ["sonnet", "broken-model", "no-usage"] });
    const body = await response.json();

    assert.equal(response.status, 200, JSON.stringify(body));
    const byName = Object.fromEntries(body.models.map((row) => [row.requested, row]));
    assert.equal(byName.sonnet.model, "claude-sonnet-5-5");
    assert.equal(byName["broken-model"].model, "");
    assert.ok(byName["broken-model"].error.includes("모델을 찾을 수 없습니다"), byName["broken-model"].error);
    // 답은 왔지만 어느 모델이 썼는지 알려 주지 않으면 물은 이름으로 메우지 않는다.
    assert.equal(byName["no-usage"].model, "");
    assert.ok(byName["no-usage"].error.includes("알려 주지 않았습니다"), byName["no-usage"].error);
  });

  it("Codex CLI 기본은 머리말에 찍힌 모델로 알아낸다", async () => {
    const response = await resolve({ provider: "codex_cli", models: [""] });
    const body = await response.json();

    assert.equal(response.status, 200, JSON.stringify(body));
    assert.deepEqual(body.models, [{ requested: "", model: "gpt-6.1-terra", error: "" }]);
  });

  it("Ollama 기본은 묻지 않고 서버가 고를 모델을 알려 준다", async () => {
    const response = await resolve({ provider: "ollama", models: ["", "llama3.2:3b"] });
    const body = await response.json();

    assert.equal(response.status, 200, JSON.stringify(body));
    assert.deepEqual(body.models, [
      { requested: "", model: "qwen3.6:27b", error: "" },
      { requested: "llama3.2:3b", model: "llama3.2:3b", error: "" },
    ]);
  });

  it("열쇠로 부르는 곳, 모르는 공급자, 잘못된 목록은 400이다", async () => {
    for (const body of [
      { provider: "anthropic", models: [""] },
      { provider: "gemini", models: [""] },
      { provider: "claude_cli", models: [] },
      { provider: "claude_cli" },
      { provider: "claude_cli", models: "sonnet" },
      { provider: "claude_cli", models: ["a", "b", "c", "d", "e", "f", "g"] },
      { provider: "claude_cli", models: ["sonnet; rm -rf /"] },
      { provider: "claude_cli", models: [42] },
    ]) {
      const response = await resolve(body);
      const payload = await response.json();

      assert.equal(response.status, 400, `${JSON.stringify(body)} → ${JSON.stringify(payload)}`);
      assert.ok(payload.error, JSON.stringify(payload));
    }
  });
});

describe("임시저장소와 메모", () => {
  it("분류할 때 원문과 식별자가 유지된다", async () => {
    const created = await (await api("/api/content", {
      method: "POST",
      body: { type: "INBOX", title: "수집한 용어", body: "첫 줄\n둘째 줄", sourceUrl: "https://example.com/inbox", tags: ["참고"] },
    })).json();
    assert.equal(created.type, "INBOX");
    const edited = await (await api(`/api/content/${created.id}`, {
      method: "PUT", body: { ...created, type: "MEMO" },
    })).json();
    assert.equal(edited.type, "MEMO");
    assert.equal(edited.syncId, created.syncId);
    assert.equal(edited.body, created.body);
    assert.equal(edited.sourceUrl, created.sourceUrl);
    assert.deepEqual(edited.tags, created.tags);
    const confirmed = await (await api(`/api/content/${created.id}/toggle-confirm`, { method: "POST" })).json();
    assert.equal(confirmed.confirmed, false);
    const stored = await (await api("/api/snapshot")).json();
    assert.equal(stored.items.find(item => item.syncId === created.syncId).type, "MEMO");
    assert.equal(stored.items.find(item => item.syncId === created.syncId).showCount, 0);
  });

  it("스냅샷을 교체해도 개인 기록 종류를 글귀로 바꾸지 않는다", async () => {
    const items = ["INBOX", "MEMO", "CONCEPT"].map((type, index) => ({
      id: index + 1, syncId: `collection-${type}`, type, title: type, body: `원문 ${index}`,
    }));
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ schemaVersion: 20, items }) });
    const stored = await (await api("/api/snapshot")).json();
    // 올린 것이 옛 형식이라도 돌려주는 것은 서버의 형식이다.
    assert.equal(stored.schemaVersion, 32);
    assert.deepEqual(new Set(stored.items.map(item => item.type)), new Set(["INBOX", "MEMO", "CONCEPT"]));
  });

  it("개념은 원문과 AI 설명 메모를 함께 동기화하고 읽음으로 세지 않는다", async () => {
    const concept = await (await api("/api/content", {
      method: "POST",
      body: { type: "CONCEPT", title: "인지 부하", body: "원래 저장한 문장", sourceUrl: "https://example.com/context" },
    })).json();
    const memo = await (await api(`/api/content/${concept.id}/memos`, {
      method: "POST", body: { body: "AI 설명\n한꺼번에 처리해야 하는 정보의 양입니다." },
    })).json();
    const confirmed = await (await api(`/api/content/${concept.id}/toggle-confirm`, { method: "POST" })).json();
    const stored = await (await api("/api/snapshot")).json();

    assert.equal(concept.type, "CONCEPT");
    assert.equal(stored.items.find(item => item.syncId === concept.syncId).body, "원래 저장한 문장");
    assert.equal(stored.contentMemos.find(item => item.syncId === memo.syncId).contentItemSyncId, concept.syncId);
    assert.equal(confirmed.confirmed, false);
  });
});

describe("금지(NOT_TO_DO)", () => {
  it("제목만 저장하고 메모를 수정해도 같은 기록으로 남는다", async () => {
    const response = await api("/api/content", {
      method: "POST", body: { type: "NOT_TO_DO", title: "잠들기 전 숏폼 오래 보기" },
    });
    assert.equal(response.status, 201);
    const created = await response.json();
    assert.equal(created.type, "NOT_TO_DO");
    assert.equal(created.body, "");
    const edited = await (await api(`/api/content/${created.id}`, {
      method: "PUT", body: { body: "휴대폰은 책상에 두기\n잠을 먼저 챙기기" },
    })).json();
    assert.equal(edited.syncId, created.syncId);
    assert.equal(edited.type, "NOT_TO_DO");
    assert.equal(edited.title, created.title);
    assert.equal(edited.body, "휴대폰은 책상에 두기\n잠을 먼저 챙기기");
    const confirmed = await (await api(`/api/content/${created.id}/toggle-confirm`, { method: "POST" })).json();
    assert.equal(confirmed.confirmed, false);
    const stored = await (await api("/api/snapshot")).json();
    assert.equal(stored.items.find(item => item.id === created.id).showCount, 0);
    assert.equal(stored.exposureEvents.filter(event => event.contentItemSyncId === created.syncId).length, 0);
  });

  it("빈 제목은 저장하지 않는다", async () => {
    const response = await api("/api/content", {
      method: "POST", body: { type: "NOT_TO_DO", title: "   ", body: "제목 없는 메모" },
    });
    assert.equal(response.status, 400);
  });

  it("백업 교체와 병합에 종류를 보존하고 삭제한 기준을 되살리지 않는다", async () => {
    const rule = { id: 1, syncId: "not-to-do-sync", type: "NOT_TO_DO", title: "충동 구매", body: "하루 기다리기", updatedAt: 100 };
    const quote = { ...rule, id: 2, syncId: "same-text-quote", type: "QUOTE" };
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ items: [rule, quote] }) });
    const backup = await (await api("/api/snapshot")).json();
    assert.equal(backup.items.length, 2);
    assert.equal(backup.items.find(item => item.syncId === rule.syncId).type, "NOT_TO_DO");
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [{ ...rule, body: "일주일 기다리기", updatedAt: 200 }] }) });
    const merged = await (await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [rule] }) })).json();
    const saved = merged.items.find(item => item.syncId === rule.syncId);
    assert.equal(saved.body, "일주일 기다리기");
    await api(`/api/content/${saved.id}`, { method: "DELETE" });
    const deleted = await (await api("/api/sync", { method: "POST", body: backup })).json();
    assert.ok(deleted.items.every(item => item.syncId !== rule.syncId));
    assert.ok(deleted.deletions.some(entry => entry.syncId === rule.syncId && entry.entityType === "CONTENT_ITEM"));
    assert.ok(deleted.items.some(item => item.syncId === quote.syncId));
  });
});

describe("번뜩인 아이디어", () => {
  it("아이디어 종류가 그대로 남는다", async () => {
    // 서버가 모르는 종류로 보면 글귀로 바꿔 버려, 보관함에서 아이디어만 골라 볼 수 없게 된다.
    const created = await (
      await api("/api/content", {
        method: "POST",
        body: { type: "IDEA", title: "자기 전 5분 회고", body: "하루를 닫는 말 한 줄" },
      })
    ).json();

    assert.equal(created.type, "IDEA");

    const stored = await (await api("/api/snapshot")).json();
    assert.equal(stored.items.find((item) => item.id === created.id).type, "IDEA");
  });

  it("모르는 종류는 여전히 글귀로 읽는다", async () => {
    const created = await (
      await api("/api/content", { method: "POST", body: { type: "NOTE", title: "무엇", body: "내용" } })
    ).json();

    assert.equal(created.type, "QUOTE");
  });
});

describe("오늘 기분", () => {
  function moodLog(overrides = {}) {
    return {
      id: 1,
      syncId: "mood-1",
      updatedAt: 1_000,
      entryDate: "2026-08-26",
      mood: "TIRED",
      createdAt: 1_000,
      ...overrides,
    };
  }

  it("찍어 둔 기분이 스냅샷에 그대로 남는다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ moodLogs: [moodLog()] }) });

    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.moodLogs.length, 1);
    assert.equal(stored.moodLogs[0].entryDate, "2026-08-26");
    assert.equal(stored.moodLogs[0].mood, "TIRED");
    assert.equal(stored.moodLogCount, 1);
  });

  it("업로드가 기분만 남겨 두지 않는다", async () => {
    // replaceSnapshot을 빠뜨리면 그 종류만 서버에 남아, 사용자가 지운 기분이 다음 병합에 되살아난다.
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ moodLogs: [moodLog()] }) });
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ moodLogs: [] }) });

    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.moodLogs.length, 0);
  });

  it("날짜나 기분이 없으면 받아 두지 않는다", async () => {
    // 어느 날의 무엇인지 알 수 없어 그래프에 놓을 수 없다.
    await api("/api/snapshot", {
      method: "PUT",
      body: emptySnapshot({
        moodLogs: [moodLog({ entryDate: "" }), moodLog({ id: 2, syncId: "mood-2", mood: "" })],
      }),
    });

    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.moodLogs.length, 0);
  });

  it("같은 날 두 기기에서 찍은 기분을 모두 남긴다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ moodLogs: [moodLog()] }) });

    await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({
        moodLogs: [moodLog({ id: 9, syncId: "mood-2", updatedAt: 2_000, createdAt: 2_000, mood: "GOOD" })],
      }),
    });
    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.moodLogs.length, 2);
    assert.deepEqual(new Set(stored.moodLogs.map(log => log.mood)), new Set(["GOOD", "TIRED"]));
    assert.ok(!stored.deletions.some((entry) => entry.entityType === "MOOD_LOG"));
  });

  it("기분·생성·수정 시각이 하나라도 다르면 같은 날에도 합치지 않는다", async () => {
    // 앱 SyncDeduplicatorTest와 같은 경계입니다. 밀리초를 분으로 뭉개지 않습니다.
    const logs = [
      moodLog(),
      moodLog({ syncId: "different-mood", mood: "GOOD" }),
      moodLog({ syncId: "later", createdAt: 1_001, updatedAt: 1_001 }),
      moodLog({ syncId: "old-edit", updatedAt: 2_000 }),
      moodLog({ syncId: "different-created", createdAt: 999 }),
    ];
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ moodLogs: logs }) });
    const first = await (await api("/api/sync", { method: "POST", body: emptySnapshot({ moodLogs: logs.toReversed() }) })).json();
    assert.equal(first.moodLogs.length, logs.length);
    assert.ok(!first.deletions.some(entry => entry.entityType === "MOOD_LOG"));

    const again = await (await api(`/api/sync?since=${first.rev}`, {
      method: "POST", body: emptySnapshot({ moodLogs: logs }),
    })).json();
    assert.equal(again.rev, first.rev, "같은 기록으로 계속 리비전을 만들면 안 됩니다.");
    assert.equal(again.moodLogs.length, 0);
  });

  it("완전히 같은 기분 사본만 합치고 순서와 무관하게 같은 승자·삭제 표식을 만든다", async () => {
    const a = moodLog({ syncId: "a" });
    const z = moodLog({ id: 99, syncId: "z" });
    for (const logs of [[a, z], [z, a]]) {
      await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ moodLogs: logs }) });
      // 교체는 사본을 그대로 담습니다. 같은 내용 합치기는 실제 병합 경로에서만 일어납니다.
      const response = await api("/api/sync", { method: "POST", body: emptySnapshot() });
      assert.equal(response.status, 200);
      const stored = await response.json();
      assert.deepEqual(stored.moodLogs.map(log => log.syncId), ["z"]);
      assert.ok(stored.deletions.some(entry => entry.syncId === "a" && entry.entityType === "MOOD_LOG"));
      const merged = await (await api("/api/sync", { method: "POST", body: emptySnapshot({ moodLogs: logs }) })).json();
      assert.deepEqual(merged.moodLogs.map(log => log.syncId), ["z"]);
    }
  });

  it("흐름의 한 기록만 지우면 부분 응답에 그 표식만 오고 옛 사본도 되살아나지 않는다", async () => {
    const firstLog = moodLog();
    const lastLog = moodLog({ syncId: "last", createdAt: 2_000, updatedAt: 2_000, mood: "GOOD" });
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ moodLogs: [firstLog, lastLog] }) });
    const first = await (await api("/api/snapshot")).json();
    const delta = await (await api(`/api/sync?since=${first.rev}`, {
      method: "POST",
      body: emptySnapshot({ deletions: [{ syncId: firstLog.syncId, entityType: "MOOD_LOG", deletedAt: Date.now() }] }),
    })).json();
    assert.equal(delta.partial, true);
    assert.equal(delta.moodLogs.length, 0);
    assert.deepEqual(delta.deletions.map(entry => entry.syncId), [firstLog.syncId]);
    const merged = await (await api("/api/sync", {
      method: "POST", body: emptySnapshot({ moodLogs: [firstLog, lastLog] }),
    })).json();
    assert.deepEqual(merged.moodLogs.map(log => log.syncId), ["last"]);
  });

  it("할 일의 반복을 모르는 옛 앱과 구별할 형식 30을 알린다", async () => {
    // 24는 날짜로 기분을 합치는 옛 앱과, 25는 걸음 수·걷기를 버리는 옛 앱과, 26은 목표에 들인 시간을 버리는 옛 앱과,
    // 27은 행복한 순간·좋아하는 것을 글귀로 바꿔 읽고 이은 줄을 버리는 옛 앱과, 28은 할 일의 사진을 버린 채 고쳐 올리는
    // 옛 앱과, 29는 루틴의 요일·시각을 버린 채 고쳐 올리는 옛 앱과, 30은 할 일의 반복을 버린 채 고쳐 올리는 옛 앱과
    // 가르려고 올렸습니다.
    const health = await (await api("/api/health")).json();
    assert.equal(health.schemaVersion, 32);
  });

  it("다른 날 기분은 합치지 않는다", async () => {
    await api("/api/snapshot", {
      method: "PUT",
      body: emptySnapshot({
        moodLogs: [moodLog(), moodLog({ id: 2, syncId: "mood-2", entryDate: "2026-08-25", mood: "GOOD" })],
      }),
    });
    const response = await api("/api/sync", { method: "POST", body: emptySnapshot() });
    assert.equal(response.status, 200);

    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.moodLogs.length, 2);
  });
});

describe("독서 기록", () => {
  function readingLog(overrides = {}) {
    return {
      id: 1,
      syncId: "reading-1",
      updatedAt: 1_000,
      bookId: 1,
      bookSyncId: "book-1",
      bookTitle: "아주 작은 습관의 힘",
      readDate: "2026-09-23",
      startPage: 10,
      endPage: 42,
      createdAt: 1_000,
      ...overrides,
    };
  }

  it("날짜별 독서 기록이 스냅샷에 그대로 남는다", async () => {
    // 여기서 버리면 앱의 독서 걸음이 올릴 때마다 사라져, 연속 날수가 기기마다 달라진다.
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ bookReadingLogs: [readingLog()] }) });

    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.bookReadingLogs.length, 1);
    assert.equal(stored.bookReadingLogs[0].readDate, "2026-09-23");
    assert.equal(stored.bookReadingLogs[0].endPage, 42);
    assert.equal(stored.bookReadingLogCount, 1);
  });

  it("날짜가 없는 기록은 버린다", async () => {
    // 어느 날 읽은 것인지 모르면 걸음에도 그래프에도 놓을 수 없다.
    await api("/api/snapshot", {
      method: "PUT",
      body: emptySnapshot({ bookReadingLogs: [readingLog({ readDate: "" })] }),
    });

    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.bookReadingLogs.length, 0);
  });

  it("두 기기가 같은 날 같은 책을 적으면 한 줄로 합치고 사라진 쪽에 표식을 남긴다", async () => {
    // 쪽수까지 견주면 둘 다 남아 그날 읽은 쪽수가 겹쳐 세진다.
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          bookReadingLogs: [
            readingLog({ id: 1, syncId: "reading-a", updatedAt: 1_000, endPage: 42 }),
            readingLog({ id: 2, syncId: "reading-b", updatedAt: 2_000, endPage: 77 }),
          ],
        }),
      })
    ).json();

    assert.equal(merged.bookReadingLogs.length, 1);
    assert.equal(merged.bookReadingLogs[0].syncId, "reading-b");
    assert.equal(merged.bookReadingLogs[0].endPage, 77);
    // 바뀐 것만 받는 기기도 사라진 사실을 들어야 한다.
    assert.ok(merged.deletions.some((entry) => entry.entityType === "BOOK_READING_LOG"));
  });

  it("다른 날이거나 다른 책이면 합치지 않는다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          bookReadingLogs: [
            readingLog({ id: 1, syncId: "reading-a" }),
            readingLog({ id: 2, syncId: "reading-b", readDate: "2026-09-24" }),
            readingLog({ id: 3, syncId: "reading-c", bookSyncId: "book-2" }),
          ],
        }),
      })
    ).json();

    assert.equal(merged.bookReadingLogs.length, 3);
  });

  it("웹에서 읽은 쪽을 올리면 그날 읽은 것으로 남는다", async () => {
    // 앱과 웹이 같은 날을 세야 독서 걸음이 기기마다 달라지지 않는다.
    const book = await (await api("/api/books", { method: "POST", body: { title: "읽는 중인 책", currentPage: 10 } })).json();
    await api(`/api/books/${book.id}`, { method: "PUT", body: { ...book, currentPage: 55 } });

    const stored = await (await api("/api/snapshot")).json();
    const logs = stored.bookReadingLogs.filter((log) => log.bookSyncId === book.syncId);

    assert.equal(logs.length, 1);
    assert.equal(logs[0].endPage, 55);
    // 하루에 책 하나당 한 줄이다. 한 번 더 올려도 줄이 늘지 않고 마지막 쪽만 오른다.
    await api(`/api/books/${book.id}`, { method: "PUT", body: { ...book, currentPage: 80 } });
    const again = await (await api("/api/snapshot")).json();
    const sameDay = again.bookReadingLogs.filter((log) => log.bookSyncId === book.syncId);
    assert.equal(sameDay.length, 1);
    assert.equal(sameDay[0].endPage, 80);
  });

  it("제목만 고친 날은 읽은 날로 세지 않는다", async () => {
    const book = await (await api("/api/books", { method: "POST", body: { title: "안 읽은 책", currentPage: 0 } })).json();
    await api(`/api/books/${book.id}`, { method: "PUT", body: { ...book, title: "이름만 고친 책" } });

    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.bookReadingLogs.filter((log) => log.bookSyncId === book.syncId).length, 0);
  });

  describe("다 읽음으로 남기는 독서", () => {
    function localDate() {
      const now = new Date();
      return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}`;
    }

    async function storedBook(overrides = {}, logs = []) {
      // 예전에 담아 둔 책입니다. POST의 기존 '새 책에 읽은 쪽 입력' 규칙과 완료 전환을 구별합니다.
      const book = {
        id: 1, syncId: "finish-book", title: "다 읽을 책", status: "READING",
        totalPages: 200, currentPage: 50, createdAt: 1_000, updatedAt: 1_000,
        ...overrides,
      };
      const response = await api("/api/snapshot", {
        method: "PUT", body: emptySnapshot({ books: [book], bookReadingLogs: logs }),
      });
      assert.equal(response.status, 200);
      return (await (await api("/api/snapshot")).json()).books[0];
    }

    async function changeStatus(book, status) {
      // 웹의 다 읽음 단추가 보내는 요청과 같습니다. 진도는 함께 보내지 않습니다.
      const response = await api(`/api/books/${book.id}`, { method: "PUT", body: { status } });
      assert.equal(response.status, 200);
      return response.json();
    }

    async function logsFor(book) {
      const snapshot = await (await api("/api/snapshot")).json();
      return snapshot.bookReadingLogs.filter((log) => log.bookSyncId === book.syncId);
    }

    it("웹에서 다 읽음만 눌러도 오늘 기록과 남은 쪽수가 남는다", async () => {
      const book = await storedBook();
      const before = localDate();
      const finished = await changeStatus(book, "FINISHED");
      const logs = await logsFor(book);
      assert.equal(finished.currentPage, 200);
      assert.equal(logs.length, 1);
      assert.ok([before, localDate()].includes(logs[0].readDate));
      assert.equal(logs[0].bookSyncId, book.syncId);
      assert.equal(logs[0].bookTitle, book.title);
      assert.equal(logs[0].startPage, 50);
      assert.equal(logs[0].endPage, 200);
      assert.equal(logs[0].endPage - logs[0].startPage, 150);
    });

    it("이미 마지막 쪽인 책도 다 읽음으로 바꾸면 0쪽인 읽은 날이 남는다", async () => {
      const book = await storedBook({ currentPage: 200 });
      await changeStatus(book, "FINISHED");
      const logs = await logsFor(book);
      assert.equal(logs.length, 1);
      assert.equal(logs[0].readDate, localDate());
      assert.equal(logs[0].startPage, 200);
      assert.equal(logs[0].endPage, 200);
    });

    it("전체 쪽을 모르면 현재 쪽을 지키고 읽은 날만 남긴다", async () => {
      for (const currentPage of [0, 50]) {
        const book = await storedBook({ totalPages: 0, currentPage });
        const finished = await changeStatus(book, "FINISHED");
        const logs = await logsFor(book);
        assert.equal(finished.currentPage, currentPage);
        assert.equal(logs.length, 1);
        assert.equal(logs[0].readDate, localDate());
        assert.equal(logs[0].startPage, currentPage);
        assert.equal(logs[0].endPage, currentPage);
      }
    });

    it("다시 읽는 중은 있는 기록을 고치거나 지우지 않고 없는 기록도 만들지 않는다", async () => {
      const book = await storedBook();
      await changeStatus(book, "FINISHED");
      const before = await logsFor(book);
      const reopened = await changeStatus(book, "READING");
      assert.equal(reopened.status, "READING");
      assert.equal(reopened.finishedAt, null);
      assert.equal(reopened.currentPage, 200);
      assert.deepEqual(await logsFor(book), before);

      // 다른 날이나 예전 판에서 완료한 책에 오늘 기록이 없어도 새로 만들지 않습니다.
      const old = await storedBook({ status: "FINISHED", currentPage: 200, finishedAt: 1_000 });
      await changeStatus(old, "READING");
      assert.deepEqual(await logsFor(old), []);
    });

    it("같은 날 두 번 다 읽어도 한 줄이고 진도를 남길 때의 첫 쪽을 지킨다", async () => {
      const book = await storedBook();
      const progress = await api(`/api/books/${book.id}`, { method: "PUT", body: { currentPage: 100 } });
      assert.equal(progress.status, 200);
      const [first] = await logsFor(book);
      await changeStatus(book, "FINISHED");
      await changeStatus(book, "READING");
      await changeStatus(book, "FINISHED");
      const logs = await logsFor(book);
      assert.equal(logs.length, 1);
      assert.equal(logs[0].syncId, first.syncId);
      assert.equal(logs[0].createdAt, first.createdAt);
      assert.equal(logs[0].startPage, 50);
      assert.equal(logs[0].endPage, 200);
      assert.equal(logs[0].endPage - logs[0].startPage, 150);
      // 이미 완료인 채 같은 요청을 보내거나 제목만 고쳐도 새 독서는 아닙니다.
      await changeStatus(book, "FINISHED");
      await api(`/api/books/${book.id}`, { method: "PUT", body: { title: "제목만 고침" } });
      assert.deepEqual(await logsFor(book), logs);
    });

    it("처음부터 다 읽은 새 책은 쪽 진도 없이 오늘 읽은 날을 만들지 않는다", async () => {
      await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
      const response = await api("/api/books", {
        method: "POST", body: { title: "예전에 읽은 책", status: "FINISHED" },
      });
      assert.equal(response.status, 201);
      const book = await response.json();
      assert.equal(book.status, "FINISHED");
      assert.deepEqual(await logsFor(book), []);
    });

    it("글귀를 뽑아도 다듬은 진도가 그대로면 읽은 날을 만들지 않는다", async () => {
      const book = await storedBook({ totalPages: 100, currentPage: 100 });
      for (const page of [0, 30, 100, 999]) {
        const response = await api(`/api/books/${book.id}/quotes`, {
          method: "POST", body: { body: `다시 뽑은 문장 ${page}`, page },
        });
        assert.equal(response.status, 201);
      }
      assert.deepEqual(await logsFor(book), []);
    });
  });
});

describe("원칙", () => {
  it("원칙을 저장하고 스냅샷에 그대로 둔다", async () => {
    const created = await (
      await api("/api/content", {
        method: "POST",
        body: { type: "PRINCIPLE", title: "화가 난 채로 답하지 않는다", body: "하루 자고 나서 다시 읽기" },
      })
    ).json();

    assert.equal(created.type, "PRINCIPLE");

    const stored = await (await api("/api/snapshot")).json();
    const principle = stored.items.find((item) => item.syncId === created.syncId);
    // 서버가 모르는 종류로 보면 글귀로 바꿔 버려, 원칙 탭에서 사라진다.
    assert.equal(principle.type, "PRINCIPLE");
    assert.equal(principle.body, "하루 자고 나서 다시 읽기");
  });

  it("제목이 없으면 거절한다", async () => {
    const response = await api("/api/content", { method: "POST", body: { type: "PRINCIPLE", title: "   " } });

    assert.equal(response.status, 400);
    assert.match((await response.json()).error, /원칙/);
  });

  it("본문이 없어도 저장된다", async () => {
    // 기준은 한 줄이면 충분하다. 글귀처럼 본문을 요구하면 적을 수 없다.
    const response = await api("/api/content", { method: "POST", body: { type: "PRINCIPLE", title: "먼저 듣는다" } });

    assert.equal(response.status, 201);
  });

  it("읽음으로 세지 않는다", async () => {
    const created = await (
      await api("/api/content", { method: "POST", body: { type: "PRINCIPLE", title: "몸이 힘들면 하루 쉰다" } })
    ).json();

    await api(`/api/content/${created.id}/toggle-confirm`, { method: "POST" });

    const stored = await (await api("/api/snapshot")).json();
    // 내가 정한 기준을 읽음으로 세면 "오늘 읽은 글귀"가 저절로 늘어난다.
    assert.equal(stored.exposureEvents.filter((event) => event.contentItemId === created.id).length, 0);
  });
});

describe("목표", () => {
  async function resetServer() {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ deletions: [] }) });
  }

  function goal(overrides = {}) {
    return {
      id: 1,
      syncId: "goal-1",
      updatedAt: 1000,
      type: "GOAL",
      title: "하프 마라톤 완주",
      body: "",
      linkedRoutineSyncIds: [],
      createdAt: 1000,
      ...overrides,
    };
  }

  function routine(syncId, updatedAt) {
    return {
      id: 0,
      syncId,
      updatedAt,
      title: "아침 달리기",
      note: "",
      category: "",
      orderIndex: 0,
      sourceContentSyncId: "",
      reminderEnabled: true,
      createdAt: updatedAt,
    };
  }

  it("이상향·목표·롤모델을 제 종류로 두고, 이어 둔 루틴을 병합해도 지킨다", async () => {
    await resetServer();
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          items: [
            goal({ linkedRoutineSyncIds: ["routine-a", "routine-a", "routine-b"] }),
            goal({ id: 2, syncId: "vision-1", type: "VISION", title: "아침을 지배하는 사람" }),
            goal({ id: 3, syncId: "model-1", type: "ROLE_MODEL", title: "James Clear" }),
          ],
        }),
      })
    ).json();
    const bySyncId = Object.fromEntries(merged.items.map((item) => [item.syncId, item]));

    // 서버가 모르는 종류로 보면 글귀로 바꿔 버려, 목표 탭에서 사라지고 알림에 "오늘의 글귀"로 뜬다.
    assert.equal(bySyncId["goal-1"].type, "GOAL");
    assert.equal(bySyncId["vision-1"].type, "VISION");
    assert.equal(bySyncId["model-1"].type, "ROLE_MODEL");
    assert.deepEqual(bySyncId["goal-1"].linkedRoutineSyncIds, ["routine-a", "routine-b"]);

    const stored = await (await api("/api/snapshot")).json();
    assert.deepEqual(stored.items.find((item) => item.syncId === "goal-1").linkedRoutineSyncIds, ["routine-a", "routine-b"]);
  });

  it("같은 루틴 둘이 하나로 합쳐지면 목표가 남은 루틴을 가리킨다", async () => {
    await resetServer();
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          items: [goal({ linkedRoutineSyncIds: ["r-old", "r-new"] })],
          routines: [routine("r-new", 2000), routine("r-old", 1000)],
        }),
      })
    ).json();

    // 앱 SyncDeduplicator와 같은 규칙이어야 두 기기가 서로를 고치지 않는다.
    assert.deepEqual(merged.items.find((item) => item.syncId === "goal-1").linkedRoutineSyncIds, ["r-new"]);
  });

  function timeLog(overrides = {}) {
    return {
      id: 1,
      syncId: "time-1",
      updatedAt: 3_000,
      goalSyncId: "goal-1",
      minutes: 90,
      note: "5km 템포런",
      loggedAt: 1_762_508_400_000,
      createdAt: 3_000,
      ...overrides,
    };
  }

  it("목표에 들인 시간이 스냅샷에 남고, 어느 목표의 것인지 모르거나 시간이 없는 것은 버린다", async () => {
    await api("/api/snapshot", {
      method: "PUT",
      body: emptySnapshot({
        items: [goal()],
        goalTimeLogs: [
          timeLog(),
          timeLog({ syncId: "no-goal", goalSyncId: "" }),
          timeLog({ syncId: "zero", minutes: 0 }),
          timeLog({ syncId: "too-long", minutes: 24 * 60 + 1 }),
        ],
      }),
    });

    const stored = await (await api("/api/snapshot")).json();

    assert.deepEqual(stored.goalTimeLogs.map((log) => log.syncId), ["time-1"]);
    assert.equal(stored.goalTimeLogCount, 1);
    assert.equal(stored.goalTimeLogs[0].minutes, 90);
    assert.equal(stored.goalTimeLogs[0].note, "5km 템포런");
  });

  it("병합하면 붙을 목표가 없는 시간은 버린다", async () => {
    // 글귀 메모와 같습니다. 목표 안에서만 보이는 것이라 남겨도 그릴 곳이 없습니다.
    await resetServer();
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({ items: [goal()], goalTimeLogs: [timeLog(), timeLog({ syncId: "orphan", goalSyncId: "goal-gone" })] }),
      })
    ).json();

    assert.deepEqual(merged.goalTimeLogs.map((log) => log.syncId), ["time-1"]);
  });

  it("같은 시간을 다른 syncId로 두 번 올려도 한 번만 세고 사라진 쪽에 표식을 남긴다", async () => {
    await resetServer();
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          items: [goal()],
          goalTimeLogs: [timeLog({ syncId: "time-a", updatedAt: 3_000 }), timeLog({ syncId: "time-b", updatedAt: 4_000 })],
        }),
      })
    ).json();

    // 두 번 세면 들인 시간이 부풀어 보인다. 앱 SyncDeduplicator와 같은 규칙이어야 한다.
    assert.deepEqual(merged.goalTimeLogs.map((log) => log.syncId), ["time-b"]);
    assert.ok(merged.deletions.some((entry) => entry.syncId === "time-a" && entry.entityType === "GOAL_TIME_LOG"));
  });

  it("같은 목표 둘이 하나로 합쳐지면 들인 시간이 남은 목표로 옮겨 간다", async () => {
    await resetServer();
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          items: [goal({ syncId: "goal-old", updatedAt: 1_000 }), goal({ id: 2, syncId: "goal-new", updatedAt: 2_000 })],
          goalTimeLogs: [timeLog({ goalSyncId: "goal-old" })],
        }),
      })
    ).json();

    assert.deepEqual(merged.items.filter((item) => item.type === "GOAL").map((item) => item.syncId), ["goal-new"]);
    assert.equal(merged.goalTimeLogs[0].goalSyncId, "goal-new");
  });

  it("웹에서 목표를 지우면 들인 시간도 표식과 함께 지운다", async () => {
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [goal()], goalTimeLogs: [timeLog()] }) });
    const existing = (await (await api("/api/snapshot")).json()).items.find((item) => item.syncId === "goal-1");

    await api(`/api/content/${existing.id}`, { method: "DELETE" });
    const stored = await (await api("/api/snapshot")).json();

    // 표식이 없으면 기기가 다음 병합에 시간을 다시 올려 주인 없는 기록으로 떠돈다.
    assert.equal(stored.goalTimeLogs.length, 0);
    assert.ok(stored.deletions.some((entry) => entry.syncId === "time-1" && entry.entityType === "GOAL_TIME_LOG"));
  });

  it("웹에서는 제목만 있으면 적히고, 고쳐도 이어 둔 루틴은 남는다", async () => {
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [goal({ linkedRoutineSyncIds: ["r-1"] })] }) });
    const stored = await (await api("/api/snapshot")).json();
    const existing = stored.items.find((item) => item.syncId === "goal-1");

    const edited = await (
      await api(`/api/content/${existing.id}`, { method: "PUT", body: { type: "GOAL", title: "풀 마라톤", body: "" } })
    ).json();
    assert.equal(edited.title, "풀 마라톤");
    // 편집 칸에 없는 것을 비우면, 웹에서 제목만 고쳐도 기기에서 이어 둔 루틴이 사라진다.
    assert.deepEqual(edited.linkedRoutineSyncIds, ["r-1"]);

    const created = await api("/api/content", { method: "POST", body: { type: "VISION", title: "끝까지 듣는 사람" } });
    assert.equal(created.status, 201);
    const empty = await api("/api/content", { method: "POST", body: { type: "ROLE_MODEL", title: "  " } });
    assert.equal(empty.status, 400);
  });
});

describe("독후감", () => {
  it("책에 적어 둔 독후감이 스냅샷에 남는다", async () => {
    const book = await (
      await api("/api/books", { method: "POST", body: { title: "독후감 쓰는 책", currentPage: 10 } })
    ).json();
    const review = "첫 문단입니다.\n\n빈 줄을 사이에 둔 둘째 문단입니다.";

    await api(`/api/books/${book.id}`, { method: "PUT", body: { ...book, review } });

    const stored = await (await api("/api/snapshot")).json();
    // 가운데 빈 줄은 사용자가 문단을 나눈 자리다. 다듬으면 글의 모양이 달라진다.
    assert.equal(stored.books.find((one) => one.syncId === book.syncId).review, review);
  });

  it("독후감을 싣지 않은 수정은 써 둔 글을 지우지 않는다", async () => {
    // 앱의 책 수정 폼은 독후감을 싣지 않는다. 여기서 비우면 제목만 고쳐도 글이 사라진다.
    const book = await (
      await api("/api/books", { method: "POST", body: { title: "고칠 책", review: "읽고 남긴 글" } })
    ).json();

    await api(`/api/books/${book.id}`, { method: "PUT", body: { title: "고친 책" } });

    const stored = await (await api("/api/snapshot")).json();
    const saved = stored.books.find((one) => one.syncId === book.syncId);
    assert.equal(saved.title, "고친 책");
    assert.equal(saved.review, "읽고 남긴 글");
  });

  it("독후감이 달라도 같은 책은 하나로 합친다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          books: [
            { id: 1, syncId: "book-a", updatedAt: 1_000, title: "같은 책", author: "같은 저자", review: "먼저 쓴 글", createdAt: 1_000 },
            { id: 2, syncId: "book-b", updatedAt: 2_000, title: "같은 책", author: "같은 저자", review: "나중에 쓴 글", createdAt: 2_000 },
          ],
        }),
      })
    ).json();

    // 합치는 기준은 제목·저자다. 독후감까지 견주면 같은 책이 두 벌 남는다.
    assert.equal(merged.books.length, 1);
    assert.equal(merged.books[0].review, "나중에 쓴 글");
  });
});

describe("날짜 없는 할 일", () => {
  it("마감일을 비워 둔 할 일도 서버에 남는다", async () => {
    // 여기서 버리면 기기에서 만든 "언젠가" 할 일이 첫 업로드에 조용히 사라진다.
    await api("/api/snapshot", {
      method: "PUT",
      body: emptySnapshot({
        todos: [
          { id: 1, syncId: "todo-1", updatedAt: 10, title: "언젠가 배우기", note: "", dueDate: "", createdAt: 10 },
        ],
      }),
    });

    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.todos.length, 1);
    assert.equal(stored.todos[0].dueDate, "");
    assert.equal(stored.todos[0].title, "언젠가 배우기");
  });

  it("제목이 없으면 여전히 버린다", async () => {
    await api("/api/snapshot", {
      method: "PUT",
      body: emptySnapshot({
        todos: [{ id: 1, syncId: "todo-1", updatedAt: 10, title: "  ", dueDate: "2026-08-26", createdAt: 10 }],
      }),
    });

    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.todos.length, 0);
  });
});

describe("글귀 메모와 루틴 뽑기", () => {
  async function resetServer() {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
  }

  async function createQuote(title = "오늘의 기준", body = "행동은 감정을 기다리지 않는다.") {
    return (await api("/api/content", { method: "POST", body: { type: "QUOTE", title, body } })).json();
  }

  function quote(syncId, title, body, updatedAt = 1000) {
    return { syncId, updatedAt, type: "QUOTE", title, body, createdAt: updatedAt };
  }

  it("글귀에 메모를 달면 부모를 syncId로 가리킨다", async () => {
    await resetServer();
    const item = await createQuote();

    const response = await api(`/api/content/${item.id}/memos`, {
      method: "POST",
      body: { body: "세 번째 읽으니 다르게 들린다." },
    });
    const memo = await response.json();
    const stored = await (await api("/api/snapshot")).json();

    assert.equal(response.status, 201);
    assert.equal(memo.body, "세 번째 읽으니 다르게 들린다.");
    assert.equal(stored.contentMemos.length, 1);
    assert.equal(stored.contentMemos[0].contentItemId, item.id);
    assert.equal(stored.contentMemos[0].contentItemSyncId, item.syncId);
    // 루틴 메모와 달리 실천으로 세지 않는다. 여기 적는 것은 생각이다.
    assert.equal(stored.routineChecks.length, 0);
  });

  it("빈 메모는 저장하지 않는다", async () => {
    await resetServer();
    const item = await createQuote();

    const response = await api(`/api/content/${item.id}/memos`, { method: "POST", body: { body: "   " } });
    const stored = await (await api("/api/snapshot")).json();

    assert.equal(response.status, 400);
    assert.equal(stored.contentMemos.length, 0);
  });

  it("메모를 지우면 표식을 남겨 다음 병합에 되살아나지 않는다", async () => {
    await resetServer();
    const item = await createQuote();
    const memo = await (
      await api(`/api/content/${item.id}/memos`, { method: "POST", body: { body: "지울 메모" } })
    ).json();

    const deleted = await api(`/api/content-memos/${memo.id}`, { method: "DELETE" });
    const stored = await (await api("/api/snapshot")).json();

    assert.equal(deleted.status, 200);
    assert.equal(stored.contentMemos.length, 0);
    assert.ok(stored.deletions.some((entry) => entry.entityType === "CONTENT_MEMO"));

    // 옛 사본을 들고 있던 기기가 붙어도 되살아나면 안 된다.
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          contentMemos: [
            {
              id: 1,
              syncId: memo.syncId,
              updatedAt: memo.updatedAt,
              contentItemId: item.id,
              contentItemSyncId: item.syncId,
              contentTitle: item.title,
              body: "지울 메모",
              createdAt: memo.createdAt,
            },
          ],
        }),
      })
    ).json();

    assert.equal(merged.contentMemos.length, 0);
  });

  it("글귀를 지우면 달아 둔 메모도 표식과 함께 사라진다", async () => {
    await resetServer();
    const item = await createQuote();
    await api(`/api/content/${item.id}/memos`, { method: "POST", body: { body: "첫 메모" } });
    await api(`/api/content/${item.id}/memos`, { method: "POST", body: { body: "둘째 메모" } });

    await api(`/api/content/${item.id}`, { method: "DELETE" });
    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.contentMemos.length, 0, "주인 없는 메모가 남았습니다.");
    assert.equal(stored.deletions.filter((entry) => entry.entityType === "CONTENT_MEMO").length, 2);
  });

  it("업로드가 서버의 글귀 메모까지 갈아엎는다", async () => {
    // 여기서 빠뜨리면 그 종류만 서버에 남아, 사용자가 지운 메모가 다음 병합에 되살아난다.
    await resetServer();
    const item = await createQuote();
    await api(`/api/content/${item.id}/memos`, { method: "POST", body: { body: "지워질 메모" } });

    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });
    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.contentMemos.length, 0);
  });

  it("붙을 글귀가 없는 메모는 버린다", async () => {
    await resetServer();

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          contentMemos: [
            {
              id: 1,
              syncId: "떠도는-메모",
              updatedAt: 1000,
              contentItemId: 7,
              contentItemSyncId: "사라진-글귀",
              contentTitle: "제목",
              body: "메모",
              createdAt: 1000,
            },
          ],
        }),
      })
    ).json();

    assert.equal(merged.contentMemos.length, 0);
  });

  it("사라진 쪽을 가리키던 메모는 남은 글귀로 옮겨 붙는다", async () => {
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("server-1", "제목", "본문", 2000)] }) });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          items: [quote("app-1", "제목", "본문", 1000)],
          contentMemos: [
            {
              id: 1,
              syncId: "memo-1",
              updatedAt: 1000,
              contentItemId: 1,
              contentItemSyncId: "app-1",
              contentTitle: "제목",
              body: "메모",
              createdAt: 1000,
            },
          ],
        }),
      })
    ).json();

    const survivor = merged.items.find((entry) => entry.syncId === "server-1");
    assert.ok(survivor, "최근에 손댄 쪽이 남아야 합니다.");
    assert.equal(merged.contentMemos[0].contentItemSyncId, "server-1");
    assert.equal(merged.contentMemos[0].contentItemId, survivor.id);
  });

  it("글귀에서 루틴을 뽑으면 출처와 본문이 함께 남는다", async () => {
    await resetServer();
    const item = await createQuote();

    const response = await api(`/api/content/${item.id}/routines`, { method: "POST", body: {} });
    const routine = await response.json();

    assert.equal(response.status, 201);
    // 이름은 글귀에서 뽑고, 본문은 루틴 메모로 옮긴다. 앱의 extractRoutineFromContent와 같아야 한다.
    assert.equal(routine.title, "오늘의 기준");
    assert.equal(routine.note, "행동은 감정을 기다리지 않는다.");
    assert.equal(routine.category, "글귀에서");
    assert.equal(routine.sourceContentSyncId, item.syncId);
  });

  it("뽑을 때 이름을 직접 줄 수 있다", async () => {
    await resetServer();
    const item = await createQuote();

    const routine = await (
      await api(`/api/content/${item.id}/routines`, {
        method: "POST",
        body: { title: "아침에 한 가지 먼저 하기" },
      })
    ).json();

    assert.equal(routine.title, "아침에 한 가지 먼저 하기");
    assert.equal(routine.sourceContentSyncId, item.syncId);
  });

  it("뽑아낸 루틴은 하루의 맨 뒤에 붙는다", async () => {
    await resetServer();
    await api("/api/routines", { method: "POST", body: { title: "이미 밟고 있는 것" } });
    const item = await createQuote();

    await api(`/api/content/${item.id}/routines`, { method: "POST", body: {} });
    const listed = await (await api("/api/routines")).json();

    assert.deepEqual(listed.routines.map((routine) => routine.title), ["이미 밟고 있는 것", "오늘의 기준"]);
  });

  it("글귀를 지워도 뽑아낸 루틴은 남는다", async () => {
    // 밟기로 한 것은 그 글귀와 별개로 이미 내 것이다.
    await resetServer();
    const item = await createQuote();
    await api(`/api/content/${item.id}/routines`, { method: "POST", body: {} });

    await api(`/api/content/${item.id}`, { method: "DELETE" });
    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.items.length, 0);
    assert.equal(stored.routines.length, 1);
  });

  it("사라진 쪽을 가리키던 루틴의 출처도 남은 글귀로 옮겨 붙는다", async () => {
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [quote("server-1", "제목", "본문", 2000)] }) });

    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          items: [quote("app-1", "제목", "본문", 1000)],
          routines: [
            {
              id: 1,
              syncId: "routine-1",
              updatedAt: 1000,
              title: "물 마시기",
              note: "",
              category: "글귀에서",
              orderIndex: 0,
              sourceContentSyncId: "app-1",
              reminderEnabled: true,
              createdAt: 1000,
            },
          ],
        }),
      })
    ).json();

    assert.equal(merged.routines[0].sourceContentSyncId, "server-1");
  });

  it("직접 만든 루틴의 출처는 빈 채로 둔다", async () => {
    await resetServer();
    const routine = await (await api("/api/routines", { method: "POST", body: { title: "손으로 만든 것" } })).json();

    assert.equal(routine.sourceContentSyncId, "");
  });
});

describe("걷기", () => {
  // 시청에서 광화문 쪽으로 두 점(앱 WalkPath.encode와 같은 polyline).
  const path = "sehdFok_fWwy@nF";

  function stepCount(overrides = {}) {
    return { id: 1, syncId: "steps-1", updatedAt: 1_000, date: "2026-11-07", steps: 6_240, createdAt: 1_000, ...overrides };
  }

  function walk(overrides = {}) {
    return {
      id: 1,
      syncId: "walk-1",
      updatedAt: 2_000,
      startedAt: 1_762_508_400_000,
      endedAt: 1_762_510_320_000,
      distanceMeters: 2_100,
      steps: 2_900,
      path,
      createdAt: 2_000,
      ...overrides,
    };
  }

  it("걸음 수와 걷기가 스냅샷에 그대로 남는다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ stepCounts: [stepCount()], walks: [walk()] }) });

    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.stepCountCount, 1);
    assert.equal(stored.walkCount, 1);
    assert.equal(stored.stepCounts[0].steps, 6_240);
    assert.equal(stored.walks[0].path, path);
    assert.equal(stored.walks[0].distanceMeters, 2_100);
  });

  it("업로드가 걷기만 남겨 두지 않는다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ stepCounts: [stepCount()], walks: [walk()] }) });
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot() });

    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.stepCounts.length, 0);
    assert.equal(stored.walks.length, 0);
  });

  it("날짜 없는 걸음 수와 끝나지 않은 걷기는 받지 않고, 깨진 길은 비운다", async () => {
    await api("/api/snapshot", {
      method: "PUT",
      body: emptySnapshot({
        stepCounts: [stepCount({ date: "" }), stepCount({ syncId: "steps-2", date: "어제" })],
        walks: [
          walk({ syncId: "ongoing", endedAt: 0 }),
          walk({ syncId: "broken", startedAt: 5_000_000, endedAt: 6_000_000, path: "<script>" }),
        ],
      }),
    });

    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.stepCounts.length, 0);
    assert.deepEqual(stored.walks.map((entry) => entry.syncId), ["broken"]);
    assert.equal(stored.walks[0].path, "", "polyline 글자가 아닌 길은 버립니다.");
    assert.equal(stored.walks[0].distanceMeters, 2_100, "길만 비우고 거리는 남깁니다.");
  });

  it("같은 날을 두 기기가 읽으면 걸음이 많은 쪽을 남긴다", async () => {
    // 앱 WalkSyncTest와 같은 경계입니다. 나중에 읽은 쪽을 남기면 걸음을 덜 본 기기가 걸은 날을 지웁니다.
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ stepCounts: [stepCount({ syncId: "phone", updatedAt: 100 })] }) });

    const merged = await (await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({ stepCounts: [stepCount({ syncId: "tablet", steps: 300, updatedAt: 200 })] }),
    })).json();

    assert.deepEqual(merged.stepCounts.map((entry) => entry.syncId), ["phone"]);
    assert.ok(merged.deletions.some((entry) => entry.syncId === "tablet" && entry.entityType === "STEP_COUNT"));
  });

  it("같은 걷기는 한 번만 남고, 지운 걷기는 되살아나지 않는다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ walks: [walk()] }) });
    const merged = await (await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({ walks: [walk({ syncId: "walk-copy", updatedAt: 3_000 })] }),
    })).json();
    assert.deepEqual(merged.walks.map((entry) => entry.syncId), ["walk-copy"]);

    const afterDelete = await (await api("/api/sync", {
      method: "POST",
      // 90일 넘은 표식은 서버가 정리합니다. 지금 지운 것으로 보냅니다.
      body: emptySnapshot({ deletions: [{ syncId: "walk-copy", entityType: "WALK", deletedAt: Date.now() }] }),
    })).json();

    assert.equal(afterDelete.walks.length, 0);
    assert.ok(afterDelete.deletions.some((entry) => entry.syncId === "walk-copy" && entry.entityType === "WALK"));
  });

  it("바뀐 것만 달라고 하면 새 걷기만 온다", async () => {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ walks: [walk()], stepCounts: [stepCount()] }) });
    const first = await (await api("/api/sync", { method: "POST", body: emptySnapshot() })).json();

    const delta = await (await api(`/api/sync?since=${first.rev}`, {
      method: "POST",
      body: emptySnapshot({ walks: [walk({ syncId: "walk-2", startedAt: 1_762_600_000_000, endedAt: 1_762_601_000_000 })] }),
    })).json();

    assert.equal(delta.partial, true);
    assert.deepEqual(delta.walks.map((entry) => entry.syncId), ["walk-2"]);
    assert.equal(delta.stepCounts.length, 0);
  });
});

describe("행복한 순간·좋아하는 것과 이은 줄", () => {
  async function resetServer() {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ deletions: [] }) });
  }

  function content(overrides = {}) {
    return {
      id: 1,
      syncId: "moment-1",
      updatedAt: 1_000,
      type: "HAPPY_MOMENT",
      title: "퇴근길 노을이 너무 예뻤다",
      body: "퇴근길 노을이 너무 예뻤다",
      category: "",
      createdAt: 1_000,
      ...overrides,
    };
  }

  function like(overrides = {}) {
    return content({ id: 2, syncId: "like-1", type: "LIKE", title: "노을", body: "", category: "장소", ...overrides });
  }

  function link(overrides = {}) {
    return {
      id: 1,
      syncId: "link-1",
      updatedAt: 2_000,
      fromKind: "CONTENT_ITEM",
      fromSyncId: "moment-1",
      toKind: "CONTENT_ITEM",
      toSyncId: "like-1",
      createdAt: 2_000,
      ...overrides,
    };
  }

  it("행복한 순간과 좋아하는 것은 글귀로 바뀌지 않는다", async () => {
    await resetServer();
    const merged = await (await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [content(), like()] }) })).json();

    // 모르는 종류는 글귀로 바뀝니다(contentTypes). 그러면 내가 쓴 순간이 "오늘의 글귀"로 알림에 뜹니다.
    assert.deepEqual(merged.items.map((item) => item.type).sort(), ["HAPPY_MOMENT", "LIKE"]);
    assert.equal(merged.items.find((item) => item.type === "LIKE").category, "장소");
  });

  it("이은 줄이 스냅샷에 남고, 모르는 종류·빈 끝·제 자신을 이은 줄은 버린다", async () => {
    await api("/api/snapshot", {
      method: "PUT",
      body: emptySnapshot({
        items: [content(), like()],
        recordLinks: [
          link(),
          link({ syncId: "unknown-kind", toKind: "MOOD_LOG" }),
          link({ syncId: "no-end", toSyncId: "" }),
          link({ syncId: "self", toSyncId: "moment-1" }),
        ],
      }),
    });

    const stored = await (await api("/api/snapshot")).json();
    assert.deepEqual(stored.recordLinks.map((entry) => entry.syncId), ["link-1"]);
    assert.equal(stored.recordLinkCount, 1);
  });

  it("같은 두 기록을 거꾸로 이은 줄은 하나만 남기고 사라진 쪽에 표식을 남긴다", async () => {
    await resetServer();
    const merged = await (await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({
        items: [content(), like()],
        recordLinks: [
          link({ syncId: "link-a", updatedAt: 2_000 }),
          // 줄에는 방향이 없습니다. 거꾸로 이어도 같은 두 기록입니다(앱 RecordLinks.fingerprint와 같게).
          link({ syncId: "link-b", updatedAt: 3_000, fromSyncId: "like-1", toSyncId: "moment-1" }),
        ],
      }),
    })).json();

    assert.deepEqual(merged.recordLinks.map((entry) => entry.syncId), ["link-b"]);
    assert.ok(merged.deletions.some((entry) => entry.syncId === "link-a" && entry.entityType === "RECORD_LINK"));
  });

  it("두 기록이 하나로 합쳐지면 줄이 남은 쪽을 가리키고, 제 자신을 잇게 된 줄은 표식과 함께 버린다", async () => {
    await resetServer();
    const older = like({ syncId: "like-old", updatedAt: 1_000 });
    const newer = like({ id: 3, syncId: "like-new", updatedAt: 2_000 });
    const merged = await (await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({
        items: [content(), older, newer],
        recordLinks: [
          link({ syncId: "to-old", toSyncId: "like-old" }),
          // 같은 내용이라 하나로 합쳐질 두 좋아하는 것끼리 이은 줄 — 합친 뒤에는 제 자신을 잇는 줄입니다.
          link({ syncId: "old-new", fromSyncId: "like-old", toSyncId: "like-new" }),
        ],
      }),
    })).json();

    assert.deepEqual(merged.items.filter((item) => item.type === "LIKE").map((item) => item.syncId), ["like-new"]);
    assert.deepEqual(merged.recordLinks.map((entry) => [entry.syncId, entry.toSyncId]), [["to-old", "like-new"]]);
    assert.ok(merged.deletions.some((entry) => entry.syncId === "old-new" && entry.entityType === "RECORD_LINK"));
  });

  it("다른 날 같은 글로 적은 행복한 순간은 하나로 합치지 않는다", async () => {
    // 행복한 순간은 그때가 곧 그 순간입니다. 때까지 같은 사본만 하나로 합칩니다(앱 SyncDeduplicator와 같게).
    await resetServer();
    const day = 24 * 60 * 60 * 1000;
    const dinner = { title: "가족과 저녁", body: "가족과 저녁" };
    const merged = await (await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({
        items: [
          content({ syncId: "monday", ...dinner, createdAt: 1_000 }),
          content({ id: 2, syncId: "friday", ...dinner, createdAt: 1_000 + 4 * day }),
          content({ id: 3, syncId: "friday-copy", ...dinner, createdAt: 1_000 + 4 * day, updatedAt: 2_000 }),
        ],
      }),
    })).json();

    assert.deepEqual(merged.items.map((item) => item.syncId).sort(), ["friday-copy", "monday"]);
  });

  it("지운 기록을 가리키는 줄은 버리지 않는다", async () => {
    // 화면이 뺍니다(목표에 이어 둔 루틴과 같은 규칙). 다른 기기에는 그 기록이 아직 있을 수 있습니다.
    await resetServer();
    const merged = await (await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({ items: [content()], recordLinks: [link({ toKind: "DIARY", toSyncId: "diary-elsewhere" })] }),
    })).json();

    assert.deepEqual(merged.recordLinks.map((entry) => entry.syncId), ["link-1"]);
  });

  it("줄을 푼 표식이 오면 줄이 사라지고, 바뀐 것만 달라고 하면 새 줄만 온다", async () => {
    await resetServer();
    const first = await (await api("/api/sync", {
      method: "POST",
      body: emptySnapshot({ items: [content(), like()], recordLinks: [link()] }),
    })).json();

    const delta = await (await api(`/api/sync?since=${first.rev}`, {
      method: "POST",
      body: emptySnapshot({ recordLinks: [link({ syncId: "link-2", toKind: "BOOK", toSyncId: "book-1" })] }),
    })).json();
    assert.equal(delta.partial, true);
    assert.deepEqual(delta.recordLinks.map((entry) => entry.syncId), ["link-2"]);

    const afterUnlink = await (await api("/api/sync", {
      method: "POST",
      // 90일 넘은 표식은 서버가 정리합니다. 지금 푼 것으로 보냅니다.
      body: emptySnapshot({ deletions: [{ syncId: "link-1", entityType: "RECORD_LINK", deletedAt: Date.now() }] }),
    })).json();
    assert.deepEqual(afterUnlink.recordLinks.map((entry) => entry.syncId), ["link-2"]);
  });
});

describe("웹 따라잡기 — 지난날 루틴·독후감 분류·아이디어 읽음", () => {
  async function resetServer() {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ deletions: [] }) });
  }

  function localIso(date) {
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
  }

  function daysFromToday(delta) {
    const date = new Date();
    date.setDate(date.getDate() + delta);
    return localIso(date);
  }

  it("루틴 체크와 메모를 지난날로 적고, 오늘 뒤 날과 틀린 날짜는 받지 않는다", async () => {
    await resetServer();
    const routine = await (await api("/api/routines", { method: "POST", body: { title: "산책" } })).json();
    const past = daysFromToday(-3);

    const checked = await (await api(`/api/routines/${routine.id}/check`, { method: "POST", body: { date: past } })).json();
    assert.equal(checked.date, past);
    assert.equal(checked.dayCount, 1);
    assert.equal(checked.todayCount, 0, "지난날 체크는 오늘 회수에 들지 않습니다.");
    assert.equal(localIso(new Date(checked.check.checkedAt)), past);

    await api(`/api/routines/${routine.id}/memos`, { method: "POST", body: { body: "늦게 적음", date: past } });
    const stored = await (await api("/api/snapshot")).json();
    assert.equal(localIso(new Date(stored.routineMemos[0].createdAt)), past);
    assert.equal(stored.routineChecks.filter((check) => localIso(new Date(check.checkedAt)) === past).length, 2);

    // 날을 안 보내면(옛 웹) 오늘입니다.
    const today = await (await api(`/api/routines/${routine.id}/check`, { method: "POST" })).json();
    assert.equal(today.date, localIso(new Date()));
    assert.equal(today.todayCount, 1);

    assert.equal((await api(`/api/routines/${routine.id}/check`, { method: "POST", body: { date: daysFromToday(1) } })).status, 400);
    assert.equal((await api(`/api/routines/${routine.id}/check`, { method: "POST", body: { date: "2026-02-30" } })).status, 400);
    assert.equal((await api(`/api/routines/${routine.id}/memos`, { method: "POST", body: { body: "앞날", date: daysFromToday(2) } })).status, 400);
  });

  it("웹에서 고친 루틴의 요일·시각이 남고, 체크 하나를 거두면 삭제 표식이 남는다", async () => {
    await resetServer();
    const routine = await (await api("/api/routines", { method: "POST", body: { title: "운동" } })).json();
    const edited = await (await api(`/api/routines/${routine.id}`, {
      method: "PUT", body: { title: "운동", weekdays: [5, 1, 3], time: "7:05" },
    })).json();
    assert.deepEqual(edited.weekdays, [1, 3, 5]);
    assert.equal(edited.time, "07:05");
    const cleared = await (await api(`/api/routines/${routine.id}`, { method: "PUT", body: { title: "운동", weekdays: [], time: "" } })).json();
    assert.deepEqual(cleared.weekdays, [1, 2, 3, 4, 5, 6, 7], "고른 요일이 없으면 매일입니다.");
    assert.equal(cleared.time, "");

    const { check } = await (await api(`/api/routines/${routine.id}/check`, { method: "POST" })).json();
    const removed = await (await api(`/api/routine-checks/${check.id}`, { method: "DELETE" })).json();
    assert.equal(removed.deleted, 1);
    const stored = await (await api("/api/snapshot")).json();
    assert.equal(stored.routineChecks.length, 0);
    assert.ok(stored.deletions.some((entry) => entry.syncId === check.syncId && entry.entityType === "ROUTINE_CHECK"));
  });

  it("임시저장소 글을 책 독후감 끝에 붙이고, 원문은 같은 기록의 메모로 책과 잇는다", async () => {
    await resetServer();
    const book = await (await api("/api/books", { method: "POST", body: { title: "습관", currentPage: 50, review: "앞서 쓴 글\n\n" } })).json();
    const inbox = await (await api("/api/content", {
      method: "POST",
      body: { type: "INBOX", title: "줄", body: "  작은 것이 쌓인다  \n둘째 줄   ", sourceUrl: "https://example.com/x" },
    })).json();

    const logsBefore = (await (await api("/api/snapshot")).json()).bookReadingLogs.length;
    const result = await (await api(`/api/content/${inbox.id}/book-review`, { method: "POST", body: { bookSyncId: book.syncId } })).json();
    const now = new Date();
    assert.equal(result.book.review, `앞서 쓴 글\n\n${now.getMonth() + 1}월 ${now.getDate()}일\n작은 것이 쌓인다\n둘째 줄`);
    assert.equal(result.book.currentPage, 50, "진도는 바꾸지 않습니다.");
    assert.equal(result.item.type, "MEMO");
    assert.equal(result.item.syncId, inbox.syncId);
    assert.equal(result.item.sourceUrl, "https://example.com/x");

    const stored = await (await api("/api/snapshot")).json();
    assert.equal(stored.recordLinks.length, 1);
    assert.deepEqual(
      [stored.recordLinks[0].fromKind, stored.recordLinks[0].fromSyncId, stored.recordLinks[0].toKind, stored.recordLinks[0].toSyncId],
      ["CONTENT_ITEM", inbox.syncId, "BOOK", book.syncId],
    );
    assert.equal(stored.bookReadingLogs.length, logsBefore, "독후감만 바뀌었으니 읽은 날을 새로 남기지 않습니다.");

    // 두 번 눌러도 두 번 붙지 않습니다.
    const again = await api(`/api/content/${inbox.id}/book-review`, { method: "POST", body: { bookSyncId: book.syncId } });
    assert.equal(again.status, 409);
    const missing = await api(`/api/content/${inbox.id}/book-review`, { method: "POST", body: { bookSyncId: "없는 책" } });
    assert.equal(missing.status, 409);
  });

  it("책에서 뽑아 둔 쪽이 있는 임시저장소 글은 그 쪽을 머리 줄에 적고, 없는 책은 거절한다", async () => {
    await resetServer();
    const book = await (await api("/api/books", { method: "POST", body: { title: "쪽 있는 책" } })).json();
    const inbox = await (await api("/api/content", {
      method: "POST", body: { type: "INBOX", title: "쪽 글", body: "문장", bookSyncId: book.syncId, bookPage: 77 },
    })).json();
    assert.equal((await api(`/api/content/${inbox.id}/book-review`, { method: "POST", body: { bookSyncId: "없음" } })).status, 404);
    const result = await (await api(`/api/content/${inbox.id}/book-review`, { method: "POST", body: { bookId: book.id } })).json();
    assert.match(result.book.review, /^\d+월 \d+일 · 77쪽\n문장$/);
  });

  it("아이디어는 오늘 확인(읽음)을 세지 않는다", async () => {
    await resetServer();
    const idea = await (await api("/api/content", { method: "POST", body: { type: "IDEA", title: "생각", body: "본문" } })).json();
    const quote = await (await api("/api/content", { method: "POST", body: { type: "QUOTE", title: "글귀", body: "본문" } })).json();
    assert.equal((await (await api(`/api/content/${idea.id}/toggle-confirm`, { method: "POST" })).json()).confirmed, false);
    assert.equal((await (await api(`/api/content/${idea.id}/confirm`, { method: "POST" })).json()).confirmed, false);
    assert.equal((await (await api(`/api/content/${quote.id}/toggle-confirm`, { method: "POST" })).json()).confirmed, true);
    const stored = await (await api("/api/snapshot")).json();
    assert.equal(stored.exposureEvents.filter((event) => event.eventType === "CONFIRMED").length, 1);
  });
});

describe("공부 노트의 핵심 카드", () => {
  async function resetServer() {
    await api("/api/snapshot", { method: "PUT", body: emptySnapshot({ deletions: [] }) });
  }

  function note(overrides = {}) {
    return {
      id: 1,
      syncId: "note-1",
      updatedAt: 1000,
      type: "CONCEPT",
      title: "TCP 연결",
      body: "3-way handshake",
      createdAt: 1000,
      ...overrides,
    };
  }

  function card(overrides = {}) {
    return {
      id: 1,
      syncId: "card-1",
      updatedAt: 3_000,
      noteSyncId: "note-1",
      question: "연결 수립 단계는?",
      answer: "SYN → SYN-ACK → ACK",
      box: 2,
      dueDate: "2026-12-14",
      reviewCount: 2,
      lastReviewedAt: 2_900,
      createdAt: 2_000,
      ...overrides,
    };
  }

  it("카드가 상자·다음 볼 날과 함께 남고, 어느 노트의 것인지 모르거나 물음이 없는 것은 버린다", async () => {
    await api("/api/snapshot", {
      method: "PUT",
      body: emptySnapshot({
        items: [note()],
        studyCards: [
          card(),
          card({ syncId: "no-note", noteSyncId: "" }),
          card({ syncId: "no-question", question: "  " }),
          card({ syncId: "odd", question: "다른 물음", box: 9, dueDate: "내일", reviewCount: -1 }),
        ],
      }),
    });

    const stored = await (await api("/api/snapshot")).json();

    assert.deepEqual(stored.studyCards.map((entry) => entry.syncId), ["card-1", "odd"]);
    assert.equal(stored.studyCardCount, 2);
    assert.equal(stored.studyCards[0].box, 2);
    assert.equal(stored.studyCards[0].dueDate, "2026-12-14");
    // 앱 AppDataJson.toStudyCards와 같게 고친다.
    const odd = stored.studyCards[1];
    assert.equal(odd.box, 5);
    assert.equal(odd.dueDate, "");
    assert.equal(odd.reviewCount, 0);
  });

  it("두 기기에서 같은 카드를 누르면 나중에 누른 쪽이 남는다", async () => {
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [note()], studyCards: [card()] }) });
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({ studyCards: [card({ box: 1, dueDate: "2026-12-12", updatedAt: 4_000 })] }),
      })
    ).json();

    assert.equal(merged.studyCards.length, 1);
    assert.equal(merged.studyCards[0].box, 1);
    assert.equal(merged.studyCards[0].dueDate, "2026-12-12");
  });

  it("같은 노트의 같은 물음은 한 장으로 합치고 사라진 쪽에 표식을 남긴다", async () => {
    await resetServer();
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          items: [note()],
          studyCards: [card({ syncId: "card-a", updatedAt: 3_000 }), card({ syncId: "card-b", question: " 연결  수립 단계는? ", updatedAt: 4_000 })],
        }),
      })
    ).json();

    // 앱 SyncDeduplicator.studyCardFingerprint와 같은 규칙이어야 두 기기가 서로를 고치지 않는다.
    assert.deepEqual(merged.studyCards.map((entry) => entry.syncId), ["card-b"]);
    assert.ok(merged.deletions.some((entry) => entry.syncId === "card-a" && entry.entityType === "STUDY_CARD"));
  });

  it("같은 노트 둘이 하나로 합쳐지면 카드가 남은 노트로 옮겨 가고, 붙을 노트가 없는 카드는 버린다", async () => {
    await resetServer();
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({
          items: [note({ syncId: "note-old", updatedAt: 1_000 }), note({ id: 2, syncId: "note-new", updatedAt: 2_000 })],
          studyCards: [card({ noteSyncId: "note-old" }), card({ syncId: "orphan", noteSyncId: "note-gone", question: "고아" })],
        }),
      })
    ).json();

    assert.deepEqual(merged.items.filter((item) => item.type === "CONCEPT").map((item) => item.syncId), ["note-new"]);
    assert.deepEqual(merged.studyCards.map((entry) => [entry.syncId, entry.noteSyncId]), [["card-1", "note-new"]]);
  });

  it("지운 카드는 표식이 있으면 되살아나지 않는다", async () => {
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [note()], studyCards: [card()] }) });
    const merged = await (
      await api("/api/sync", {
        method: "POST",
        body: emptySnapshot({ deletions: [{ syncId: "card-1", entityType: "STUDY_CARD", deletedAt: 9_000 }] }),
      })
    ).json();

    assert.equal(merged.studyCards.length, 0);
  });

  it("웹에서 공부 노트를 지우면 카드도 표식과 함께 지운다", async () => {
    await resetServer();
    await api("/api/sync", { method: "POST", body: emptySnapshot({ items: [note()], studyCards: [card()] }) });
    const existing = (await (await api("/api/snapshot")).json()).items.find((item) => item.syncId === "note-1");

    await api(`/api/content/${existing.id}`, { method: "DELETE" });
    const stored = await (await api("/api/snapshot")).json();

    assert.equal(stored.studyCards.length, 0);
    assert.ok(stored.deletions.some((entry) => entry.syncId === "card-1" && entry.entityType === "STUDY_CARD"));
  });
});
