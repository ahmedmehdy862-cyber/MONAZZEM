package com.focusstudy.poc

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Opt-in account pairing over the existing Vercel Blob endpoint.
 *
 * The key is the server-issued [UserIdentity.profileId]; a display name, install id, device id or
 * push token is never used or sent as an account key. The passphrase is sent only in the request
 * body and is not persisted on the device. Pairing, push and pull are all opt-in.
 *
 * H1 - end-to-end encryption (audit 11.1): since 0.35.0 every pushed record travels as a
 * versioned v2 envelope ({id, updatedAt, v:2, enc}) encrypted with AES-256-GCM under a key
 * derived from the sync passphrase ([SyncCrypto]); the server stores ciphertext only and
 * merges on the plaintext id/updatedAt. Old plaintext (v1) records are still read, so
 * published 0.34.0 clients keep working, and losing the passphrase means the synced copy
 * can never be recovered - there is no server recovery.
 */
internal object SyncAccount {

    internal enum class Result {
        SUCCESS, INVALID_PASSPHRASE, PROFILE_NOT_READY, NETWORK_ERROR, REJECTED,
        /** A `baseRevision` push lost to a concurrent writer (409 `stale_revision`). */
        STALE_REVISION,
        /** The server is throttling this account/caller (429). */
        RATE_LIMITED,
        /**
         * The passphrase itself changed on the server, but the re-seal push could not
         * complete. The stored secret is already the new one; the push is left pending
         * and completes on the next sync.
         */
        CHANGED_NEEDS_RESYNC,
    }

    /** The outcome of an activation, plus whether the account was created by this call. */
    internal data class RegisterOutcome(val result: Result, val created: Boolean)

    /** Re-seal attempts after a passphrase change before giving up (design §2.2, Option A). */
    private const val MAX_RESEAL_ATTEMPTS = 3

    /**
     * HTTP failures are not all network failures: a 401/403 means the passphrase (or the
     * profile) was rejected — retrying the same secret will never succeed — while a timeout,
     * a 429 or a 503 is transient and worth retrying. `TeamMessages.request` used to throw a
     * plain message for every non-2xx, so a wrong passphrase surfaced as "no connection".
     */
    internal fun resultFor(error: Exception): Result {
        val status = (error as? HttpStatusException)?.status
        return when (status) {
            400, 401, 403 -> Result.REJECTED
            409 -> Result.STALE_REVISION
            429 -> Result.RATE_LIMITED
            else -> Result.NETWORK_ERROR
        }
    }

    suspend fun register(context: Context, passphrase: String): RegisterOutcome = withContext(Dispatchers.IO) {
        if (!SyncPassphrase.isValid(passphrase)) return@withContext RegisterOutcome(Result.INVALID_PASSPHRASE, false)
        val profileId = UserIdentity.profileId(context)
        if (profileId.isBlank()) return@withContext RegisterOutcome(Result.PROFILE_NOT_READY, false)
        if (!UserIdentity.isValidProfileId(profileId)) return@withContext RegisterOutcome(Result.PROFILE_NOT_READY, false)

        // Idempotent activation: the server requires `currentPassphrase` whenever the
        // account already exists, and this client never sends anything else — so a second
        // device (or a repeated tap) joins with the same secret instead of failing with 401
        // even when the passphrase is right. Changing the passphrase is a separate flow
        // ([changePassphrase]) that sends a different current value.
        // M1 (H2): first registration must prove ownership of the profile id — the
        // server checks that this install id owns it in the user registry, so
        // knowing the profile id alone can no longer register the account.
        val uid = UserIdentity.id(context)
        val payload = JSONObject()
            .put("action", "register")
            .put("profileId", profileId)
            .put("passphrase", passphrase)
            .put("currentPassphrase", passphrase)
            .put("uid", uid)
        val response = try {
            TeamMessages.request("${TeamMessages.BASE}/api/sync", "POST", payload.toString())
        } catch (error: Exception) {
            return@withContext RegisterOutcome(resultFor(error), false)
        }
        val json = runCatching { JSONObject(response) }.getOrNull()
        val ok = json?.optBoolean("ok") ?: false
        // `created` tells the screen whether this was the first activation, so it shows
        // the one-time recovery code only then.
        val outcome = RegisterOutcome(if (ok) Result.SUCCESS else Result.REJECTED, json?.optBoolean("created") ?: false)
        android.util.Log.d("SyncAccount", "register result=${outcome.result} created=${outcome.created} autoEnabled=${AutoSync.isEnabled(context)}")
        if (outcome.result == Result.SUCCESS && outcome.created) {
            // v36 sync fix (contract §3): first activation pushes this device's
            // local data once — the pre-fix register() pushed nothing, so a
            // fresh device's tasks sat local until an edit or a manual upload.
            // If auto-sync is already on, push right away (pull first, §2);
            // otherwise the pending push fires the moment the user enables it.
            AutoSyncState.get(context).pendingPush = true
            if (AutoSync.isEnabled(context)) AutoSync.requestSyncNow(context)
        }
        outcome
    }

    /**
     * Passphrase change, design §2.2 Option A: pull with the current secret (validates it
     * and reads the base revision), change the auth hash on the server, and only then
     * update the stored secret — never before, or the device would hold a secret the
     * server does not know. Finally the local snapshot is re-sealed: re-pushed with every
     * live record re-stamped +1ms and the pulled revision as `baseRevision`, so a
     * concurrent writer wins with 409 instead of being overwritten; up to three attempts.
     * On v1 the records are plaintext, so the re-seal only re-asserts them; on v2 the
     * same call carries the re-encrypted envelopes. When the re-seal cannot complete,
     * the password HAS changed and the push is left pending ([Result.CHANGED_NEEDS_RESYNC]).
     */
    suspend fun changePassphrase(context: Context, currentPassphrase: String, newPassphrase: String): Result =
        withContext(Dispatchers.IO) {
            if (!SyncPassphrase.isValid(currentPassphrase) || !SyncPassphrase.isValid(newPassphrase)) {
                return@withContext Result.INVALID_PASSPHRASE
            }
            if (currentPassphrase == newPassphrase) return@withContext Result.INVALID_PASSPHRASE
            val profileId = UserIdentity.profileId(context)
            if (profileId.isBlank()) return@withContext Result.PROFILE_NOT_READY
            if (!UserIdentity.isValidProfileId(profileId)) return@withContext Result.PROFILE_NOT_READY

            val (pulled, revision) = pullWithRevision(context, currentPassphrase)
            if (pulled != Result.SUCCESS) return@withContext pulled
            val payload = JSONObject()
                .put("action", "changePassphrase")
                .put("profileId", profileId)
                .put("passphrase", newPassphrase)
                .put("currentPassphrase", currentPassphrase)
            val changed = try {
                val response = TeamMessages.request("${TeamMessages.BASE}/api/sync", "POST", payload.toString())
                runCatching { JSONObject(response).optBoolean("ok") }.getOrDefault(false)
            } catch (error: Exception) {
                return@withContext resultFor(error)
            }
            if (!changed) return@withContext Result.REJECTED

            // The server knows the new secret now — and only now — so the device follows.
            SyncSession.set(newPassphrase)
            if (AutoSync.isEnabled(context)) {
                val store = SyncCredentialStore.default(context)
                if (!store.save(newPassphrase)) {
                    // Encrypted storage failed: drop the stale secret instead of leaving
                    // auto-sync retrying the old passphrase, and fall back to session-only.
                    store.clear()
                    AutoSyncState.get(context).sessionOnly = true
                }
            }
            AutoSyncState.get(context).pendingPush = true
            var base = revision
            repeat(MAX_RESEAL_ATTEMPTS) {
                when (val resealed = push(context, newPassphrase, baseRevision = base, forceReseal = true)) {
                    Result.SUCCESS -> {
                        AutoSyncState.get(context).pendingPush = false
                        return@withContext Result.SUCCESS
                    }
                    Result.STALE_REVISION -> {
                        val (repulled, fresh) = pullWithRevision(context, newPassphrase)
                        if (repulled != Result.SUCCESS) return@withContext Result.CHANGED_NEEDS_RESYNC
                        base = fresh
                    }
                    else -> return@withContext Result.CHANGED_NEEDS_RESYNC
                }
            }
            Result.CHANGED_NEEDS_RESYNC
        }

    /**
     * Stores the scrypt hash of a recovery code on the server (design §3.3). The code
     * itself is sent once over HTTPS — like the passphrase — and never stored anywhere.
     */
    suspend fun setRecoveryCode(context: Context, passphrase: String, code: String): Result =
        withContext(Dispatchers.IO) {
            if (!SyncPassphrase.isValid(passphrase)) return@withContext Result.INVALID_PASSPHRASE
            val normalized = SyncRecoveryCode.normalize(code)
            if (normalized.isEmpty()) return@withContext Result.INVALID_PASSPHRASE
            val profileId = UserIdentity.profileId(context)
            if (profileId.isBlank()) return@withContext Result.PROFILE_NOT_READY
            if (!UserIdentity.isValidProfileId(profileId)) return@withContext Result.PROFILE_NOT_READY

            val payload = JSONObject()
                .put("action", "setRecoveryCode")
                .put("profileId", profileId)
                .put("passphrase", passphrase)
                .put("recoveryCode", normalized)
            val response = try {
                TeamMessages.request("${TeamMessages.BASE}/api/sync", "POST", payload.toString())
            } catch (error: Exception) {
                return@withContext resultFor(error)
            }
            val ok = runCatching { JSONObject(response).optBoolean("ok") }.getOrDefault(false)
            if (ok) Result.SUCCESS else Result.REJECTED
        }

    /**
     * Forgot-password reset with a single-use recovery code (design §3.2). On success the
     * server deleted the account and its snapshot; the caller must re-register with a new
     * passphrase and upload this device's local data. The code is consumed either way —
     * a failed attempt never reveals whether the account exists.
     */
    suspend fun resetWithRecoveryCode(context: Context, code: String): Result =
        withContext(Dispatchers.IO) {
            val normalized = SyncRecoveryCode.normalize(code)
            if (normalized.isEmpty()) return@withContext Result.INVALID_PASSPHRASE
            val profileId = UserIdentity.profileId(context)
            if (profileId.isBlank()) return@withContext Result.PROFILE_NOT_READY
            if (!UserIdentity.isValidProfileId(profileId)) return@withContext Result.PROFILE_NOT_READY

            val payload = JSONObject()
                .put("action", "reset")
                .put("profileId", profileId)
                .put("recoveryCode", normalized)
            val response = try {
                TeamMessages.request("${TeamMessages.BASE}/api/sync", "POST", payload.toString())
            } catch (error: Exception) {
                return@withContext resultFor(error)
            }
            val ok = runCatching { JSONObject(response).optBoolean("ok") }.getOrDefault(false)
            if (ok) Result.SUCCESS else Result.REJECTED
        }

    /**
     * Push the whitelisted local collections once the account is active. Task notes, money
     * transaction notes, the private notebook and all device/push identifiers stay on the
     * device: [SyncPayload] copies only the fields the backend accepts. Fingerprints are saved
     * only after the server accepted the push, so a failed request never makes a local change
     * look already synchronized.
     *
     * @param baseRevision when set, the server refuses (409) unless its revision still
     * matches — the re-seal guard of a passphrase change. @param forceReseal re-stamps
     * every live record +1ms even when unchanged (see [SyncPayload.build]).
     */
    suspend fun push(
        context: Context,
        passphrase: String,
        baseRevision: Long? = null,
        forceReseal: Boolean = false
    ): Result = withContext(Dispatchers.IO) {
        if (!SyncPassphrase.isValid(passphrase)) return@withContext Result.INVALID_PASSPHRASE
        val profileId = UserIdentity.profileId(context)
        if (profileId.isBlank()) return@withContext Result.PROFILE_NOT_READY
        if (!UserIdentity.isValidProfileId(profileId)) return@withContext Result.PROFILE_NOT_READY

        val metadata = SyncMetadata.get(context)
        val tracked = metadata.tracked()
        // The backend keeps the stored row on an equal timestamp, so stay strictly monotonic.
        val now = maxOf(System.currentTimeMillis(), (tracked.values.maxOfOrNull { it.updatedAt } ?: 0L) + 1L)
        val db = StudyDb.get(context)
        val built = SyncPayload.build(
            tasks = db.tasks(),
            subjects = db.subjects(),
            types = db.taskTypes(includeArchived = true),
            tracked = tracked,
            now = now,
            life = lifeSnapshot(db),
            forceRefresh = forceReseal,
            subjectUuidById = db.subjects().mapNotNull { subject ->
                subject.syncUuid?.let { subject.id to it }
            }.toMap(),
            habitUuidById = db.allHabits().mapNotNull { habit ->
                habit.syncUuid?.let { habit.id to it }
            }.toMap()
        )

        val key = SyncCrypto.deriveKey(passphrase, profileId)
        val payload = JSONObject()
            .put("action", "push")
            .put("profileId", profileId)
            .put("passphrase", passphrase)
            .put("syncVersion", SyncCrypto.SYNC_VERSION)
            .put("data", payloadData(encryptSnapshot(key, built.data)))
        if (baseRevision != null) payload.put("baseRevision", baseRevision)
        val response = try {
            TeamMessages.request("${TeamMessages.BASE}/api/sync", "POST", payload.toString())
        } catch (error: Exception) {
            return@withContext resultFor(error)
        }
        // A successful push returns the merged snapshot (with a revision), not an `ok` flag.
        val accepted = runCatching { JSONObject(response).has("revision") }.getOrDefault(false)
        android.util.Log.d("SyncAccount", "push accepted=$accepted records=${built.data.values.sumOf { it.size }}")
        if (accepted) {
            metadata.save(built.stamps)
            Result.SUCCESS
        } else {
            Result.REJECTED
        }
    }

    /**
     * Pull the stored snapshot and apply it locally, per record last-write-wins
     * ([SyncApply.plan]). The local snapshot is built first so unsynced local data is never
     * overwritten: a pulled record only wins when it is newer than our last synced stamp, or
     * when there is no local row at all. Stamps are saved only after [StudyDb.applySyncPlan]
     * succeeds, so a failed apply leaves the old stamps and the next pull retries the same
     * snapshot instead of losing the delete. Notes are never in the snapshot (see SyncPayload),
     * so a pull can neither leak nor erase them.
     */
    suspend fun pull(context: Context, passphrase: String): Result =
        pullWithRevision(context, passphrase).first

    /** Same as [pull] but also returns the server snapshot revision for `baseRevision` pushes. */
    suspend fun pullWithRevision(context: Context, passphrase: String): Pair<Result, Long> =
        withContext(Dispatchers.IO) {
            if (!SyncPassphrase.isValid(passphrase)) return@withContext Result.INVALID_PASSPHRASE to 0L
            val profileId = UserIdentity.profileId(context)
            if (profileId.isBlank()) return@withContext Result.PROFILE_NOT_READY to 0L
            if (!UserIdentity.isValidProfileId(profileId)) return@withContext Result.PROFILE_NOT_READY to 0L

            val metadata = SyncMetadata.get(context)
            val tracked = metadata.tracked()
            // Same monotonic clock as push: a stamp minted while planning must not collide with one
            // the server already holds for this account.
            val now = maxOf(System.currentTimeMillis(), (tracked.values.maxOfOrNull { it.updatedAt } ?: 0L) + 1L)
            val db = StudyDb.get(context)
            val built = SyncPayload.build(
                tasks = db.tasks(),
                subjects = db.subjects(),
                types = db.taskTypes(includeArchived = true),
                tracked = tracked,
                now = now,
                life = lifeSnapshot(db),
                subjectUuidById = db.subjects().mapNotNull { subject ->
                    subject.syncUuid?.let { subject.id to it }
                }.toMap(),
                habitUuidById = db.allHabits().mapNotNull { habit ->
                    habit.syncUuid?.let { habit.id to it }
                }.toMap()
            )

            val key = SyncCrypto.deriveKey(passphrase, profileId)
            val payload = JSONObject()
                .put("action", "pull")
                .put("profileId", profileId)
                .put("passphrase", passphrase)
                .put("syncVersion", SyncCrypto.SYNC_VERSION)
            val response = try {
                TeamMessages.request("${TeamMessages.BASE}/api/sync", "POST", payload.toString())
            } catch (error: Exception) {
                return@withContext resultFor(error) to 0L
            }
            // A successful pull returns the stored snapshot (with a revision), not an `ok` flag.
            val (revision, incoming) = runCatching {
                val json = JSONObject(response)
                require(json.has("revision")) { "pull response has no revision" }
                json.optLong("revision") to jsonToData(json.optJSONObject("data"), key)
            }.getOrElse {
                android.util.Log.w("SyncAccount", "pull rejected: response has no revision: ${response.take(200)}")
                return@withContext Result.REJECTED to 0L
            }
            try {
                // v36 sync fix (contract §1.5): rewrite pre-migration numeric
                // ids onto their UUIDs via sync_id_map, and drop unmapped
                // numeric ids (another device's pre-migration rows — their
                // content arrives under a UUID once that device migrates).
                val rewritten = SyncApply.rewriteIncoming(incoming, db.syncIdRewriteMap())
                val plan = SyncApply.plan(built.data, tracked, rewritten)
                db.applySyncPlan(plan)
                AutoSyncState.get(context).hasPulled = true
                // Plan stamps override the freshly built ones for applied/adopted records; every
                // other stamp stays exactly as the local build minted it.
                metadata.save(built.stamps + plan.stamps)
                Result.SUCCESS to revision
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                android.util.Log.w("SyncAccount", "pull apply failed", error)
                Result.REJECTED to 0L
            }
        }

    /**
     * P-02: يحذف نسخة المزامنة وحساب المزامنة من الخادم نهائيًا (مصادقة بكلمة
     * المرور). بعد نجاح الحذف تُمسح الأختام المحلية فيبدأ أي ربط لاحق من جديد.
     */
    suspend fun deleteAccount(context: Context, passphrase: String): Result = withContext(Dispatchers.IO) {
        if (!SyncPassphrase.isValid(passphrase)) return@withContext Result.INVALID_PASSPHRASE
        val profileId = UserIdentity.profileId(context)
        if (profileId.isBlank()) return@withContext Result.PROFILE_NOT_READY
        if (!UserIdentity.isValidProfileId(profileId)) return@withContext Result.PROFILE_NOT_READY
        val payload = JSONObject()
            .put("action", "delete")
            .put("profileId", profileId)
            .put("passphrase", passphrase)
        val response = try {
            TeamMessages.request("${TeamMessages.BASE}/api/sync", "POST", payload.toString())
        } catch (error: Exception) {
            return@withContext if (error.message?.contains("http 401") == true) {
                Result.REJECTED
            } else {
                Result.NETWORK_ERROR
            }
        }
        val ok = runCatching { JSONObject(response).optBoolean("ok") }.getOrDefault(false)
        if (!ok) return@withContext Result.REJECTED
        SyncMetadata.get(context).clear()
        Result.SUCCESS
    }

    private fun lifeSnapshot(db: StudyDb): LifeSyncSnapshot = LifeSyncSnapshot(
        habits = db.allHabits(),
        habitLogs = db.allHabitLogs(),
        wirdLogs = db.allWirdLogs(),
        healthLogs = db.allHealthLogs(),
        transactions = db.allTransactions(),
        moodLogs = db.allMoodLogs(),
        calorieLogs = db.allCalorieLogs()
    )

    /**
     * H1: يشفّر كل سجل غير محذوف في مغلف v2 ({id, updatedAt, v:2, enc})؛
     * المغلفات المحذوفة (tombstones) بلا محتوى فتُرسل كما هي. عميل v1
     * يقرأ فقط السجلات غير المشفرة (الخادم يجرّد المغلفات عنه).
     */
    private fun encryptSnapshot(
        key: ByteArray,
        data: Map<String, List<Map<String, Any>>>
    ): Map<String, List<Map<String, Any>>> {
        val out = LinkedHashMap<String, List<Map<String, Any>>>()
        for ((kind, records) in data) {
            val encrypted = ArrayList<Map<String, Any>>()
            for (record in records) {
                val id = record["id"]?.toString() ?: continue
                val updatedAt = record["updatedAt"] ?: continue
                if (record["deleted"] == true) {
                    encrypted.add(record)
                    continue
                }
                val fields = record.filterKeys { it != "id" && it != "updatedAt" && it != "deleted" }
                val envelope = LinkedHashMap<String, Any>()
                envelope["id"] = id
                envelope["updatedAt"] = updatedAt
                envelope["v"] = SyncCrypto.VERSION
                envelope["enc"] = SyncCrypto.encryptRecord(key, kind, id, fields)
                encrypted.add(envelope)
            }
            out[kind] = encrypted
        }
        return out
    }

    private fun payloadData(data: Map<String, List<Map<String, Any>>>): JSONObject {
        val out = JSONObject()
        for ((kind, records) in data) {
            val array = org.json.JSONArray()
            for (record in records) {
                val item = JSONObject()
                for ((key, value) in record) item.put(key, value)
                array.put(item)
            }
            out.put(kind, array)
        }
        return out
    }

    /**
     * Converts a pulled `data` object into record maps; integral JSON numbers become Long.
     * H1: سجلات v2 تُفكّ هنا (المفتاح مشتق من كلمة المرور)؛ سجل يتعذر فكه
     * يُتخطى بهدوء ويُسجَّل ولا يكسر السحب كله.
     */
    private fun jsonToData(
        data: JSONObject?,
        key: ByteArray
    ): Map<String, List<Map<String, Any>>> {
        val out = LinkedHashMap<String, List<Map<String, Any>>>()
        if (data == null) return out
        for (kind in SyncPayload.collections) {
            val array = data.optJSONArray(kind) ?: continue
            val records = ArrayList<Map<String, Any>>()
            var skipped = 0
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                if (obj.optInt("v", 1) == SyncCrypto.VERSION) {
                    val id = obj.optString("id")
                    val enc = obj.optString("enc")
                    if (id.isBlank() || enc.isBlank()) {
                        skipped++
                        continue
                    }
                    val fields = SyncCrypto.decryptRecord(key, kind, id, enc)
                    if (fields == null) {
                        skipped++
                        continue
                    }
                    val record = LinkedHashMap<String, Any>(fields)
                    record["id"] = id
                    record["updatedAt"] = obj.optLong("updatedAt")
                    if (obj.optBoolean("deleted", false)) record["deleted"] = true
                    records.add(record)
                    continue
                }
                val record = LinkedHashMap<String, Any>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val value = obj.opt(key) ?: continue
                    if (value == JSONObject.NULL) continue
                    record[key] = when (value) {
                        is Int -> value.toLong()
                        is Long, is Double, is Boolean, is String -> value
                        is Float -> value.toDouble()
                        else -> value.toString()
                    }
                }
                records.add(record)
            }
            if (skipped > 0) {
                android.util.Log.w(
                    "SyncAccount",
                    "skipped $skipped undecryptable v2 records in $kind"
                )
            }
            out[kind] = records
        }
        return out
    }
}
