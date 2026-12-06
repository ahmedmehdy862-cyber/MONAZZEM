const assert = require("node:assert");
const { createLoginLimiter, keyOf } = require("../lib/login-limiter");

function memoryStore() {
  let data = {};
  return { reads: 0, writes: 0, async read() { this.reads += 1; return JSON.parse(JSON.stringify(data)); }, async write(v) { this.writes += 1; data = JSON.parse(JSON.stringify(v)); }, raw: () => data };
}

(async () => {
  const store = memoryStore();
  const t0 = 1_000_000;
  // Two "instances" sharing one store see the same count.
  const a = createLoginLimiter({ store, addressLimit: 3, globalLimit: 5 });
  const b = createLoginLimiter({ store, addressLimit: 3, globalLimit: 5 });
  for (let i = 0; i < 3; i += 1) await a.recordFailure("1.2.3.4", t0 + i);
  assert.equal((await b.check("1.2.3.4", t0 + 10)).allowed, false);
  assert.equal((await b.check("5.6.7.8", t0 + 10)).allowed, true);
  assert.ok((await b.check("1.2.3.4", t0 + 10)).retryAfter > 0);
  // Stored data holds only a hash, never the address.
  assert.ok(!JSON.stringify(store.raw()).includes("1.2.3.4"));
  assert.ok(store.raw()[keyOf("1.2.3.4")]);
  // The window expires.
  assert.equal((await b.check("1.2.3.4", t0 + 16 * 60 * 1000)).allowed, true);
  // Many different addresses hit the global cap.
  const c = createLoginLimiter({ store: memoryStore(), addressLimit: 3, globalLimit: 5 });
  for (let i = 0; i < 5; i += 1) await c.recordFailure(`10.0.0.${i}`, t0);
  assert.equal((await c.check("10.0.0.99", t0 + 1)).allowed, false);
  // A success clears that address.
  const d = createLoginLimiter({ store: memoryStore(), addressLimit: 3, globalLimit: 50 });
  await d.recordFailure("9.9.9.9", t0); await d.recordFailure("9.9.9.9", t0);
  await d.recordSuccess("9.9.9.9", t0);
  assert.equal((await d.check("9.9.9.9", t0)).allowed, true);
  // A broken store falls back to this instance's own counters and never throws.
  const broken = { async read() { throw new Error("down"); }, async write() { throw new Error("down"); } };
  const e = createLoginLimiter({ store: broken, addressLimit: 2, globalLimit: 50 });
  await e.recordFailure("7.7.7.7", t0); await e.recordFailure("7.7.7.7", t0);
  assert.equal((await e.check("7.7.7.7", t0 + 1)).allowed, false);
  console.log("login limiter ok");
})().catch((error) => { console.error(error); process.exit(1); });
