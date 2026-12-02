package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantParserTest {
    @Test fun addTaskWithMinutes() =
        assertEquals(AssistantCommand.AddTask("مذاكرة", 45), AssistantParser.parse("ضيف مهمة مذاكرة ٤٥ دقيقة"))
    @Test fun addTaskDefault() =
        assertEquals(AssistantCommand.AddTask("غسيل", 30), AssistantParser.parse("ضيف مهمة غسيل"))
    @Test fun mood() = assertEquals(AssistantCommand.LogMood(4), AssistantParser.parse("مزاجي 4"))
    @Test fun spend() = assertEquals(AssistantCommand.Spend(50.0, "أكل"), AssistantParser.parse("صرفت 50 على أكل"))
    @Test fun unknown() = assertEquals(AssistantCommand.Unknown, AssistantParser.parse("هلا"))
}
