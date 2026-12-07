package com.focusstudy.poc

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** يرسم قارئ المصحف المطبوع مباشرة (بلا إقلاع التطبيق): السحب لليمين يفتح الصفحة التالية، واليسار يعود. */
@RunWith(AndroidJUnit4::class)
class MushafPagerComposeTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun swipeRightGoesToNextPageAndLeftGoesBack() {
        val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val index = QuranData.loadIndex(ctx)
        assertNotNull("quran index must load", index)
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MushafPagerScreen(index = index!!, initialPage = 10, onBack = {}, onShowTextReader = {})
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("صفحة ١٠ من ٦٠٤", substring = true).assertExists()
        rule.onRoot().performTouchInput { swipeRight() }
        rule.waitForIdle()
        val afterRight = MushafPrefs.lastPage(ctx)
        rule.onRoot().performTouchInput { swipeLeft() }
        rule.waitForIdle()
        val afterLeft = MushafPrefs.lastPage(ctx)
        android.util.Log.i("MushafPagerQA", "start=10 afterSwipeRight=$afterRight afterSwipeLeftFromThere=$afterLeft")
        assertEquals("swipe right must open the NEXT page (11); saved page after it", 11, afterRight)
        assertEquals("swipe left must come back to 10", 10, afterLeft)
    }
}
