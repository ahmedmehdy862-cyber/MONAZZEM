package com.focusstudy.poc.desktop

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.nio.file.Files

/**
 * اختبارات تخطّي الرفع عند ثبات البصمة + حارس السحب قبل أول دفع
 * (v36-sync-fixes (e)/(d)) — قاعدة حقيقية في مجلد مؤقت + خادم HTTP
 * محلي يحاكي `/api/sync` (JDK فقط، بلا شبكة خارجية).
 *
 * العدّ على طلبات الخادم المحاكى هو البرهان: دورة بلا تغييرات تؤدي
 * pull واحدًا فقط، ودورة بتغيير تؤدي pull + push.
 */
class SyncServiceSkipTest {

    private val profileId = "123e4567-e89b-12d3-a456-426614174000"
    private val passphrase = "كلمة-مرور-سرية-123456"

    private lateinit var server: HttpServer
    private lateinit var repo: DesktopRepository
    private lateinit var session: SyncSession
    private lateinit var service: SyncService
    private val requests = ArrayList<String>()
    private var scripted = ArrayList<Pair<Int, String>>()

    private fun emptySnapshot(revision: Long) =
        200 to """{"revision":$revision,"updatedAt":1000,"data":{}}"""

    @Before
    fun setUp() {
        SyncStore.clear()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/sync") { exchange ->
            val body = exchange.requestBody.readAllBytes().toString(Charsets.UTF_8)
            synchronized(requests) { requests.add(body) }
            val (status, response) = synchronized(scripted) {
                if (scripted.isEmpty()) 500 to """{"error":"no_scripted_response"}"""
                else scripted.removeAt(0)
            }
            val bytes = response.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.set("Content-Type", "application/json")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.executor = null
        server.start()
        val dir = Files.createTempDirectory("sync-skip-test").toFile()
        repo = DesktopRepository(DesktopDatabase.open(dir))
        session = SyncSession(WindowsCredentialStore(CredentialStoreTest.FakeCredApi()))
        session.link(profileId, passphrase)
        service = SyncService(repo, SyncClient("http://127.0.0.1:${server.address.port}"))
    }

    @After
    fun tearDown() {
        server.stop(0)
        SyncStore.clear()
    }

    private fun actions(): List<String> =
        requests.map { if (it.contains("\"action\":\"pull\"")) "pull" else "push" }

    @Test
    fun unchangedRunSkipsPushChangedRunPushes() {
        scripted.addAll(
            listOf(
                emptySnapshot(1), // pull 1
                emptySnapshot(1), // pull 2
                emptySnapshot(2), // push 2
                emptySnapshot(2), // pull 3
            )
        )
        // الدورة 1: بلا بيانات أصلًا — pull فقط، وتُسجَّل متخطاة.
        assertTrue(service.syncNow(session) is SyncOutcome.Ok)
        assertEquals(listOf("pull"), actions())
        assertTrue(service.lastSync()?.skippedPush == true)
        assertEquals(1, requests.size)

        // تغيير محلي واحد: الدورة 2 ترفع.
        repo.addTask("مهمة اختبار", 25)
        assertTrue(service.syncNow(session) is SyncOutcome.Ok)
        assertEquals(listOf("pull", "pull", "push"), actions())
        assertTrue(service.lastSync()?.skippedPush == false)
        assertTrue((service.lastSync()?.pushedCount ?: 0) >= 1)

        // بلا تغييرات جديدة: الدورة 3 pull فقط من جديد.
        assertTrue(service.syncNow(session) is SyncOutcome.Ok)
        assertEquals(listOf("pull", "pull", "push", "pull"), actions())
        assertTrue(service.lastSync()?.skippedPush == true)
    }

    @Test
    fun deleteProducesTombstonePush() {
        scripted.addAll(
            listOf(
                emptySnapshot(1), // pull 1
                emptySnapshot(2), // push 1
                emptySnapshot(2), // pull 2
                emptySnapshot(3), // push 2 (tombstone)
            )
        )
        val id = repo.addTask("مهمة ستُحذف", 25)
        assertTrue(service.syncNow(session) is SyncOutcome.Ok)
        assertEquals(listOf("pull", "push"), actions())

        repo.deleteTask(id)
        assertTrue(service.syncNow(session) is SyncOutcome.Ok)
        assertEquals(listOf("pull", "push", "pull", "push"), actions())
        assertTrue(service.lastSync()?.skippedPush == false)
    }

    @Test
    fun guardRequiresOneSuccessfulPull() {
        assertFalse(service.hasPulledOnce())
        scripted.add(emptySnapshot(1))
        assertTrue(service.syncNow(session) is SyncOutcome.Ok)
        assertTrue(service.hasPulledOnce())
    }

    @Test
    fun autoTriggerIsRecorded() {
        scripted.add(emptySnapshot(1))
        assertTrue(service.syncNow(session, SyncTrigger.AUTO) is SyncOutcome.Ok)
        assertEquals("auto", service.lastSync()?.trigger)
    }
}
