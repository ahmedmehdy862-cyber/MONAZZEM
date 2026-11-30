package com.focusstudy.poc.desktop

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test

/**
 * اختبار خزنة Windows Credential Manager الحقيقية — يعمل على ويندوز فقط.
 *
 * كل اختبارات الخزنة السابقة (CredentialStoreTest، SyncSessionVaultTest)
 * تستخدم [CredentialStoreTest.FakeCredApi] في الذاكرة وتعمل على Linux في
 * CI؛ مسار ويندوز الحقيقي ([JnaCredApi] فوق CredWriteW/CredReadW) لم
 * يُلمس أبدًا على ويندوز حقيقي. يعمل هذا الاختبار من workflow
 * sync-auto-live-test.yml على windows-latest فقط، ويُتخطى (Assume) على
 * أي نظام آخر فلا يكسر CI العادي.
 *
 * يستخدم profileId اختبار ثابتًا (ليس حسابًا حقيقيًا) وكلمة مرور اختبار،
 * وينظّف إدخال الخزنة وملف الإعدادات في النهاية دائمًا.
 */
class JnaVaultLiveTest {

    private val profileId = "123e4567-e89b-12d3-a456-426614174001"
    private val passphrase = "LiveVaultTestPassphrase123"

    private fun realStore(): WindowsCredentialStore {
        Assume.assumeTrue(
            "runs only on real Windows (JnaCredApi)",
            WindowsCredentialStoreFactory.isWindowsOs(),
        )
        return WindowsCredentialStore(JnaCredApi())
    }

    @After
    fun tearDown() {
        runCatching { WindowsCredentialStore(JnaCredApi()).delete(profileId) }
        runCatching { SyncStore.clear() }
    }

    @Test
    fun jnaSaveLoadDeleteRoundTrip() {
        val store = realStore()
        assertTrue("vault must report available on real Windows", store.available)
        assertTrue("CredWriteW must succeed on real Windows", store.save(profileId, passphrase.toCharArray()))
        assertEquals(
            "CredReadW must return the exact passphrase",
            passphrase,
            store.load(profileId)?.concatToString(),
        )
        assertTrue("CredDeleteW must succeed", store.delete(profileId))
        assertNull("entry must be gone after delete", store.load(profileId))
    }

    @Test
    fun syncSessionRestoreFromVaultAcrossRestart() {
        SyncStore.clear()
        val store = realStore()
        val session = SyncSession(store)
        session.link(profileId, passphrase)
        assertTrue("link must persist the passphrase to the vault", session.passphrasePersisted)
        assertTrue(session.isLinked)

        // جلسة جديدة كما بعد إعادة التشغيل: بلا كلمة مرور في الذاكرة،
        // والملف وحده لا يكفي — الخزنة هي التي تعيد الربط الصامت.
        val restarted = SyncSession(realStore())
        assertFalse("fresh session must start unlinked", restarted.isLinked)
        assertTrue("restoreFromVault must succeed on real Windows", restarted.restoreFromVault())
        assertTrue("restored session must be linked", restarted.isLinked)
        assertTrue(restarted.passphrasePersisted)
        assertEquals(passphrase, restarted.passphrase())
    }

    @Test
    fun vaultSaveFailureIsVisible() {
        // توثيق سلوك الفشل الصامت: الحفظ في خزنة غير متاحة يعيد false
        // بدل رمي استثناء — وهذا ما يجعل فشل الخزنة عند الربط صامتًا
        // في التطبيق (SyncSession.link). على ويندوز الحقيقي يجب أن
        // ينجح الحفظ؛ هذا الاختبار يثبت فقط أن المسار لا يرمي.
        val unavailable = WindowsCredentialStore(NoOpCredApi, available = false)
        assertFalse(unavailable.save(profileId, passphrase.toCharArray()))
        assertNull(unavailable.load(profileId))
    }
}
