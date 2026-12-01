/**
 * One storage facade for every JSON record the server keeps.
 *
 * - When R2_ACCOUNT_ID, R2_ACCESS_KEY_ID, R2_SECRET_ACCESS_KEY and R2_BUCKET are all set, records
 *   live in that Cloudflare R2 bucket (S3 API, signed with AWS Signature V4, no extra dependency).
 * - Otherwise the calls go to @vercel/blob exactly as before, so nothing changes until the
 *   environment variables are set.
 *
 * The exported functions keep the @vercel/blob shape the stores already use:
 *   get(path, opts)  -> { statusCode: 200, stream } or null when the object does not exist
 *   put(path, body, opts), del(path, opts), list({ prefix }) -> { blobs: [{ pathname, uploadedAt }] }
 *
 * `opts.cacheMs` (R2 only) keeps a read in memory for a short time inside one server instance.
 * Writes and deletes through this module refresh or drop that entry, so a single instance never
 * serves its own stale data. Another warm instance can lag by at most `cacheMs`. Use it only for
 * records that tolerate that (users, messages, sound choices), never for sync snapshots.
 *
 * This module holds no secrets: it only reads environment variables.
 */
const crypto = require("node:crypto");

const REGION = "auto";
const SERVICE = "s3";

/**
 * Any S3-compatible bucket. Names tried in order, so one deployment uses one family:
 *   S3_ENDPOINT / S3_REGION / S3_BUCKET / S3_ACCESS_KEY_ID / S3_SECRET_ACCESS_KEY  (generic)
 *   B2_ENDPOINT / B2_REGION / B2_BUCKET / B2_KEY_ID / B2_APP_KEY                    (Backblaze B2)
 *   R2_ACCOUNT_ID (or R2_ENDPOINT) / R2_BUCKET / R2_ACCESS_KEY_ID / R2_SECRET_ACCESS_KEY (Cloudflare R2)
 * Requests are path-style: https://<endpoint>/<bucket>/<key>.
 */
function r2Config(env = process.env) {
  const pick = (...names) => {
    for (const n of names) {
      const v = String(env[n] || "").trim();
      if (v) return v;
    }
    return "";
  };
  const accessKeyId = pick("S3_ACCESS_KEY_ID", "B2_KEY_ID", "R2_ACCESS_KEY_ID");
  const secretAccessKey = pick("S3_SECRET_ACCESS_KEY", "B2_APP_KEY", "R2_SECRET_ACCESS_KEY");
  const bucket = pick("S3_BUCKET", "B2_BUCKET", "R2_BUCKET");
  const accountId = pick("R2_ACCOUNT_ID");
  let endpoint = pick("S3_ENDPOINT", "B2_ENDPOINT", "R2_ENDPOINT");
  if (!endpoint && accountId) endpoint = `https://${accountId}.r2.cloudflarestorage.com`;
  if (!accessKeyId || !secretAccessKey || !bucket || !endpoint) return null;
  if (!/^https?:\/\//i.test(endpoint)) endpoint = `https://${endpoint}`;
  endpoint = endpoint.replace(/\/+$/, "");
  const region = pick("S3_REGION", "B2_REGION") || (accountId ? REGION : regionFromEndpoint(endpoint));
  return { accountId, accessKeyId, secretAccessKey, bucket, endpoint, region };
}

/** s3.us-west-004.backblazeb2.com -> us-west-004; anything else -> "auto". */
function regionFromEndpoint(endpoint) {
  const m = /^https?:\/\/s3\.([a-z0-9-]+)\.backblazeb2\.com/i.exec(endpoint);
  return m ? m[1] : REGION;
}

function useR2() {
  return r2Config() !== null;
}

/** True when some storage backend is configured (R2, or a Vercel Blob token). */
function storageEnabled() {
  return useR2() || Boolean(process.env.BLOB_READ_WRITE_TOKEN || process.env.PRIVATE_READ_WRITE_TOKEN);
}

const sha256Hex = (data) => crypto.createHash("sha256").update(data).digest("hex");
const hmac = (key, data) => crypto.createHmac("sha256", key).update(data).digest();

function uriEncode(value, encodeSlash) {
  let out = "";
  for (const byte of Buffer.from(String(value), "utf8")) {
    const ch = String.fromCharCode(byte);
    if (/[A-Za-z0-9_.~-]/.test(ch) || (ch === "/" && !encodeSlash)) out += ch;
    else out += "%" + byte.toString(16).toUpperCase().padStart(2, "0");
  }
  return out;
}

/**
 * AWS Signature V4. `headers` must include host and every header that should be signed.
 * Returns the Authorization header value. Exported for the known-answer test.
 */
function signV4({ method, path, query = {}, headers, payloadHash, amzDate, region, service, accessKeyId, secretAccessKey }) {
  const dateStamp = amzDate.slice(0, 8);
  const names = Object.keys(headers).map((name) => name.toLowerCase()).sort();
  const lowered = {};
  for (const [name, value] of Object.entries(headers)) lowered[name.toLowerCase()] = String(value).trim().replace(/\s+/g, " ");
  const canonicalHeaders = names.map((name) => `${name}:${lowered[name]}\n`).join("");
  const signedHeaders = names.join(";");
  const canonicalQuery = Object.keys(query).sort()
    .map((key) => `${uriEncode(key, true)}=${uriEncode(query[key], true)}`).join("&");
  const canonicalRequest = [method, path, canonicalQuery, canonicalHeaders, signedHeaders, payloadHash].join("\n");
  const scope = `${dateStamp}/${region}/${service}/aws4_request`;
  const stringToSign = ["AWS4-HMAC-SHA256", amzDate, scope, sha256Hex(canonicalRequest)].join("\n");
  const kDate = hmac("AWS4" + secretAccessKey, dateStamp);
  const kRegion = hmac(kDate, region);
  const kService = hmac(kRegion, service);
  const kSigning = hmac(kService, "aws4_request");
  const signature = crypto.createHmac("sha256", kSigning).update(stringToSign).digest("hex");
  return `AWS4-HMAC-SHA256 Credential=${accessKeyId}/${scope}, SignedHeaders=${signedHeaders}, Signature=${signature}`;
}

function amzNow(now = Date.now()) {
  return new Date(now).toISOString().replace(/[:-]|\.\d{3}/g, "");
}

async function r2Request(method, key, { query = {}, body, contentType } = {}) {
  const cfg = r2Config();
  const url = new URL(cfg.endpoint);
  const objectPath = "/" + uriEncode(cfg.bucket, true) + (key ? "/" + uriEncode(key, false) : "");
  const payload = body === undefined ? "" : body;
  const payloadHash = sha256Hex(payload);
  const amzDate = amzNow();
  const headers = {
    host: url.host,
    "x-amz-content-sha256": payloadHash,
    "x-amz-date": amzDate,
  };
  if (contentType) headers["content-type"] = contentType;
  headers.authorization = signV4({
    method, path: objectPath, query, headers: { ...headers }, payloadHash, amzDate,
    region: cfg.region, service: SERVICE, accessKeyId: cfg.accessKeyId, secretAccessKey: cfg.secretAccessKey,
  });
  const search = Object.keys(query).sort()
    .map((name) => `${uriEncode(name, true)}=${uriEncode(query[name], true)}`).join("&");
  const { host, ...sendHeaders } = headers;
  return fetch(`${url.protocol}//${url.host}${objectPath}${search ? "?" + search : ""}`, {
    method,
    headers: sendHeaders,
    body: body === undefined ? undefined : body,
  });
}

const cache = new Map();
const CACHE_LIMIT = 200;

function cacheGet(path) {
  const hit = cache.get(path);
  if (!hit) return undefined;
  if (hit.expires < Date.now()) { cache.delete(path); return undefined; }
  return hit.text;
}

function cacheSet(path, text, ttlMs) {
  if (!ttlMs || ttlMs <= 0) { cache.delete(path); return; }
  if (cache.size >= CACHE_LIMIT) cache.delete(cache.keys().next().value);
  cache.set(path, { text, expires: Date.now() + ttlMs });
}

function streamOf(text) {
  return new Response(text).body;
}

async function get(path, opts = {}) {
  if (!useR2()) {
    const blob = require("@vercel/blob");
    return blob.get(path, opts);
  }
  const ttl = Number(opts.cacheMs) || 0;
  if (ttl > 0) {
    const cached = cacheGet(path);
    if (cached !== undefined) return cached === null ? null : { statusCode: 200, stream: streamOf(cached) };
  }
  const response = await r2Request("GET", path);
  if (response.status === 404) {
    if (ttl > 0) cacheSet(path, null, ttl);
    return null;
  }
  if (!response.ok) throw new Error(`r2_get_${response.status}`);
  const text = await response.text();
  if (ttl > 0) cacheSet(path, text, ttl);
  return { statusCode: 200, stream: streamOf(text) };
}

async function put(path, body, opts = {}) {
  if (!useR2()) {
    const blob = require("@vercel/blob");
    return blob.put(path, body, opts);
  }
  const data = typeof body === "string" ? body : Buffer.from(body);
  const response = await r2Request("PUT", path, {
    body: data,
    contentType: opts.contentType || "application/octet-stream",
  });
  if (!response.ok) throw new Error(`r2_put_${response.status}`);
  const hit = cache.get(path);
  if (typeof body === "string" && hit && hit.expires > Date.now()) hit.text = body;
  else cache.delete(path);
  return { pathname: path };
}

async function del(path, opts = {}) {
  if (!useR2()) {
    const blob = require("@vercel/blob");
    return blob.del(path, opts);
  }
  const response = await r2Request("DELETE", path);
  if (!response.ok && response.status !== 404) throw new Error(`r2_delete_${response.status}`);
  cache.delete(path);
}

async function list(opts = {}) {
  if (!useR2()) {
    const blob = require("@vercel/blob");
    return blob.list(opts);
  }
  const blobs = [];
  let token = "";
  for (let page = 0; page < 20; page += 1) {
    const query = { "list-type": "2", prefix: opts.prefix || "" };
    if (token) query["continuation-token"] = token;
    const response = await r2Request("GET", "", { query });
    if (!response.ok) throw new Error(`r2_list_${response.status}`);
    const xml = await response.text();
    for (const match of xml.matchAll(/<Contents>([\s\S]*?)<\/Contents>/g)) {
      const key = /<Key>([\s\S]*?)<\/Key>/.exec(match[1]);
      const modified = /<LastModified>([\s\S]*?)<\/LastModified>/.exec(match[1]);
      if (key) blobs.push({ pathname: decodeXml(key[1]), uploadedAt: modified ? modified[1] : new Date(0).toISOString() });
    }
    const next = /<NextContinuationToken>([\s\S]*?)<\/NextContinuationToken>/.exec(xml);
    if (!next || !/<IsTruncated>true<\/IsTruncated>/.test(xml)) break;
    token = decodeXml(next[1]);
  }
  return { blobs };
}

function decodeXml(text) {
  return String(text).replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&quot;/g, '"')
    .replace(/&apos;/g, "'").replace(/&amp;/g, "&");
}

function clearCache() { cache.clear(); }

/**
 * Pre-signed PUT URL (SigV4 query auth) so a client can upload one object straight to the bucket.
 * Valid for `expiresSec` seconds; the signature binds method, path and host only.
 */
function presignPut(key, { expiresSec = 900, now = new Date() } = {}) {
  const cfg = r2Config();
  if (!cfg) throw new Error("storage_not_configured");
  const url = new URL(cfg.endpoint);
  const amzDate = now.toISOString().replace(/[:-]|\.\d{3}/g, "");
  const dateStamp = amzDate.slice(0, 8);
  const scope = `${dateStamp}/${cfg.region}/${SERVICE}/aws4_request`;
  const objectPath = "/" + uriEncode(cfg.bucket, true) + "/" + uriEncode(key, false);
  const query = {
    "X-Amz-Algorithm": "AWS4-HMAC-SHA256",
    "X-Amz-Credential": `${cfg.accessKeyId}/${scope}`,
    "X-Amz-Date": amzDate,
    "X-Amz-Expires": String(Math.max(1, Math.min(expiresSec, 3600))),
    "X-Amz-SignedHeaders": "host",
  };
  const canonicalQuery = Object.keys(query).sort()
    .map((name) => `${uriEncode(name, true)}=${uriEncode(query[name], true)}`).join("&");
  const canonicalRequest = ["PUT", objectPath, canonicalQuery, `host:${url.host}\n`, "host", "UNSIGNED-PAYLOAD"].join("\n");
  const stringToSign = ["AWS4-HMAC-SHA256", amzDate, scope, sha256Hex(canonicalRequest)].join("\n");
  const kSigning = hmac(hmac(hmac(hmac("AWS4" + cfg.secretAccessKey, dateStamp), cfg.region), SERVICE), "aws4_request");
  const signature = crypto.createHmac("sha256", kSigning).update(stringToSign).digest("hex");
  return `${url.protocol}//${url.host}${objectPath}?${canonicalQuery}&X-Amz-Signature=${signature}`;
}

module.exports = { get, put, del, list, presignPut, useR2, storageEnabled, r2Config, signV4, clearCache };
