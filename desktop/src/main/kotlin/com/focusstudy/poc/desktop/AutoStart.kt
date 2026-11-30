package com.focusstudy.poc.desktop

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.WString
import java.io.File

/**
 * بدء التشغيل التلقائي مع ويندوز (اختياري) — المرحلة 5 (v36).
 *
 * مفتاح `Run` في السجل عبر JNA (نفس نمط WindowsCredentialStore: ربط
 * يدوي لـ Advapi32، بلا jna-platform):
 *   HKCU\Software\Microsoft\Windows\CurrentVersion\Run
 *   قيمة "Monazzem" = مسار مشغّل التطبيق المثبَّت بين علامتي تنصيص.
 *
 * اختياري صراحةً: الافتراضي متوقف، والتفعيل من شاشة الإعدادات فقط.
 * على غير ويندوز يعيد No-Op برسالة صريحة — لا يُلمس JNA أبدًا خارج
 * ويندوز (نفس حماية الخزنة)، فتبقى اختبارات Linux في CI خضراء.
 */
object AutoStartManager {
    const val RUN_KEY_PATH = "Software\\Microsoft\\Windows\\CurrentVersion\\Run"
    const val VALUE_NAME = "Monazzem"
    const val LAUNCHER_NAME = "com.focusstudy.poc.exe"

    /** مسار المشغّل المثبَّت من java.home (runtime\<install> → exe بجانبه). */
    fun launcherExePath(javaHome: String, exists: (File) -> Boolean = { it.isFile }): File? {
        val installDir = File(javaHome).parentFile ?: return null
        val exe = File(installDir, LAUNCHER_NAME)
        return if (exists(exe)) exe else null
    }

    fun isWindows(): Boolean =
        System.getProperty("os.name", "").lowercase().contains("win")

    fun createApi(): RegistryRunKeyApi? {
        if (!isWindows()) return null
        return runCatching { JnaRegistryRunKeyApi() }.getOrNull()
    }

    /**
     * يطبّق الاختيار؛ يعيد رسالة عربية صريحة بالنتيجة (للإعدادات).
     * `apiOverride` للاختبار فقط.
     */
    fun apply(enabled: Boolean, apiOverride: RegistryRunKeyApi? = null, javaHome: String = System.getProperty("java.home", "")): String {
        if (!isWindows()) return "بدء التشغيل التلقائي متاح على ويندوز فقط."
        val api = apiOverride ?: createApi()
            ?: return "تعذّر الوصول إلى سجل ويندوز — لم يتغير شيء."
        if (!enabled) {
            return if (api.delete()) "أُلغي بدء التشغيل التلقائي."
            else "تعذّر إلغاء بدء التشغيل التلقائي من السجل."
        }
        val exe = launcherExePath(javaHome)
            ?: return "تعذّر تحديد مسار التطبيق المثبَّت — بدء التشغيل التلقائي غير مفعّل."
        val value = "\"${exe.absolutePath}\""
        return if (api.set(value)) "سيبدأ مُنظِّم تلقائيًا مع بدء ويندوز."
        else "تعذّر كتابة مفتاح بدء التشغيل في السجل."
    }

    fun isEnabled(apiOverride: RegistryRunKeyApi? = null): Boolean {
        if (!isWindows()) return false
        val api = apiOverride ?: createApi() ?: return false
        return runCatching { api.get() }.getOrNull() != null
    }
}

/** طبقة رقيقة فوق مفتاح Run — قابلة للمحاكاة في الاختبارات. */
interface RegistryRunKeyApi {
    fun set(value: String): Boolean
    fun delete(): Boolean
    fun get(): String?
}

private interface Advapi32Run : StdCallLibrary {
    fun RegOpenKeyEx(
        hKey: Pointer, subKey: WString, options: Int, samDesired: Int,
        phkResult: PointerByReference,
    ): Int

    fun RegSetValueEx(
        hKey: Pointer, valueName: WString, reserved: Int, type: Int,
        data: ByteArray, cbData: Int,
    ): Int

    fun RegDeleteValue(hKey: Pointer, valueName: WString): Int

    fun RegQueryValueEx(
        hKey: Pointer, valueName: WString, reserved: IntByReference?,
        type: IntByReference?, data: ByteArray?, cbData: IntByReference,
    ): Int

    fun RegCloseKey(hKey: Pointer): Int
}

/** [RegistryRunKeyApi] فوق Advapi32 الخام؛ كل استدعاء محاط بـ try/catch. */
class JnaRegistryRunKeyApi : RegistryRunKeyApi {
    private val advapi: Advapi32Run by lazy {
        Native.load("Advapi32", Advapi32Run::class.java)
    }

    private val hkeyCurrentUser: Pointer = Pointer.createConstant(0x80000001)
    private val keyQueryValue = 0x0001
    private val keySetValue = 0x0002

    private fun openKey(access: Int): Pointer? {
        val ref = PointerByReference()
        val rc = runCatching {
            advapi.RegOpenKeyEx(hkeyCurrentUser, WString(AutoStartManager.RUN_KEY_PATH), 0, access, ref)
        }.getOrDefault(-1)
        if (rc != 0) return null
        return ref.value
    }

    override fun set(value: String): Boolean {
        val hkey = openKey(keySetValue) ?: return false
        return try {
            val bytes = (value + "\u0000").toByteArray(Charsets.UTF_16LE)
            val rc = runCatching {
                advapi.RegSetValueEx(hkey, WString(AutoStartManager.VALUE_NAME), 0, 1, bytes, bytes.size)
            }.getOrDefault(-1)
            rc == 0
        } finally {
            runCatching { advapi.RegCloseKey(hkey) }
        }
    }

    override fun delete(): Boolean {
        val hkey = openKey(keySetValue) ?: return false
        return try {
            val rc = runCatching {
                advapi.RegDeleteValue(hkey, WString(AutoStartManager.VALUE_NAME))
            }.getOrDefault(-1)
            rc == 0 || rc == 2 // 2 = ERROR_FILE_NOT_FOUND: لا قيمة أصلًا = أُلغي بنجاح
        } finally {
            runCatching { advapi.RegCloseKey(hkey) }
        }
    }

    override fun get(): String? {
        val hkey = openKey(keyQueryValue) ?: return null
        return try {
            val sizeRef = IntByReference(0)
            val rcSize = runCatching {
                advapi.RegQueryValueEx(hkey, WString(AutoStartManager.VALUE_NAME), null, null, null, sizeRef)
            }.getOrDefault(-1)
            if (rcSize != 0 || sizeRef.value <= 0) return null
            val data = ByteArray(sizeRef.value)
            val sizeRef2 = IntByReference(sizeRef.value)
            val rc = runCatching {
                advapi.RegQueryValueEx(hkey, WString(AutoStartManager.VALUE_NAME), null, null, data, sizeRef2)
            }.getOrDefault(-1)
            if (rc != 0) return null
            String(data, 0, sizeRef2.value.coerceAtMost(data.size), Charsets.UTF_16LE)
                .trimEnd('\u0000')
                .takeIf { it.isNotBlank() }
        } finally {
            runCatching { advapi.RegCloseKey(hkey) }
        }
    }
}
