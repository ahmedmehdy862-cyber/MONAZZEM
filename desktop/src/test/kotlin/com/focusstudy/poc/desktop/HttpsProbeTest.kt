package com.focusstudy.poc.desktop

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress

/**
 * اختبارات فحص الاتصال HTTPS (v36-sync-fixes (b)) — خادم HTTP محلي
 * (JDK فقط، بلا شبكة خارجية)، فيعمل على Linux في CI.
 *
 * أي رد HTTP — حتى 404 — يعني «متصل»؛ والفشل وحده هو غياب الرد
 * (رفض اتصال/مهلة).
 */
class HttpsProbeTest {

    private var server: HttpServer? = null
    private var status = 200
    private var delayMs = 0L

    private fun startServer(): Int {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/") { exchange ->
            if (delayMs > 0) Thread.sleep(delayMs)
            val bytes = "ok".toByteArray(Charsets.UTF_8)
            if (exchange.requestMethod == "HEAD") {
                exchange.sendResponseHeaders(status, 0)
            } else {
                exchange.sendResponseHeaders(status, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            exchange.close()
        }
        s.executor = null
        s.start()
        server = s
        return s.address.port
    }

    @After
    fun tearDown() {
        server?.stop(0)
    }

    private fun url(port: Int) = "http://127.0.0.1:$port"

    @Test
    fun http200MeansOnline() {
        status = 200
        assertTrue(probeOnlineAt(url(startServer())))
    }

    @Test
    fun http404StillMeansOnline() {
        // الرد نفسه يثبت الاتصال، حتى لو كان المسار غير موجود.
        status = 404
        assertTrue(probeOnlineAt(url(startServer())))
    }

    @Test
    fun refusedConnectionMeansOffline() {
        // خادم يبدأ ليحجز منفذًا، ثم يُغلق: لا شيء يستمع على المنفذ.
        val probe = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        probe.start()
        val port = probe.address.port
        probe.stop(0)
        assertFalse(probeOnlineAt(url(port)))
    }

    @Test
    fun slowServerPastTimeoutMeansOffline() {
        // الخادم يرد بعد 5 ثوانٍ؛ مهلة الفحص 3 ثوانٍ.
        delayMs = 5_000
        assertFalse(probeOnlineAt(url(startServer())))
    }
}
