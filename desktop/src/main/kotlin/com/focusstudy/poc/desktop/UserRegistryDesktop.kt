package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Windows side of the user list, same server record as Android: one record per install id, the
 * name and the app version updated in place, never a duplicate. Nothing is sent before the
 * person accepts the current policy ([CONSENT_VERSION]).
 */
internal object UserRegistryDesktop {
    const val CONSENT_VERSION = 4
    const val DEFAULT_NAME = "مستخدم مُنظِّم"
    private const val ENDPOINT = "https://update-site-sigma.vercel.app/api/messages"
    const val KEY_CONSENT = "privacy_consent_version"
    const val KEY_NAME = "user_name"
    const val KEY_PROFILE = "registry_profile_id"
    const val KEY_SIGNATURE = "registry_signature"
    const val KEY_DELETED = "registry_deleted"

    fun consentAccepted(store: MetaStore): Boolean =
        (store.get(KEY_CONSENT)?.toIntOrNull() ?: 0) >= CONSENT_VERSION

    fun accept(store: MetaStore, name: String) {
        store.put(KEY_NAME, name.trim().take(60))
        store.put(KEY_DELETED, "0")
        store.put(KEY_CONSENT, CONSENT_VERSION.toString())
    }

    fun name(store: MetaStore): String = store.get(KEY_NAME).orEmpty()

    /** Saves a new name and lets the registration run again (also after a deleted record). */
    fun saveName(store: MetaStore, name: String) {
        store.put(KEY_NAME, name.trim().take(60))
        store.put(KEY_DELETED, "0")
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

    internal fun registerPayload(uid: String, name: String, profileId: String, version: String): String {
        val shown = name.trim().ifBlank { DEFAULT_NAME }
        val profile = if (profileId.isBlank()) "" else ""","profileId":"${esc(profileId)}""""
        return """{"action":"register","uid":"${esc(uid)}","name":"${esc(shown)}","profile":"general",""" +
            """"versionName":"Windows ${esc(version)}","versionCode":0$profile}"""
    }

    internal fun deletePayload(uid: String, profileId: String): String =
        """{"action":"delete","uid":"${esc(uid)}","profileId":"${esc(profileId)}"}"""

    internal fun profileIdFrom(response: String?): String = runCatching {
        JsonMini.str(JsonMini.obj(JsonMini.parse(response.orEmpty()))["profileId"]).trim()
    }.getOrDefault("")

    private fun postJson(payload: String): String? = runCatching {
        val request = HttpRequest.newBuilder(URI(ENDPOINT))
            .timeout(Duration.ofSeconds(15))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(payload))
            .build()
        val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() in 200..299) response.body() else null
    }.getOrNull()

    /** True when the server took it. A repeat with the same name and version sends nothing. */
    fun register(
        store: MetaStore,
        uid: String = SupportReport.installId(),
        version: String = UpdateCheck.currentVersion(),
        post: (String) -> String? = ::postJson,
    ): Boolean {
        if (!consentAccepted(store) || store.get(KEY_DELETED) == "1") return false
        val name = name(store)
        val signature = listOf(uid, name, version).joinToString("\u001f")
        if (store.get(KEY_SIGNATURE) == signature) return true
        val response = post(registerPayload(uid, name, store.get(KEY_PROFILE).orEmpty(), version)) ?: return false
        val issued = profileIdFrom(response)
        if (issued.isNotBlank()) store.put(KEY_PROFILE, issued)
        store.put(KEY_SIGNATURE, signature)
        return true
    }

    /** Removes this install's record on the server. Local data stays; registration stops until a name is saved again. */
    fun deleteRecord(
        store: MetaStore,
        uid: String = SupportReport.installId(),
        post: (String) -> String? = ::postJson,
    ): Boolean {
        val profileId = store.get(KEY_PROFILE).orEmpty()
        if (profileId.isNotBlank()) {
            val ok = post(deletePayload(uid, profileId)) ?: return false
            if (!ok.contains("true")) return false
        }
        store.put(KEY_DELETED, "1")
        store.put(KEY_PROFILE, "")
        store.put(KEY_SIGNATURE, "")
        return true
    }
}

/** Full-window gate before first use and after a policy change. Closing it closes the app. */
@Composable
internal fun PrivacyGate(onAccept: (String) -> Unit, onExit: () -> Unit) {
    var name by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("قبل أن نبدأ", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Column(Modifier.widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PrivacyInfoCard()
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(60) },
                label = { Text("اسمك (اختياري)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onAccept(name) }) { Text("أوافق وأبدأ") }
                OutlinedButton(onClick = onExit) { Text("إغلاق التطبيق") }
            }
        }
    }
}

/** Settings card: change the name shown in the user list, or remove this install's record. */
@Composable
internal fun UserRegistryCard(store: MetaStore) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(UserRegistryDesktop.name(store)) }
    var message by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("اسمي في قائمة المستخدمين", fontWeight = FontWeight.Bold)
            Text("يرى الفريق اسمك ورقم الإصدار فقط، ولا يراه أي مستخدم آخر.", fontSize = 12.sp)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(60) },
                label = { Text("الاسم") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    UserRegistryDesktop.saveName(store, name)
                    message = "جارٍ الحفظ…"
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { UserRegistryDesktop.register(store) }
                        message = if (ok) "حُفظ الاسم" else "تعذّر الإرسال الآن، وسيُعاد تلقائيًا"
                    }
                }) { Text("حفظ الاسم") }
                OutlinedButton(onClick = {
                    if (!confirmDelete) {
                        confirmDelete = true
                        message = "سيُحذف سجلك من قائمة المستخدمين. اضغط «تأكيد الحذف» مجددًا."
                    } else {
                        confirmDelete = false
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { UserRegistryDesktop.deleteRecord(store) }
                            message = if (ok) "حُذف سجلك من قائمة المستخدمين" else "تعذّر الحذف الآن، حاول لاحقًا"
                        }
                    }
                }) { Text(if (confirmDelete) "تأكيد الحذف" else "حذف سجلي") }
            }
            if (message.isNotBlank()) Text(message, fontSize = 12.sp)
        }
    }
}
