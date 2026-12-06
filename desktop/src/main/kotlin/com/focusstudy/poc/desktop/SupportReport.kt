package com.focusstudy.poc.desktop

import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.UUID

/**
 * Report to the team from the Windows app — same /api/support endpoint the Android app uses,
 * with the same JSON shape (name/contact/body/version/uid). uid is a stable random install id
 * kept next to the other app data.
 */
internal object SupportReport {
    private const val ENDPOINT = "https://update-site-sigma.vercel.app/api/support"

    internal fun installId(): String {
        val f = File(SyncStore.dataDir(), "install_id.txt")
        runCatching { f.readText().trim() }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        val id = UUID.randomUUID().toString()
        runCatching { f.writeText(id) }
        return id
    }

    private fun esc(s: String) = buildString {
        for (c in s) when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            else -> append(c)
        }
    }

    /** True when the server accepted the report. Never throws. */
    fun send(name: String, contact: String, body: String): Boolean = runCatching {
        val payload = """{"name":"${esc(name)}","contact":"${esc(contact)}","body":"${esc(body)}",""" +
            """"version":"${UpdateCheck.currentVersion()}","uid":"${installId()}"}"""
        val request = HttpRequest.newBuilder(URI(ENDPOINT))
            .timeout(Duration.ofSeconds(15))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(payload))
            .build()
        val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
        response.statusCode() in 200..299
    }.getOrDefault(false)
}
