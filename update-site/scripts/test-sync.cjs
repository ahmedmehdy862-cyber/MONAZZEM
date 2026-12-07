/**
 * Local regression test for the Phase 6 sync store and API.
 *
 * The Blob-backed store is mocked, so no token, network or database is involved:
 *   npm run test:sync
 */
const assert = require("node:assert/strict");
const path = require("node:path");

const ROOT = path.join(__dirname, "..");
const real = require("../lib/sync-store");
const realRate = require("../lib/sync-rate-limit");

const PID_A = "11111111-1111-4111-8111-111111111111";
const PID_B = "22222222-2222-4222-8222-222222222222";
const UNKNOWN = "33333333-3333-4333-8333-333333333333";
const PASS_A = "كلمة مرور قوية 123";
const PASS_B = "passphrase for account b";

function loadMocked(relativeModule, mocks) {
  const abs = path.resolve(ROOT, relativeModule);
  const dir = path.dirname(abs);
  const saved = new Map();
  for (const [specifier, exports] of Object.entries(mocks)) {
    const dep = require.resolve(path.resolve(dir, specifier));
    saved.set(dep, require.cache[dep]);
    require.cache[dep] = { id: dep, filename: dep, loaded: true, exports, children: [], paths: [] };
  }
  delete require.cache[abs];
  try {
    return require(abs);
  } finally {
    for (const [dep, previous] of saved) {
      if (previous) require.cache[dep] = previous;
      else delete require.cache[dep];
    }
    delete require.cache[abs];
  }
}

function makeRes() {
  return {
    headers: {},
    statusCode: 200,
    body: null,
    setHeader(key, value) { this.headers[key] = value; return this; },
    status(code) { this.statusCode = code; return this; },
    json(value) { this.body = value; return this; },
  };
}

function makeMockStore() {
  const accounts = new Map(); // pid -> { pass, recoverySalt, recoveryHash }
  const syncs = new Map();
  return {
    normalizeProfileId: real.normalizeProfileId,
    validatePassphrase: real.validatePassphrase,
    normalizeRecoveryCode: real.normalizeRecoveryCode,
    hasAccount: async (pid) => accounts.has(pid),
    authenticate: async (pid, pass) => accounts.get(pid)?.pass === pass,
    setAccount: async (pid, pass) => {
      const prev = accounts.get(pid) || {};
      accounts.set(pid, { ...prev, pass });
    },
    stripEncrypted: real.stripEncrypted,
    deleteSync: async (pid) => { syncs.delete(pid); },
    deleteAccount: async (pid) => accounts.delete(pid),
    setRecoveryCode: async (pid, code) => {
      const rec = accounts.get(pid);
      if (!rec) return false;
      const { salt, hash } = real.hashPassphrase(real.normalizeRecoveryCode(code));
      accounts.set(pid, { ...rec, recoverySalt: salt, recoveryHash: hash });
      return true;
    },
    verifyRecoveryCode: async (pid, code) => {
      const rec = accounts.get(pid);
      if (!rec || !rec.recoverySalt || !rec.recoveryHash) {
        real.hashPassphrase("dummy-recovery-code-00000000000000");
        return false;
      }
      return real.verifyPassphrase(real.normalizeRecoveryCode(code), rec.recoverySalt, rec.recoveryHash);
    },
    clearRecoveryHash: async (pid) => {
      const rec = accounts.get(pid);
      if (rec) accounts.set(pid, { pass: rec.pass });
    },
    removeAccount: async (pid) => { accounts.delete(pid); },
    removeSync: async (pid) => { syncs.delete(pid); },
    maybePruneOrphanedSnapshots: async () => 0,
    readSync: async (pid, includeEncrypted = true) => {
      const record = syncs.get(pid) || {
        revision: 0, updatedAt: 0, data: real.normalizeSyncPayload({}),
      };
      return includeEncrypted ? record : real.stripEncrypted(record);
    },
    writeSync: async (pid, record) => { syncs.set(pid, record); },
    mergeSync: real.mergeSync,
    _accounts: accounts,
    _syncs: syncs,
  };
}

function makeHandler(store, limiter = realRate.createLimiter()) {
  return loadMocked("api/sync.js", {
    "../lib/sync-store": store,
    "../lib/messaging-store": {
      readUsers: async () => [
        { id: "uid-a", profileId: PID_A },
        { id: "uid-b", profileId: PID_B },
      ],
    },
    "../lib/sync-rate-limit": {
      limiter,
      createLimiter: realRate.createLimiter,
      RESET_DAILY_WINDOW_MS: realRate.RESET_DAILY_WINDOW_MS,
      RESET_DAILY_LIMIT: realRate.RESET_DAILY_LIMIT,
    },
  });
}

// 32 unambiguous characters (no 0/O/1/I/L), shown grouped in eights of four.
const CODE_A = "ABCD-EFGH-JKMN-PQRS-TUVW-XYZ2-3456-789A";

function post(handler, body, headers = {}) {
  const res = makeRes();
  return Promise.resolve(handler({ method: "POST", body, headers }, res)).then(() => res);
}

let passed = 0;
async function test(name, fn) {
  await fn();
  passed += 1;
  console.log(`ok - ${name}`);
}

async function main() {
  await test("passphrase has a minimum length and rejects blanks", async () => {
    assert.equal(real.validatePassphrase("   "), "");
    assert.equal(real.validatePassphrase("short"), "");
    assert.equal(real.validatePassphrase(PASS_A), PASS_A);
  });

  await test("scrypt hash verifies the right passphrase and not a wrong one", async () => {
    const { salt, hash } = real.hashPassphrase(PASS_A);
    assert.notEqual(hash, PASS_A);
    assert.equal(real.verifyPassphrase(PASS_A, salt, hash), true);
    assert.equal(real.verifyPassphrase(PASS_B, salt, hash), false);
    assert.equal(real.verifyPassphrase(PASS_A, "", hash), false);
  });

  await test("payload whitelist drops notes, ids, tokens and unknown fields", async () => {
    const clean = real.normalizeSyncPayload({
      tasks: [{
        id: "1", title: "مهمة", notes: "ملاحظة خاصة", minutes: 30, category: "study",
        priority: 3, status: "todo", dueAt: 123, recurrence: "daily", subjectId: "s1",
        typeId: "t1", updatedAt: 1000, deviceId: "d1", uid: "u1", pushToken: "p1",
      }],
      subjects: [{ id: "s1", title: "رياضيات", notes: "سر", updatedAt: 1000 }],
      taskTypes: [{ id: "t1", title: "واجب", archived: true, updatedAt: 1000 }],
      notes: [{ id: "n1", text: "لا تخرج من الجهاز" }],
      messages: [{ id: "m1", title: "رسالة خاصة" }],
    });
    assert.deepEqual(Object.keys(clean).sort(), [
      "calorieLogs", "courses", "events", "exams", "goals", "habitLogs", "habits", "healthLogs", "moodLogs",
      "notes", "prayerLog", "prefs", "skills", "subjects", "taskTypes", "tasks", "transactions", "wirdLogs",
    ]);
    assert.equal(clean.tasks[0].title, "مهمة");
    assert.equal(clean.tasks[0].notes, undefined);
    assert.equal(clean.tasks[0].deviceId, undefined);
    assert.equal(clean.tasks[0].uid, undefined);
    assert.equal(clean.tasks[0].pushToken, undefined);
    assert.equal(clean.subjects[0].name, "رياضيات");
    assert.equal(clean.subjects[0].notes, undefined);
    assert.equal(clean.taskTypes[0].archived, true);
  });

  await test("life collections whitelist only their contract fields", async () => {
    const clean = real.normalizeSyncPayload({
      habits: [{ id: "3", name: "قراءة", createdAt: 500, archived: true, secret: "x", updatedAt: 100 }],
      habitLogs: [{ habitId: "3", day: "2026-11-26", updatedAt: 100 }],
      habitLogsBad: [{ id: "9", habitId: "3", day: "not-a-day", updatedAt: 100 }],
      wirdLogs: [{ id: "2026-11-26", day: "2026-11-26", pages: 2, surah: "البقرة", loggedAt: 1, updatedAt: 100 }],
      healthLogs: [{ id: "2026-11-26", day: "2026-11-26", weight: 70.5, sleepHours: 7, waterCups: 6, exerciseMinutes: 30, updatedAt: 100 }],
      transactions: [{
        id: "8", kind: "expense", amount: 12.5, category: "طعام", note: "ملاحظة مالية سرية",
        day: "2026-11-26", createdAt: 400, updatedAt: 100,
      }],
      moodLogs: [{ id: "2026-11-26", day: "2026-11-26", mood: 4, updatedAt: 100 }],
      calorieLogs: [{ id: "5", day: "2026-11-26", name: "أرز", calories: 300, createdAt: 400, updatedAt: 100 }],
    });
    assert.equal(clean.habits[0].name, "قراءة");
    assert.equal(clean.habits[0].archived, true);
    assert.equal(clean.habits[0].secret, undefined);
    assert.equal(clean.habitLogs[0].id, "3:2026-11-26");
    assert.equal(clean.habitLogs[0].habitId, "3");
    assert.equal(clean.wirdLogs[0].pages, 2);
    assert.equal(clean.wirdLogs[0].loggedAt, undefined);
    assert.equal(clean.healthLogs[0].weight, 70.5);
    assert.equal(clean.transactions[0].amount, 12.5);
    assert.equal(clean.transactions[0].note, undefined);
    assert.equal(clean.moodLogs[0].mood, 4);
    assert.equal(clean.calorieLogs[0].calories, 300);
  });

  await test("life records reject bad days, ranges and kinds, and done:false becomes a tombstone", async () => {
    const clean = real.normalizeSyncPayload({
      habitLogs: [
        { habitId: "3", day: "2026-11-26", done: false, updatedAt: 100 },
        { habitId: "3", day: "2026-13-40", updatedAt: 100 },
      ],
      wirdLogs: [{ id: "2026-11-26", day: "2026-11-26", pages: 9999, surah: "البقرة", updatedAt: 100 }],
      healthLogs: [{ id: "2026-11-26", day: "2026-11-26", weight: 5, sleepHours: 99, updatedAt: 100 }],
      transactions: [{ id: "8", kind: "gift", amount: -5, day: "2026-11-26", updatedAt: 100 }],
      moodLogs: [{ id: "2026-11-26", day: "2026-11-26", mood: 9, updatedAt: 100 }],
      calorieLogs: [{ id: "5", day: "2026-11-26", name: "أرز", calories: 0, updatedAt: 100 }],
    });
    assert.equal(clean.habitLogs.length, 1);
    assert.equal(clean.habitLogs[0].deleted, true);
    assert.equal(clean.habitLogs[0].done, undefined);
    assert.equal(clean.wirdLogs[0].pages, undefined);
    assert.equal(clean.healthLogs[0].weight, undefined);
    assert.equal(clean.healthLogs[0].sleepHours, undefined);
    assert.equal(clean.transactions[0].kind, undefined);
    assert.equal(clean.transactions[0].amount, undefined);
    assert.equal(clean.moodLogs[0].mood, undefined);
    assert.equal(clean.calorieLogs[0].calories, undefined);
  });

  await test("bare tombstones survive for day-keyed collections", async () => {
    const clean = real.normalizeSyncPayload({
      habitLogs: [{ id: "3:2026-11-26", deleted: true, updatedAt: 100 }],
      wirdLogs: [{ id: "2026-11-26", deleted: true, updatedAt: 100 }],
      healthLogs: [{ id: "2026-11-26", deleted: true, updatedAt: 100 }],
      transactions: [{ id: "8", deleted: true, updatedAt: 100 }],
      moodLogs: [{ id: "2026-11-26", deleted: true, updatedAt: 100 }],
      calorieLogs: [{ id: "5", deleted: true, updatedAt: 100 }],
      tasks: [{ id: "1", deleted: true, updatedAt: 100 }],
    });
    assert.equal(clean.habitLogs.length, 1);
    assert.equal(clean.habitLogs[0].deleted, true);
    assert.equal(clean.habitLogs[0].habitId, "3");
    assert.equal(clean.habitLogs[0].day, "2026-11-26");
    for (const kind of ["wirdLogs", "healthLogs", "moodLogs", "calorieLogs", "transactions", "tasks"]) {
      assert.equal(clean[kind].length, 1, kind);
      assert.equal(clean[kind][0].deleted, true, kind);
    }
    // malformed habit-log id yields no habitId/day, so the tombstone drops.
    const bad = real.normalizeSyncPayload({
      habitLogs: [{ id: "no-day-here", deleted: true, updatedAt: 100 }],
    });
    assert.equal(bad.habitLogs.length, 0);
  });


  await test("merge keeps life collections per-record last-write-wins", async () => {
    const existing = { revision: 1, updatedAt: 10, data: {
      wirdLogs: [{ id: "2026-11-25", day: "2026-11-25", pages: 2, surah: "البقرة", updatedAt: 100 }],
      moodLogs: [{ id: "2026-11-25", day: "2026-11-25", mood: 3, updatedAt: 100 }],
    } };
    const merged = real.mergeSync(existing, {
      wirdLogs: [{ id: "2026-11-25", day: "2026-11-25", pages: 4, surah: "البقرة", updatedAt: 200 }],
      moodLogs: [{ id: "2026-11-25", day: "2026-11-25", deleted: true, updatedAt: 300 }],
      habits: [{ id: "3", name: "قراءة", updatedAt: 150 }],
    }, 400);
    assert.equal(merged.revision, 2);
    assert.equal(merged.data.wirdLogs[0].pages, 4);
    assert.equal(merged.data.moodLogs[0].deleted, true);
    assert.equal(merged.data.habits[0].name, "قراءة");
    assert.equal(merged.data.tasks.length, 0);
    assert.equal(merged.data.calorieLogs.length, 0);
  });

  await test("payload de-duplicates by id and caps the record count", async () => {
    const payload = { tasks: Array.from({ length: real.MAX_RECORDS + 5 }, (_, i) => ({
      id: `t${i}`, title: `مهمة ${i}`, updatedAt: i + 1,
    })) };
    const clean = real.normalizeSyncPayload(payload);
    assert.equal(clean.tasks.length, real.MAX_RECORDS);
    assert.equal(clean.tasks[0].id, `t${real.MAX_RECORDS + 4}`);
  });

  await test("re-normalizing a stored snapshot keeps subject and type names", async () => {
    const first = real.normalizeSyncPayload({
      subjects: [{ id: "s1", title: "رياضيات", updatedAt: 100 }],
      taskTypes: [{ id: "t1", title: "واجب", updatedAt: 100 }],
    });
    const second = real.normalizeSyncPayload(first);
    assert.equal(second.subjects[0].name, "رياضيات");
    assert.equal(second.taskTypes[0].name, "واجب");
    const merged = real.mergeSync({ revision: 1, data: first }, {}, 200);
    assert.deepEqual(merged.data, second);
  });

  await test("merge uses the newer timestamp and keeps stored row on a tie", async () => {
    const existing = { revision: 2, updatedAt: 10, data: { tasks: [{ id: "1", title: "قديم", updatedAt: 100 }] } };
    const merged = real.mergeSync(existing, {
      tasks: [{ id: "1", title: "جديد", updatedAt: 200 }, { id: "2", title: "آخر", updatedAt: 150 }],
    }, 300);
    assert.equal(merged.revision, 3);
    assert.equal(merged.data.tasks.find((row) => row.id === "1").title, "جديد");
    assert.equal(merged.data.tasks.find((row) => row.id === "2").title, "آخر");
    const tie = real.mergeSync(existing, { tasks: [{ id: "1", title: "مساوي", updatedAt: 100 }] }, 300);
    assert.equal(tie.data.tasks[0].title, "قديم");
    const removed = real.mergeSync(existing, { tasks: [{ id: "1", deleted: true, updatedAt: 500 }] }, 600);
    assert.equal(removed.data.tasks[0].deleted, true);
  });

  await test("register refuses unknown profiles and weak passphrases", async () => {
    const handler = makeHandler(makeMockStore());
    assert.equal((await post(handler, { action: "register", profileId: UNKNOWN, passphrase: PASS_A })).statusCode, 403);
    assert.equal((await post(handler, { action: "register", profileId: PID_A, passphrase: "short" })).statusCode, 400);
    assert.equal((await post(handler, { action: "register", profileId: "", passphrase: PASS_A })).statusCode, 400);
  });

  await test("register requires the current passphrase before changing it", async () => {
    const store = makeMockStore();
    const handler = makeHandler(store);
    assert.equal((await post(handler, { action: "register", profileId: PID_A, passphrase: PASS_A, uid: "uid-a" })).statusCode, 200);
    assert.equal(store._accounts.get(PID_A).pass, PASS_A);
    assert.equal((await post(handler, { action: "register", profileId: PID_A, passphrase: PASS_B })).statusCode, 401);
    assert.equal((await post(handler, {
      action: "register", profileId: PID_A, passphrase: PASS_B, currentPassphrase: PASS_A, uid: "uid-a",
    })).statusCode, 200);
    assert.equal(store._accounts.get(PID_A).pass, PASS_B);
  });

  await test("push and pull require credentials and keep accounts isolated", async () => {
    const store = makeMockStore();
    const handler = makeHandler(store);
    await post(handler, { action: "register", profileId: PID_A, passphrase: PASS_A, uid: "uid-a" });
    await post(handler, { action: "register", profileId: PID_B, passphrase: PASS_B, uid: "uid-b" });

    const bad = await post(handler, {
      action: "push", profileId: PID_A, passphrase: "wrong passphrase", data: { tasks: [] },
    });
    assert.equal(bad.statusCode, 401);
    assert.equal(bad.body.error, "invalid_credentials");

    const pushed = await post(handler, {
      action: "push", profileId: PID_A, passphrase: PASS_A,
      data: { tasks: [{ id: "1", title: "مهمة", notes: "سر", updatedAt: 1000 }] },
    });
    assert.equal(pushed.statusCode, 200);
    assert.equal(pushed.body.data.tasks[0].notes, undefined);
    assert.equal(pushed.body.revision, 1);

    const mine = await post(handler, { action: "pull", profileId: PID_A, passphrase: PASS_A });
    assert.equal(mine.body.data.tasks.length, 1);
    assert.deepEqual(Object.keys(mine.body.data).sort(), [
      "calorieLogs", "courses", "events", "exams", "goals", "habitLogs", "habits", "healthLogs", "moodLogs",
      "notes", "prayerLog", "prefs", "skills", "subjects", "taskTypes", "tasks", "transactions", "wirdLogs",
    ]);
    const other = await post(handler, { action: "pull", profileId: PID_B, passphrase: PASS_B });
    assert.equal(other.body.data.tasks.length, 0);
    assert.equal(other.body.revision, 0);
    assert.equal((await post(handler, { action: "pull", profileId: PID_B, passphrase: PASS_A })).statusCode, 401);
  });

  await test("rate limiter uses a fixed window and clears on success", async () => {
    const start = 1_000_000;
    let state;
    for (let i = 0; i < realRate.LIMITS.register; i += 1) {
      const gate = realRate.evaluate(state, "register", start);
      assert.equal(gate.allowed, true);
      state = realRate.after(gate.state, "register", start, false).state;
    }
    const blocked = realRate.evaluate(state, "register", start + 1_000);
    assert.equal(blocked.allowed, false);
    assert.ok(blocked.retryAfter > 0);
    const expired = realRate.evaluate(state, "register", start + realRate.WINDOW_MS + 1);
    assert.equal(expired.allowed, true);
    assert.equal(realRate.after(expired.state, "register", start + realRate.WINDOW_MS + 1, true).state.count, 0);
    // Unknown actions share the conservative default limit and never divide by zero.
    assert.equal(realRate.evaluate(undefined, "unknown", start).allowed, true);
  });

  await test("repeated failed auth is throttled per caller without blocking another account", async () => {
    const handler = makeHandler(makeMockStore());
    await post(handler, { action: "register", profileId: PID_A, passphrase: PASS_A, uid: "uid-a" });
    for (let i = 0; i < realRate.LIMITS.pull; i += 1) {
      const res = await post(handler, { action: "pull", profileId: PID_A, passphrase: "wrong passphrase" });
      assert.equal(res.statusCode, 401);
    }
    const throttled = await post(handler, { action: "pull", profileId: PID_A, passphrase: PASS_A });
    assert.equal(throttled.statusCode, 429);
    assert.equal(throttled.body.error, "too_many_requests");
    assert.ok(Number(throttled.headers["Retry-After"]) > 0);
    assert.equal(throttled.headers["Cache-Control"], "no-store");
    const other = await post(handler, { action: "pull", profileId: PID_B, passphrase: "wrong passphrase" });
    assert.equal(other.statusCode, 401);
    assert.equal((await post(handler, { action: "unknown", profileId: PID_A })).statusCode, 400);
  });

  await test("register throttling is keyed by caller, not by the guessed profile", async () => {
    const handler = makeHandler(makeMockStore());
    const headers = { "x-forwarded-for": "203.0.113.7" };
    for (let i = 0; i < realRate.LIMITS.register; i += 1) {
      assert.equal((await post(handler, {
        action: "register", profileId: UNKNOWN, passphrase: PASS_A,
      }, headers)).statusCode, 403);
    }
    const throttled = await post(handler, {
      action: "register", profileId: PID_A, passphrase: PASS_A,
    }, headers);
    assert.equal(throttled.statusCode, 429);
    const other = await post(handler, {
      action: "register", profileId: PID_A, passphrase: PASS_A, uid: "uid-a",
    }, { "x-forwarded-for": "203.0.113.8" });
    assert.equal(other.statusCode, 200);
  });

  await test("register reports created only on first activation", async () => {
    const handler = makeHandler(makeMockStore());
    const first = await post(handler, { action: "register", profileId: PID_A, passphrase: PASS_A, uid: "uid-a" });
    assert.equal(first.statusCode, 200);
    assert.equal(first.body.created, true);
    const second = await post(handler, {
      action: "register", profileId: PID_A, passphrase: PASS_A, currentPassphrase: PASS_A,
    });
    assert.equal(second.statusCode, 200);
    assert.equal(second.body.created, false);
  });

  await test("changePassphrase swaps the secret only with the current one", async () => {
    const audit = require("../lib/sync-audit");
    audit.clear();
    const handler = makeHandler(makeMockStore());
    await post(handler, { action: "register", profileId: PID_A, passphrase: PASS_A, uid: "uid-a" });
    assert.equal((await post(handler, {
      action: "changePassphrase", profileId: PID_A, passphrase: PASS_B,
    })).statusCode, 401);
    assert.equal((await post(handler, {
      action: "changePassphrase", profileId: PID_A, passphrase: PASS_B, currentPassphrase: "wrong passphrase",
    })).statusCode, 401);
    assert.equal((await post(handler, {
      action: "changePassphrase", profileId: PID_A, passphrase: PASS_A, currentPassphrase: PASS_A,
    })).statusCode, 400);
    assert.equal((await post(handler, {
      action: "changePassphrase", profileId: PID_A, passphrase: PASS_B, currentPassphrase: PASS_A,
    })).statusCode, 200);
    assert.equal((await post(handler, { action: "pull", profileId: PID_A, passphrase: PASS_A })).statusCode, 401);
    assert.equal((await post(handler, { action: "pull", profileId: PID_A, passphrase: PASS_B })).statusCode, 200);
    assert.equal((await post(handler, {
      action: "changePassphrase", profileId: UNKNOWN, passphrase: PASS_B, currentPassphrase: PASS_A,
    })).statusCode, 401);
    assert.ok(audit.list().some((item) => item.event === "change_passphrase" && item.ok === true));
  });

  await test("push honours baseRevision and refuses a stale base", async () => {
    const handler = makeHandler(makeMockStore());
    await post(handler, { action: "register", profileId: PID_A, passphrase: PASS_A, uid: "uid-a" });
    const first = await post(handler, {
      action: "push", profileId: PID_A, passphrase: PASS_A, baseRevision: 0,
      data: { tasks: [{ id: "1", title: "مهمة", updatedAt: 1000 }] },
    });
    assert.equal(first.statusCode, 200);
    assert.equal(first.body.revision, 1);
    const stale = await post(handler, {
      action: "push", profileId: PID_A, passphrase: PASS_A, baseRevision: 0,
      data: { tasks: [{ id: "2", title: "أخرى", updatedAt: 1000 }] },
    });
    assert.equal(stale.statusCode, 409);
    assert.equal(stale.body.error, "stale_revision");
    assert.equal(stale.body.revision, 1);
    const mine = await post(handler, { action: "pull", profileId: PID_A, passphrase: PASS_A });
    assert.equal(mine.body.data.tasks.length, 1);
    assert.equal((await post(handler, {
      action: "push", profileId: PID_A, passphrase: PASS_A, baseRevision: 1,
      data: { tasks: [{ id: "2", title: "أخرى", updatedAt: 1000 }] },
    })).statusCode, 200);
    assert.equal((await post(handler, {
      action: "push", profileId: PID_A, passphrase: PASS_A, baseRevision: "x", data: {},
    })).statusCode, 400);
    // No baseRevision at all stays accepted (older clients).
    assert.equal((await post(handler, {
      action: "push", profileId: PID_A, passphrase: PASS_A, data: {},
    })).statusCode, 200);
  });

  await test("recovery code unlocks a reset exactly once", async () => {
    const handler = makeHandler(makeMockStore());
    await post(handler, { action: "register", profileId: PID_A, passphrase: PASS_A, uid: "uid-a" });
    assert.equal((await post(handler, {
      action: "setRecoveryCode", profileId: PID_A, passphrase: "wrong passphrase", recoveryCode: CODE_A,
    })).statusCode, 401);
    assert.equal((await post(handler, {
      action: "setRecoveryCode", profileId: PID_A, passphrase: PASS_A, recoveryCode: "short",
    })).statusCode, 400);
    assert.equal((await post(handler, {
      action: "setRecoveryCode", profileId: PID_A, passphrase: PASS_A, recoveryCode: CODE_A,
    })).statusCode, 200);
    await post(handler, {
      action: "push", profileId: PID_A, passphrase: PASS_A,
      data: { tasks: [{ id: "1", title: "مهمة", updatedAt: 1000 }] },
    });
    const wrong = await post(handler, {
      action: "reset", profileId: PID_A, recoveryCode: "ABCD-EFGH-JKMN-PQRS-TUVW-XYZ2-3456-789B",
    });
    assert.equal(wrong.statusCode, 401);
    assert.equal(wrong.body.error, "invalid_recovery_code");
    assert.equal((await post(handler, { action: "pull", profileId: PID_A, passphrase: PASS_A })).statusCode, 200);
    assert.equal((await post(handler, {
      action: "reset", profileId: PID_A, recoveryCode: CODE_A,
    })).statusCode, 200);
    assert.equal((await post(handler, { action: "pull", profileId: PID_A, passphrase: PASS_A })).statusCode, 401);
    // Single-use: the same code no longer works, and an unknown profile gets the
    // identical answer, so a wrong code never reveals whether the account exists.
    const reuse = await post(handler, { action: "reset", profileId: PID_A, recoveryCode: CODE_A });
    assert.equal(reuse.statusCode, 401);
    assert.equal(reuse.body.error, "invalid_recovery_code");
    const unknown = await post(handler, { action: "reset", profileId: UNKNOWN, recoveryCode: CODE_A });
    assert.equal(unknown.statusCode, 401);
    assert.deepEqual(unknown.body, reuse.body);
  });

  await test("reset is capped per account per day and per IP", async () => {
    const handler = makeHandler(makeMockStore());
    await post(handler, { action: "register", profileId: PID_A, passphrase: PASS_A, uid: "uid-a" });
    await post(handler, {
      action: "setRecoveryCode", profileId: PID_A, passphrase: PASS_A, recoveryCode: CODE_A,
    });
    for (let i = 0; i < realRate.RESET_DAILY_LIMIT; i += 1) {
      assert.equal((await post(handler, {
        action: "reset", profileId: PID_A, recoveryCode: "ABCD-EFGH-JKMN-PQRS-TUVW-XYZ2-3456-789B",
      })).statusCode, 401);
    }
    assert.equal((await post(handler, {
      action: "reset", profileId: PID_A, recoveryCode: "ABCD-EFGH-JKMN-PQRS-TUVW-XYZ2-3456-789B",
    })).statusCode, 429);
    const headers = { "x-forwarded-for": "203.0.113.9" };
    for (let i = 0; i < realRate.LIMITS.reset; i += 1) {
      const pid = `40000000-0000-4000-8000-0000000000${String(i).padStart(2, "0")}`;
      assert.equal((await post(handler, { action: "reset", profileId: pid, recoveryCode: CODE_A }, headers)).statusCode, 401);
    }
    assert.equal((await post(handler, {
      action: "reset", profileId: UNKNOWN, recoveryCode: CODE_A,
    }, headers)).statusCode, 429);
  });

  await test("orphaned snapshots are pruned only after two years", async () => {
    const now = Date.now();
    const oldOrphan = "focus-study/web-sync-50000000-0000-4000-8000-000000000001.json";
    const selected = real.selectOrphanSnapshots([
      { path: oldOrphan, uploadedAt: now - real.ORPHAN_RETENTION_MS - 1000 },
      { path: `focus-study/web-sync-${PID_A}.json`, uploadedAt: now - real.ORPHAN_RETENTION_MS - 1000 },
      { path: "focus-study/web-sync-60000000-0000-4000-8000-000000000002.json", uploadedAt: now - 1000 },
      { path: "focus-study/other.json", uploadedAt: 0 },
      { path: "focus-study/web-sync-70000000-0000-4000-8000-000000000003.json" },
    ], [PID_A], now);
    assert.deepEqual(selected, [oldOrphan]);
    const deleted = [];
    const pruned = await real.pruneOrphanedSnapshots(now, {
      listBlobs: async () => [{ path: oldOrphan, uploadedAt: now - real.ORPHAN_RETENTION_MS - 1000 }],
      deleteBlob: async (blobPath) => { deleted.push(blobPath); },
    });
    assert.equal(pruned, 1);
    assert.deepEqual(deleted, [oldOrphan]);
  });

  await test("audit log records security actions without secrets", async () => {
    const audit = require("../lib/sync-audit");
    audit.clear();
    const handler = makeHandler(makeMockStore());
    await post(handler, { action: "register", profileId: PID_A, passphrase: PASS_A, uid: "uid-a" });
    await post(handler, {
      action: "setRecoveryCode", profileId: PID_A, passphrase: PASS_A, recoveryCode: CODE_A,
    });
    await post(handler, { action: "reset", profileId: PID_A, recoveryCode: "short" });
    const events = audit.list();
    assert.ok(events.some((item) => item.event === "recovery_code_set" && item.ok === true));
    assert.ok(events.some((item) => item.event === "reset_failed" && item.ok === false));
    assert.equal(JSON.stringify(events).includes(PID_A), false);
    assert.equal(JSON.stringify(events).includes(CODE_A), false);
    assert.ok(events.every((item) => Object.keys(item).sort().join(",") === "at,event,ok"));
  });

  await test("only POST is accepted and every answer is no-store", async () => {
    const handler = makeHandler(makeMockStore());
    const res = makeRes();
    await handler({ method: "GET" }, res);
    assert.equal(res.statusCode, 405);
    const posted = await post(handler, { action: "pull", profileId: PID_A, passphrase: PASS_A });
    assert.equal(posted.headers["Cache-Control"], "no-store");
  });

  // ---- H1: end-to-end encryption (v2 envelopes) ----
  // A real AES-256-GCM envelope produced by Node crypto for the same key
  // derivation the Android/desktop clients use (see SyncCryptoTest).
  const V2_ENC = "AQIDBAUGBwgJCgsMvq1lqXvIeq45UsatXGawI04oXnKqMKRRcCvsUmKhWcJEGYJUy8Nc4iZqKGf3k5x4mTzAMppSrN18EQqCnXB3a6Xc8jTE28cd/zoO3Pcm6vwFfXJ0whGrl7+gpKJFV6Diq1nAiQ==";

  await test("v2 envelope passes cleanRecord opaquely and drops smuggled plaintext", async () => {
    const clean = real.normalizeSyncPayload({
      tasks: [{
        id: "42", updatedAt: 1000, v: 2, enc: V2_ENC,
        title: "must not be stored", notes: "secret note",
      }],
    });
    assert.equal(clean.tasks.length, 1);
    assert.deepEqual(Object.keys(clean.tasks[0]).sort(), ["enc", "id", "updatedAt", "v"]);
    assert.equal(clean.tasks[0].enc, V2_ENC);
    assert.equal(clean.tasks[0].title, undefined);
  });

  await test("v2 envelope with bad enc is dropped", async () => {
    const clean = real.normalizeSyncPayload({
      tasks: [
        { id: "a", updatedAt: 1000, v: 2, enc: "short" },
        { id: "b", updatedAt: 1000, v: 2, enc: "!!!not-base64!!!" },
        { id: "c", updatedAt: 1000, v: 2, enc: "x".repeat(9000) },
        { id: "d", updatedAt: 1000, v: 2 },
      ],
    });
    assert.equal(clean.tasks.length, 0);
  });

  await test("mergeSync keeps v2 records and LWW still decides by updatedAt", async () => {
    const stored = { revision: 1, updatedAt: 100, data: real.normalizeSyncPayload({
      tasks: [{ id: "1", updatedAt: 100, title: "old plaintext" }],
    }) };
    const merged = real.mergeSync(stored, {
      tasks: [{ id: "1", updatedAt: 200, v: 2, enc: V2_ENC }],
    }, 300);
    assert.equal(merged.data.tasks.length, 1);
    assert.equal(merged.data.tasks[0].v, 2);
    assert.equal(merged.data.tasks[0].enc, V2_ENC);
    // An older v2 record does not beat a newer plaintext one.
    const merged2 = real.mergeSync(merged, {
      tasks: [{ id: "1", updatedAt: 150, title: "stale plaintext" }],
    }, 400);
    assert.equal(merged2.data.tasks[0].v, 2);
  });

  await test("v2 envelope replaces v1 plaintext at an equal timestamp (migration)", async () => {
    const stored = { revision: 1, updatedAt: 100, data: real.normalizeSyncPayload({
      tasks: [{ id: "1", updatedAt: 100, title: "old plaintext" }],
    }) };
    const merged = real.mergeSync(stored, {
      tasks: [{ id: "1", updatedAt: 100, v: 2, enc: V2_ENC }],
    }, 300);
    assert.equal(merged.data.tasks.length, 1);
    assert.equal(merged.data.tasks[0].v, 2);
    // The reverse never happens: v1 at an equal timestamp does not downgrade v2.
    const merged2 = real.mergeSync(merged, {
      tasks: [{ id: "1", updatedAt: 100, title: "downgrade attempt" }],
    }, 400);
    assert.equal(merged2.data.tasks[0].v, 2);
  });

  await test("stripEncrypted removes v2 but keeps v1 and the revision", async () => {
    const snap = {
      revision: 5, updatedAt: 999,
      data: real.normalizeSyncPayload({
        tasks: [
          { id: "1", updatedAt: 100, v: 2, enc: V2_ENC },
          { id: "2", updatedAt: 100, title: "plain" },
        ],
      }),
    };
    const stripped = real.stripEncrypted(snap);
    assert.equal(stripped.revision, 5);
    assert.equal(stripped.data.tasks.length, 1);
    assert.equal(stripped.data.tasks[0].id, "2");
  });

  await test("API: v2 client sees envelopes, v1 client does not (pull and push)", async () => {
    const store = makeMockStore();
    const handler = makeHandler(store);
    const reg = await post(handler, { action: "register", profileId: PID_A, passphrase: PASS_A, uid: "uid-a" });
    assert.equal(reg.statusCode, 200);
    const pushed = await post(handler, {
      action: "push", profileId: PID_A, passphrase: PASS_A, syncVersion: 2,
      data: { tasks: [{ id: "42", updatedAt: 1000, v: 2, enc: V2_ENC }] },
    });
    assert.equal(pushed.statusCode, 200);
    assert.equal(pushed.body.data.tasks.length, 1);
    assert.equal(pushed.body.data.tasks[0].enc, V2_ENC);
    // v2 pull returns the envelope.
    const pulled2 = await post(handler, {
      action: "pull", profileId: PID_A, passphrase: PASS_A, syncVersion: 2,
    });
    assert.equal(pulled2.statusCode, 200);
    assert.equal(pulled2.body.data.tasks.length, 1);
    assert.equal(pulled2.body.data.tasks[0].v, 2);
    // v1 pull (no syncVersion) strips it - the record must not come back as plaintext.
    const pulled1 = await post(handler, {
      action: "pull", profileId: PID_A, passphrase: PASS_A,
    });
    assert.equal(pulled1.statusCode, 200);
    assert.equal(pulled1.body.data.tasks.length, 0);
    assert.equal(pulled1.body.revision, pulled2.body.revision);
    // v1 push response also strips the v2 record.
    const pushed1 = await post(handler, {
      action: "push", profileId: PID_A, passphrase: PASS_A,
      data: { tasks: [{ id: "9", updatedAt: 1001, title: "plain" }] },
    });
    assert.equal(pushed1.statusCode, 200);
    assert.equal(pushed1.body.data.tasks.length, 1);
    assert.equal(pushed1.body.data.tasks[0].id, "9");
  });

  // ---- M1 (H2): first sync registration requires uid ownership proof ----
  await test("first sync registration requires the owner install id (M1)", async () => {
    const store = makeMockStore();
    const handler = makeHandler(store);
    // No uid at all: forbidden.
    const noUid = await post(handler, {
      action: "register", profileId: PID_A, passphrase: PASS_A,
    });
    assert.equal(noUid.statusCode, 403);
    assert.equal(noUid.body.error, "profile_not_owner");
    // Wrong uid: forbidden.
    const wrongUid = await post(handler, {
      action: "register", profileId: PID_A, passphrase: PASS_A, uid: "uid-b",
    });
    assert.equal(wrongUid.statusCode, 403);
    assert.equal(wrongUid.body.error, "profile_not_owner");
    // The owner uid: allowed, and the account is now created.
    const ok = await post(handler, {
      action: "register", profileId: PID_A, passphrase: PASS_A, uid: "uid-a",
    });
    assert.equal(ok.statusCode, 200);
    // A second device with only the profile id cannot take it over afterwards:
    // the account exists, so only the current passphrase works.
    const takeover = await post(handler, {
      action: "register", profileId: PID_A, passphrase: PASS_B, uid: "uid-b",
    });
    assert.equal(takeover.statusCode, 401);
  });

  // ---- P-02: sync account deletion ----
  await test("sync delete removes the snapshot and the account (P-02)", async () => {
    const store = makeMockStore();
    const handler = makeHandler(store);
    await post(handler, {
      action: "register", profileId: PID_A, passphrase: PASS_A, uid: "uid-a",
    });
    const pushed = await post(handler, {
      action: "push", profileId: PID_A, passphrase: PASS_A,
      data: { tasks: [{ id: "1", updatedAt: 1000, title: "مهمة" }] },
    });
    assert.equal(pushed.statusCode, 200);
    // Wrong passphrase: nothing is deleted.
    const wrong = await post(handler, {
      action: "delete", profileId: PID_A, passphrase: "wrong passphrase",
    });
    assert.equal(wrong.statusCode, 401);
    const stillThere = await post(handler, {
      action: "pull", profileId: PID_A, passphrase: PASS_A,
    });
    assert.equal(stillThere.statusCode, 200);
    // Right passphrase: snapshot + account are gone.
    const deleted = await post(handler, {
      action: "delete", profileId: PID_A, passphrase: PASS_A,
    });
    assert.equal(deleted.statusCode, 200);
    assert.equal(deleted.body.ok, true);
    const gone = await post(handler, {
      action: "pull", profileId: PID_A, passphrase: PASS_A,
    });
    assert.equal(gone.statusCode, 401);
    // Re-registration after deletion works (fresh account, same owner uid).
    const again = await post(handler, {
      action: "register", profileId: PID_A, passphrase: PASS_A, uid: "uid-a",
    });
    assert.equal(again.statusCode, 200);
  });

  await test("encrypted-only kinds (goals, events, exams, skills, notes) refuse plaintext", async () => {
    const enc = "QUJD".repeat(16);
    const clean = real.normalizeSyncPayload({
      notes: [
        { id: "n1", text: "plaintext note", title: "x", updatedAt: 10 },
        { id: "n2", v: 2, enc, updatedAt: 11 },
        { id: "n3", deleted: true, updatedAt: 12 },
        { id: "n4", v: 2, enc: "QUJD".repeat(11000), updatedAt: 13 },
      ],
      goals: [{ id: "g1", title: "plaintext goal", updatedAt: 10 }, { id: "g2", v: 2, enc, updatedAt: 10 }],
      events: [{ id: "e1", title: "x", updatedAt: 1 }],
      exams: [{ id: "x1", v: 2, enc, updatedAt: 5 }],
      skills: [{ id: "s1", name: "x", updatedAt: 1 }],
    });
    assert.deepEqual(clean.notes.map((r) => r.id).sort(), ["n2", "n3"]);
    assert.equal(clean.notes.find((r) => r.id === "n2").enc, enc);
    assert.equal(clean.notes.find((r) => r.id === "n1"), undefined);
    assert.deepEqual(clean.goals.map((r) => r.id), ["g2"]);
    assert.equal(clean.events.length, 0);
    assert.equal(clean.exams.length, 1);
    assert.equal(clean.skills.length, 0);
    const merged = real.mergeSync({ data: clean }, { notes: [{ id: "n2", v: 2, enc, updatedAt: 20 }] }, 99);
    assert.equal(merged.data.notes.find((r) => r.id === "n2").updatedAt, 20);
  });

  await test("prayerLog: encrypted-only, kept when an older client pushes without it, 5 years fit", async () => {
    const enc = "QUJD".repeat(16);
    assert.ok(real.COLLECTIONS.includes("prayerLog"));
    assert.ok(real.ENCRYPTED_ONLY.has("prayerLog"));
    const clean = real.normalizeSyncPayload({
      prayerLog: [
        { id: "2026-12-07", day: "2026-12-07", log: "fajr:on_time:1", updatedAt: 10 },
        { id: "2026-12-08", v: 2, enc, updatedAt: 11 },
        { id: "2026-12-06", deleted: true, updatedAt: 12 },
      ],
    });
    assert.deepEqual(clean.prayerLog.map((r) => r.id).sort(), ["2026-12-06", "2026-12-08"]);
    assert.equal(clean.prayerLog.find((r) => r.id === "2026-12-07"), undefined);
    // An older client (0.34.0 / 0.35.x) never sends the kind: the stored prayer records must survive its push.
    const stored = { data: clean, revision: 3 };
    const fromOld = real.mergeSync(stored, { tasks: [{ id: "1", v: 2, enc, updatedAt: 50 }], notes: [] }, 100);
    assert.deepEqual(fromOld.data.prayerLog.map((r) => r.id).sort(), ["2026-12-06", "2026-12-08"]);
    assert.equal(fromOld.data.tasks.length, 1);
    // An older client pulling gets the kind it does not know as an extra key: it must be ignorable, never required.
    assert.ok(Object.keys(fromOld.data).includes("prayerLog"));
    // 5 years of days fit under the per-kind cap.
    const days = [];
    for (let i = 0; i < 365 * 5; i++) days.push({ id: "d" + String(i).padStart(5, "0"), v: 2, enc, updatedAt: 1000 + i });
    const big = real.normalizeSyncPayload({ prayerLog: days });
    assert.equal(big.prayerLog.length, 365 * 5);
    assert.ok(365 * 5 <= real.MAX_RECORDS);
  });

  console.log(`sync tests: ${passed} passed`);
}

main().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
