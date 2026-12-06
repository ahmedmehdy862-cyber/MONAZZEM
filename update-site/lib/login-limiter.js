/**
 * Admin login limiter that survives cold starts and is shared by every server instance.
 *
 * Failed attempts are counted per caller address (hashed) and across all callers, in the same
 * private storage as the other records. Storage errors never block a login: the limiter then
 * falls back to counters in this instance only. The count is a read-modify-write on a small
 * file, so two simultaneous failures can lose one count; that is acceptable for a limiter that
 * only has to make guessing slow, and the password and second factor remain the real controls.
 * Nothing stored contains a password, a username or a readable address.
 */
const crypto = require("node:crypto");

const PATH = "focus-study/admin-login-attempts.json";
const WINDOW_MS = 15 * 60 * 1000;
const ADDRESS_LIMIT = 8;
const GLOBAL_LIMIT = 60;
const GLOBAL_KEY = "all";
const MAX_KEYS = 500;

function keyOf(address) {
  return crypto.createHash("sha256").update(String(address || "unknown")).digest("hex").slice(0, 16);
}

function defaultStore() {
  return {
    async read() {
      const { get, storageEnabled } = require("./blob-client");
      if (!storageEnabled()) return null;
      const { storageToken } = require("./blob-access");
      const result = await get(PATH, { access: "private", token: storageToken("private"), useCache: false });
      if (result?.statusCode === 200 && result.stream) return JSON.parse(await new Response(result.stream).text());
      return {};
    },
    async write(value) {
      const { put, storageEnabled } = require("./blob-client");
      if (!storageEnabled()) return;
      const { storageToken } = require("./blob-access");
      await put(PATH, JSON.stringify(value), {
        access: "private", token: storageToken("private"), addRandomSuffix: false, allowOverwrite: true,
        contentType: "application/json; charset=utf-8", cacheControlMaxAge: 0,
      });
    },
  };
}

function createLoginLimiter({ store = defaultStore(), addressLimit = ADDRESS_LIMIT, globalLimit = GLOBAL_LIMIT, windowMs = WINDOW_MS } = {}) {
  const memory = {};

  async function load(now) {
    let state = null;
    try { state = await store.read(); } catch { state = null; }
    const base = state && typeof state === "object" ? state : memory;
    for (const key of Object.keys(base)) if (!base[key] || base[key].until <= now) delete base[key];
    return base;
  }

  async function save(state) {
    Object.assign(memory, state);
    const keys = Object.keys(state);
    if (keys.length > MAX_KEYS) {
      keys.sort((a, b) => state[a].until - state[b].until).slice(0, keys.length - MAX_KEYS).forEach((k) => delete state[k]);
    }
    try { await store.write(state); } catch { /* the in-instance copy still counts */ }
  }

  return {
    /** Is this caller allowed to try a password right now? */
    async check(address, now = Date.now()) {
      const state = await load(now);
      const mine = state[keyOf(address)];
      const all = state[GLOBAL_KEY];
      const blocked = (mine && mine.count >= addressLimit) || (all && all.count >= globalLimit);
      if (!blocked) return { allowed: true, retryAfter: 0 };
      const until = Math.max(mine && mine.count >= addressLimit ? mine.until : 0, all && all.count >= globalLimit ? all.until : 0);
      return { allowed: false, retryAfter: Math.max(1, Math.ceil((until - now) / 1000)) };
    },
    async recordFailure(address, now = Date.now()) {
      const state = await load(now);
      for (const [key, until] of [[keyOf(address), now + windowMs], [GLOBAL_KEY, now + windowMs]]) {
        const current = state[key];
        state[key] = { count: (current ? current.count : 0) + 1, until: current ? current.until : until };
      }
      await save(state);
    },
    async recordSuccess(address, now = Date.now()) {
      const state = await load(now);
      const key = keyOf(address);
      if (!state[key]) return;
      delete state[key];
      delete memory[key];
      await save(state);
    },
  };
}

module.exports = { createLoginLimiter, keyOf, PATH, ADDRESS_LIMIT, GLOBAL_LIMIT, WINDOW_MS };
