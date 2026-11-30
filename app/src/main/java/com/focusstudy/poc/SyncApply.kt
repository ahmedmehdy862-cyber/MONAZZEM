package com.focusstudy.poc

/**
 * Pure pull planner: decides, record by record, what a pulled snapshot does to the local
 * database. It never touches SQLite, so it is unit-testable on the JVM; [StudyDb.applySyncPlan]
 * only executes the resulting [SyncPlan].
 *
 * Rules (windows-sync contract §5 — per-record last-write-wins on `updatedAt`):
 * - An incoming record newer than our last synced stamp for that key wins: upsert it, or
 *   delete the local row when it is a tombstone (`deleted: true`).
 * - On an `updatedAt` tie the local row wins; the next push re-asserts it.
 * - A record with no stamp and no local row is applied and its stamp adopted as-is.
 * - A record with no stamp whose local row has identical content only adopts the stamp
 *   (no database write); a differing local row is kept as newer — the next push stamps it
 *   with a fresh `updatedAt` and it wins on the server. Local data that was never synced is
 *   never overwritten by a pull.
 * - Stamps for applied records are taken from the incoming record ([SyncPayload.contentFingerprint]
 *   + incoming `updatedAt`), never re-stamped with "now": that is what keeps a row deleted by
 *   a tombstone from coming back on the next push.
 *
 * Known edge: a local delete that has not been pushed yet has no timestamp of its own — its
 * stamp is still the pre-delete one — so a remote write newer than that stamp resurrects the
 * row on pull. That is the documented LWW outcome; the delete only wins once it has been
 * pushed (when it carries a fresh `updatedAt`).
 */
internal data class SyncPlan(
    val upserts: Map<String, List<Map<String, Any>>>,
    val deletes: Map<String, List<String>>,
    /** Full stamp map: [tracked] plus one override per applied/adopted record. */
    val stamps: Map<String, SyncStamp>
)

internal object SyncApply {
    /**
     * Collections whose wire id is a per-row UUID (contract §1.2). Day-keyed
     * collections (`wirdLogs`, `healthLogs`, `moodLogs`) use `day` as the id,
     * `habitLogs` uses `<habit UUID>:<day>`, and `taskTypes` uses its own `id`
     * — none of those is a local row number, so they are never rewritten or
     * dropped here.
     */
    val uuidCollections: Set<String> = setOf("tasks", "subjects", "habits", "transactions", "calorieLogs")

    private val UUID_REGEX =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

    /**
     * True only for a real UUID string. A bare `'-'` test is WRONG here:
     * Windows sync ids are negative numbers (`-1700000000000`) and old
     * non-numeric ids look like `w-abc` — neither is a UUID, and both must
     * keep the legacy numeric path (or be skipped, never stored as a UUID).
     */
    fun isSyncUuid(id: String): Boolean = UUID_REGEX.matches(id)

    /**
     * Pull-side transition (contract §1.5), pure and unit-testable. Rewrites
     * each incoming record id through the local `sync_id_map` (`"kind:oldId"`
     * → sync UUID) so a record this device pushed before migration is planned
     * under its new UUID key. An incoming record whose id is a bare local row
     * number with NO mapping entry is dropped: it belongs to a device that
     * has not migrated yet, and its content will arrive under a UUID once
     * that device migrates and pushes — dropping it loses nothing, while
     * planning it would resurrect the row-number collision the migration
     * exists to kill. UUID, `day` and `taskTypes` ids pass through untouched.
     */
    fun rewriteIncoming(
        incoming: Map<String, List<Map<String, Any>>>,
        idRewrite: Map<String, String>
    ): Map<String, List<Map<String, Any>>> {
        val out = LinkedHashMap<String, List<Map<String, Any>>>()
        for ((kind, records) in incoming) {
            val kept = ArrayList<Map<String, Any>>()
            for (record in records) {
                val id = record["id"]?.toString().orEmpty()
                if (id.isEmpty()) continue
                val mapped = idRewrite["$kind:$id"]
                if (mapped != null) {
                    kept.add(record + ("id" to mapped))
                    continue
                }
                if (kind in uuidCollections && id.all { it.isDigit() }) continue
                kept.add(record)
            }
            out[kind] = kept
        }
        return out
    }


    fun plan(
        localData: Map<String, List<Map<String, Any>>>,
        tracked: Map<String, SyncStamp>,
        incoming: Map<String, List<Map<String, Any>>>
    ): SyncPlan {
        val upserts = LinkedHashMap<String, MutableList<Map<String, Any>>>()
        val deletes = LinkedHashMap<String, MutableList<String>>()
        val stamps = LinkedHashMap<String, SyncStamp>(tracked)

        for (kind in SyncPayload.collections) {
            val records = incoming[kind] ?: continue
            for (record in records) {
                val id = record["id"]?.toString().orEmpty()
                if (id.isEmpty()) continue
                val key = "$kind:$id"
                val updatedAt = (record["updatedAt"] as? Number)?.toLong() ?: 0L
                val deleted = record["deleted"] == true
                val fingerprint = SyncPayload.contentFingerprint(record)
                val stamp = tracked[key]
                val local = localData[kind]?.firstOrNull { it["id"]?.toString() == id }

                val apply = when {
                    stamp != null -> updatedAt > stamp.updatedAt
                    local == null -> true
                    SyncPayload.contentFingerprint(local) == fingerprint -> {
                        // Same content, first time we see its stamp: adopt it, no write.
                        stamps[key] = SyncStamp(fingerprint, updatedAt)
                        false
                    }
                    else -> false // Unsynced local change wins; the next push stamps it.
                }
                if (!apply) continue
                if (deleted) {
                    deletes.getOrPut(kind) { ArrayList() }.add(id)
                    stamps[key] = SyncStamp(fingerprint, updatedAt, deleted = true)
                } else {
                    upserts.getOrPut(kind) { ArrayList() }.add(record)
                    stamps[key] = SyncStamp(fingerprint, updatedAt)
                }
            }
        }
        return SyncPlan(upserts = upserts, deletes = deletes, stamps = stamps)
    }
}
