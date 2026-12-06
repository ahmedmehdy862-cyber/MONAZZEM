package com.focusstudy.poc

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UserRegistryConsentTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun policyIsVersionThreeAndNamesTheUserList() {
        assertEquals(3, PrivacyPolicyText.VERSION)
        val section = PrivacyPolicyText.sections.first { it.first == "قائمة المستخدمين" }.second
        assertTrue(section.any { it.contains("اسمك") && it.contains("رقم إصدار التطبيق") })
        assertTrue(section.any { it.contains("الإصدار فقط") && it.contains("سجل مكرر") })
        assertTrue(section.any { it.contains("يُحذف سجلك") })
    }

    @Test
    fun nothingIsSentBeforeConsentAndRegistrationRunsAfter() = runBlocking {
        val store = SecurePrefs.prefs(context, UserIdentity.PREFS)
        store.edit().remove("register_last_attempt_ms").commit()
        context.getSharedPreferences("privacy_consent", Context.MODE_PRIVATE).edit().clear().commit()

        UserRegistry.register(context, force = true)
        assertEquals(0L, store.getLong("register_last_attempt_ms", 0L))

        PrivacyConsent.accept(context)
        UserRegistry.register(context, force = true)
        assertTrue(store.getLong("register_last_attempt_ms", 0L) > 0L)
    }
}
