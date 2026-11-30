package com.focusstudy.poc.desktop

import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.nio.file.Files

/**
 * اختبار تراجع الاصطدام (عقد §1.6): جهازان جديدان، نفس الحساب، كل
 * منهما ينشئ مهمة قبل أن يسحب أيهما. بعد دفع وسحب كليهما، يحمل
 * الخادم والجهازان مهمتين لا واحدة — السلوك قبل الإصلاح (دفع ثانٍ
 * يستبدل الأول، وسحب يحذفه) يجب أن يفشل هذا الاختبار إن عاد.
 *
 * الخادم المحاكى يدمج كـ mergeSync الحقيقي (per-ID، آخر كاتب يفوز
 * بـ updatedAt) على المغلفات دون فكها؛ والمفتاح واحد على الجهازين
 * (نفس الحساب) فيفك كل منهما مغلفات الآخر.
 */
class SyncCollisionRegressionTest {

    private val profileId = "123e4567-e89b-12d3-a456-426614174000"
    private val passphrase = "كلمة-مرور-سرية-123456"
    private val json = Json { ignoreUnknownKeys = true }

    private lateinit var server: HttpServer
    private lateinit var repoA: DesktopRepository
    private lateinit var repoB: DesktopRepository
    private lateinit var sessionA: SyncSession
    private lateinit var sessionB: SyncSession
    private lateinit var serviceA: SyncService
    private lateinit var serviceB: SyncService
    private val pushBodies = ArrayList<String>()

    /** حالة الخادم المحاكى: kind ← id ← مغلف خام. */
    private val stored = LinkedHashMap<String, LinkedHashMap<String, kotlinx.serialization.json.JsonObject>>()
    private var revision = 0L

    private fun snapshotJson(): String {
        val data = buildJsonObject {
            for ((kind, perKind) in stored) {
                put(kind, JsonArray(perKind.values.toList()))
            }
        }
        return buildJsonObject {
            put("revision", revision)
            put("updatedAt", System.currentTimeMillis())
            put("data", data)
        }.toString()
    }

    @Before
    fun setUp() {
        SyncStore.clear()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/sync") { exchange ->
            val body = exchange.requestBody.readAllBytes().toString(Charsets.UTF_8)
            val root = json.parseToJsonElement(body).jsonObject
            val action = root["action"]?.jsonPrimitive?.contentOrNull
            val response = synchronized(stored) {
                when (action) {
                    "pull" -> snapshotJson()
                    "push" -> {
                        synchronized(pushBodies) { pushBodies.add(body) }
                        val data = root["data"]?.jsonObject
                        if (data != null) {
                            for ((kind, arr) in data) {
                                val perKind = stored.getOrPut(kind) { LinkedHashMap() }
                                for (element in arr.jsonArray) {
                                    val env = element.jsonObject
                                    val id = env["id"]?.jsonPrimitive?.contentOrNull ?: continue
                                    val updatedAt = env["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0L
                                    val prevAt = perKind[id]?.get("updatedAt")
                                        ?.jsonPrimitive?.longOrNull ?: -1L
                                    if (updatedAt >= prevAt) perKind[id] = env
                                }
                            }
                            revision++
                        }
                        snapshotJson()
                    }
                    else -> """{"error":"unknown_action"}"""
                }
            }
            val status = if (response.startsWith("{\"error\"")) 400 else 200
            val bytes = response.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.set("Content-Type", "application/json")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.executor = null
        server.start()
        val client = SyncClient("http://127.0.0.1:${server.address.port}")
        repoA = DesktopRepository(DesktopDatabase.open(Files.createTempDirectory("collision-a").toFile()))
        repoB = DesktopRepository(DesktopDatabase.open(Files.createTempDirectory("collision-b").toFile()))
        sessionA = SyncSession(WindowsCredentialStore(CredentialStoreTest.FakeCredApi()))
        sessionB = SyncSession(WindowsCredentialStore(CredentialStoreTest.FakeCredApi()))
        sessionA.link(profileId, passphrase)
        sessionB.link(profileId, passphrase)
        serviceA = SyncService(repoA, client)
        serviceB = SyncService(repoB, client)
    }

    @After
    fun tearDown() {
        server.stop(0)
        SyncStore.clear()
    }

    @Test
    fun twoFreshDevicesKeepBothTasks() {
        repoA.addTask("مهمة أ", 25)
        repoB.addTask("مهمة ب", 25)

        assertTrue(serviceA.syncNow(sessionA) is SyncOutcome.Ok)
        assertTrue(serviceB.syncNow(sessionB) is SyncOutcome.Ok)
        assertTrue(serviceA.syncNow(sessionA) is SyncOutcome.Ok)
        assertTrue(serviceB.syncNow(sessionB) is SyncOutcome.Ok)

        assertEquals(setOf("مهمة أ", "مهمة ب"), repoA.tasks().map { it.title }.toSet())
        assertEquals(setOf("مهمة أ", "مهمة ب"), repoB.tasks().map { it.title }.toSet())
        val uuids = repoA.tasks().map { it.syncUuid }
        assertEquals(2, uuids.toSet().size)
        assertTrue(uuids.all { SyncUuids.isUuid(it) })
        // الخادم يحمل سجلين لا واحدًا.
        assertEquals(2, stored["tasks"]?.size)
        // كل معرّف مهمة عبر السلك UUID — لا رقم صف أبدًا.
        for (body in pushBodies) {
            val data = json.parseToJsonElement(body).jsonObject["data"]?.jsonObject ?: continue
            for (env in data["tasks"]?.jsonArray ?: emptyList()) {
                val id = env.jsonObject["id"]?.jsonPrimitive?.contentOrNull
                assertTrue("wire task id must be a UUID, was $id", SyncUuids.isUuid(id))
            }
        }
    }
}
