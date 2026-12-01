package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudToolMapperTest {
    private val snap = AssistantSnapshot(
        userName = "أحمد",
        openTasks = listOf(AssistantTaskRef(1, "مراجعة فيزياء"), AssistantTaskRef(2, "واجب")),
        context = AssistantContext(habitNames = mapOf(10L to "شرب مياه"))
    )

    @Test fun completeByTitle() {
        val a = CloudToolMapper.map("complete_task", mapOf("title" to "مراجعة فيزياء"), snap)
        assertEquals(AssistantAction.CompleteTask(1, "مراجعة فيزياء"), a)
    }

    @Test fun unknownTaskIsIgnored() {
        assertNull(CloudToolMapper.map("complete_task", mapOf("title" to "مش موجودة"), snap))
    }

    @Test fun moneyParsesStringAmount() {
        val a = CloudToolMapper.map("add_money", mapOf("kind" to "income", "amount" to "300"), snap) as AssistantAction.AddMoney
        assertTrue(a.income)
        assertEquals(300.0, a.amount, 0.0)
    }

    @Test fun badMoodRejected() {
        assertNull(CloudToolMapper.map("log_mood", mapOf("mood" to 9), snap))
    }

    @Test fun deleteIsNeverAnAction() {
        assertNull(CloudToolMapper.map("delete_task", mapOf("title" to "واجب"), snap))
        assertEquals("أكّد مسح واجب", CloudToolMapper.deleteChip(mapOf("title" to "واجب"), snap))
    }

    @Test fun unknownRouteRejected() {
        assertNull(CloudToolMapper.map("open_screen", mapOf("route" to "evil"), snap))
        assertTrue(CloudToolMapper.map("open_screen", mapOf("route" to "goals"), snap) is AssistantAction.OpenScreen)
    }

    @Test fun contextHasNoNotesAndListsTitles() {
        val c = AssistantCloud.buildContext(snap, "منظم")
        assertTrue(c.contains("مراجعة فيزياء"))
        assertTrue(c.contains("شرب مياه"))
    }
}
