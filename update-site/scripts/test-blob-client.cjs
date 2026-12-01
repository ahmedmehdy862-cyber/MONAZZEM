const assert = require("node:assert");
const http = require("node:http");
const { signV4, r2Config, presignPut } = require("../lib/blob-client");

// Known answer from the AWS S3 SigV4 documentation (GET object with Range header).
const auth = signV4({
  method: "GET", path: "/test.txt", query: {},
  headers: {
    host: "examplebucket.s3.amazonaws.com", range: "bytes=0-9",
    "x-amz-content-sha256": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
    "x-amz-date": "20130524T000000Z",
  },
  payloadHash: "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
  amzDate: "20130524T000000Z", region: "us-east-1", service: "s3",
  accessKeyId: "AKIAIOSFODNN7EXAMPLE", secretAccessKey: "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY",
});
assert.ok(auth.endsWith("Signature=f0e8bdb87c964420e857bd35b5d6ed310bd44f0170aba48dd91039c6036bdb41"), auth);

// Backblaze B2 settings resolve to a path-style config with the region taken from the endpoint.
const b2 = r2Config({ B2_ENDPOINT: "s3.us-west-004.backblazeb2.com/", B2_BUCKET: "bk", B2_KEY_ID: "k", B2_APP_KEY: "s" });
assert.equal(b2.endpoint, "https://s3.us-west-004.backblazeb2.com");
assert.equal(b2.region, "us-west-004");
assert.equal(b2.bucket, "bk");
assert.equal(r2Config({ R2_ACCOUNT_ID: "a", R2_ACCESS_KEY_ID: "k", R2_SECRET_ACCESS_KEY: "s", R2_BUCKET: "b" }).region, "auto");
assert.equal(r2Config({ B2_BUCKET: "bk" }), null);

process.env.B2_ENDPOINT = "s3.us-west-004.backblazeb2.com"; process.env.B2_BUCKET = "bk"; process.env.B2_KEY_ID = "k"; process.env.B2_APP_KEY = "s";
const presigned = presignPut("a/b c.jpg", { expiresSec: 60, now: new Date("2026-01-02T03:04:05Z") });
assert.ok(presigned.startsWith("https://s3.us-west-004.backblazeb2.com/bk/a/b%20c.jpg?X-Amz-Algorithm=AWS4-HMAC-SHA256"), presigned);
assert.ok(presigned.includes("X-Amz-Date=20260102T030405Z") && presigned.includes("X-Amz-Expires=60") && /X-Amz-Signature=[0-9a-f]{64}$/.test(presigned), presigned);
for (const k of ["B2_ENDPOINT", "B2_BUCKET", "B2_KEY_ID", "B2_APP_KEY"]) delete process.env[k];

(async () => {
  const objects = new Map();
  const seen = { get: 0, put: 0, list: 0, del: 0, badAuth: 0 };
  const server = http.createServer((req, res) => {
    if (!/^AWS4-HMAC-SHA256 Credential=KEY\/\d{8}\/auto\/s3\/aws4_request, SignedHeaders=.*content-type|SignedHeaders=host;x-amz-content-sha256;x-amz-date/.test(req.headers.authorization || "")) seen.badAuth += 1;
    const url = new URL(req.url, "http://x");
    const key = decodeURIComponent(url.pathname.replace(/^\/bucket\/?/, ""));
    const chunks = [];
    req.on("data", (c) => chunks.push(c));
    req.on("end", () => {
      if (req.method === "PUT") { seen.put += 1; objects.set(key, Buffer.concat(chunks).toString()); res.writeHead(200).end(); }
      else if (req.method === "DELETE") { seen.del += 1; objects.delete(key); res.writeHead(204).end(); }
      else if (url.searchParams.get("list-type") === "2") {
        seen.list += 1;
        const prefix = url.searchParams.get("prefix") || "";
        const rows = [...objects.keys()].filter((k) => k.startsWith(prefix))
          .map((k) => `<Contents><Key>${k}</Key><LastModified>2026-01-02T03:04:05.000Z</LastModified></Contents>`).join("");
        res.writeHead(200).end(`<ListBucketResult><IsTruncated>false</IsTruncated>${rows}</ListBucketResult>`);
      } else {
        seen.get += 1;
        if (!objects.has(key)) return res.writeHead(404).end();
        res.writeHead(200).end(objects.get(key));
      }
    });
  });
  await new Promise((resolve) => server.listen(0, resolve));
  Object.assign(process.env, {
    R2_ACCOUNT_ID: "acct", R2_ACCESS_KEY_ID: "KEY", R2_SECRET_ACCESS_KEY: "SECRET", R2_BUCKET: "bucket",
    R2_ENDPOINT: `http://127.0.0.1:${server.address().port}`,
  });
  const blob = require("../lib/blob-client");
  assert.equal(blob.useR2(), true);
  assert.equal(await blob.get("focus-study/a.json", {}), null);
  await blob.put("focus-study/a.json", JSON.stringify({ n: 1 }), { contentType: "application/json" });
  const read = await blob.get("focus-study/a.json", {});
  assert.deepEqual(JSON.parse(await new Response(read.stream).text()), { n: 1 });
  // Cache: second read inside the window costs no request; a write refreshes it.
  const before = seen.get;
  await blob.get("focus-study/a.json", { cacheMs: 5000 });
  const afterFirst = seen.get;
  const cached = await blob.get("focus-study/a.json", { cacheMs: 5000 });
  assert.equal(seen.get, afterFirst);
  assert.equal(afterFirst, before + 1);
  assert.deepEqual(JSON.parse(await new Response(cached.stream).text()), { n: 1 });
  await blob.put("focus-study/a.json", JSON.stringify({ n: 2 }), { contentType: "application/json" });
  const refreshed = await blob.get("focus-study/a.json", { cacheMs: 5000 });
  assert.deepEqual(JSON.parse(await new Response(refreshed.stream).text()), { n: 2 });
  await blob.put("focus-study/web-sync-x.json", "{}", {});
  const listed = await blob.list({ prefix: "focus-study/web-sync-" });
  assert.deepEqual(listed.blobs.map((b) => b.pathname), ["focus-study/web-sync-x.json"]);
  await blob.del("focus-study/a.json", {});
  assert.equal(await blob.get("focus-study/a.json", {}), null);
  assert.equal(seen.badAuth, 0);
  server.close();
  console.log("blob-client tests passed");
})().catch((e) => { console.error(e); process.exit(1); });
