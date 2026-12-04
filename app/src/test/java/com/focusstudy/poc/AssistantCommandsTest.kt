package com.focusstudy.poc

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** اختبارات الأوامر الموسّعة للمساعد (بلا مفتاح ولا شبكة). */
class AssistantCommandsTest {

    private val today = LocalDate.of(2026, 12, 1)
    private val zone = ZoneId.of("Africa/Cairo")

    private val snapshot = AssistantSnapshot(
        userName = "أحمد",
        openTasks = listOf(
            AssistantTaskRef(1, "مراجعة فيزياء"),
            AssistantTaskRef(2, "حل واجب رياضيات"),
            AssistantTaskRef(3, "مراجعة كيمياء")
        ),
        context = AssistantContext(habitNames = mapOf(10L to "شرب مياه", 11L to "رياضة"))
    )

    private fun run(text: String, snap: AssistantSnapshot = snapshot): AssistantReply =
        AssistantEngine.reply(text, snap, AssistantSettings(), emptyList(), "", today, zone)

    private fun cmd(text: String, snap: AssistantSnapshot = snapshot): CommandResult? {
        val original = text.trim().lowercase()
        return AssistantCommandParser.parse(original, AssistantEngine.normalizeArabic(original), snap, today, zone)
    }

    @Test fun expenseWithAmountAndCategory() {
        val a = cmd("صرفت 50 على أكل")?.action as AssistantAction.AddMoney
        assertEquals(false, a.income)
        assertEquals(50.0, a.amount, 0.0)
        assertEquals("أكل", a.category)
    }

    @Test fun arabicIndicDigitsExpense() {
        val a = cmd("دفعت ١٢٠ جنيه على مواصلات")?.action as AssistantAction.AddMoney
        assertEquals(120.0, a.amount, 0.0)
    }

    @Test fun incomeSalary() {
        val a = cmd("قبضت 3000 مرتب")?.action as AssistantAction.AddMoney
        assertEquals(true, a.income)
        assertEquals(3000.0, a.amount, 0.0)
    }

    @Test fun expenseWithoutAmountIsNotCommand() {
        assertNull(cmd("صرفت كام النهاردة"))
    }

    @Test fun moodGood() {
        val a = cmd("مزاجي كويس النهاردة")?.action as AssistantAction.LogMood
        assertEquals(4, a.mood)
    }

    @Test fun moodBadBeatsGood() {
        val a = cmd("مزاجي مش كويس")?.action as AssistantAction.LogMood
        assertEquals(2, a.mood)
    }

    @Test fun moodQuestionIsNotCommand() {
        assertNull(cmd("مزاجي ايه"))
    }

    @Test fun caloriesMeal() {
        val a = cmd("أكلت كشري 600 سعرة")?.action as AssistantAction.AddCalories
        assertEquals(600, a.calories)
        assertTrue(a.name.contains("كشري"))
    }

    @Test fun addHabit() {
        val a = cmd("ضيف عادة قراءة")?.action as AssistantAction.AddHabit
        assertEquals("قراءة", a.name)
    }

    @Test fun addExistingHabitIsRefused() {
        val r = cmd("ضيف عادة شرب مياه")
        assertNotNull(r)
        assertNull(r!!.action)
    }

    @Test fun logHabitByName() {
        val a = cmd("خلصت عادة شرب مياه")?.action as AssistantAction.LogHabit
        assertEquals(10L, a.habitId)
    }

    @Test fun postponeTaskToTomorrow() {
        val a = cmd("أجل مراجعة فيزياء لبكرة")?.action as AssistantAction.RescheduleTask
        assertEquals(1L, a.taskId)
    }

    @Test fun postponeAmbiguousAsksWhich() {
        val r = cmd("أجل مراجعة")
        assertNotNull(r)
        assertNull(r!!.action)
        assertTrue(r.chips.size >= 2)
    }

    @Test fun deleteNeedsConfirmation() {
        val r = cmd("امسح مهمة حل واجب رياضيات")
        assertNotNull(r)
        assertNull(r!!.action)
        assertTrue(r.chips.first().contains("مسح"))
    }

    @Test fun confirmedDeleteExecutes() {
        val a = cmd("أكّد مسح حل واجب رياضيات")?.action as AssistantAction.DeleteTask
        assertEquals(2L, a.taskId)
    }

    @Test fun renameTask() {
        val a = cmd("غيّر اسم مهمة مراجعة كيمياء إلى مراجعة عضوية")?.action as AssistantAction.RenameTask
        assertEquals(3L, a.taskId)
        assertEquals("مراجعة عضوية", a.newTitle)
    }

    @Test fun openPrayerTimes() {
        val a = cmd("افتح مواقيت الصلاة")?.action as AssistantAction.OpenScreen
        assertEquals("prayer_times", a.route)
    }

    @Test fun addTaskStillWorks() {
        val reply = run("ضيف مهمة مراجعة فيزياء بكرة الساعة 6")
        assertTrue(reply.action is AssistantAction.AddTask)
    }

    @Test fun completeTaskStillWorks() {
        val reply = run("خلصت مراجعة فيزياء")
        assertTrue(reply.action is AssistantAction.CompleteTask)
    }

    @Test fun engineRoutesExpenseThroughReply() {
        val reply = run("صرفت 75 على بنزين")
        assertTrue(reply.action is AssistantAction.AddMoney)
    }

    @Test fun startAdhkarOpensTheCallAndResponseSession() {
        val a = cmd("ابدأ الأذكار")?.action as AssistantAction.OpenScreen
        assertEquals("adhkar_start", a.route)
        val b = cmd("شغل الأذكار")?.action as AssistantAction.OpenScreen
        assertEquals("adhkar_start", b.route)
        val c = cmd("افتح الأذكار")?.action as AssistantAction.OpenScreen
        assertEquals("adhkar", c.route)
    }

    @Test fun remindMeBecomesATaskWithDueTime() {
        val reply = run("ذكرني اتصل بأمي بكرة الساعة 5")
        val a = reply.action as AssistantAction.AddTask
        assertTrue(a.title.contains("اتصل"))
        assertNotNull(a.dueAt)
    }
}
