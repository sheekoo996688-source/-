package com.basira.assistant

import com.basira.assistant.voice.Command
import com.basira.assistant.voice.CommandParser
import com.basira.assistant.voice.MessageChannel
import com.basira.assistant.voice.VolumeAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandParserTest {
    private val parser = CommandParser()

    @Test
    fun understandsEgyptianCommands() {
        assertEquals(Command.OpenApp("واتساب"), parser.parse("افتح واتساب"))
        assertEquals(Command.OpenApp("الكاميرا"), parser.parse("افتح الكاميرا"))
        assertEquals(Command.TimeDate, parser.parse("كم الساعة؟"))
        assertEquals(Command.TimeDate, parser.parse("الساعة كام"))
        assertEquals(Command.StopReading, parser.parse("أوقف القراءة"))
        assertEquals(Command.LocationQuery(), parser.parse("أنا فين"))
        assertEquals(Command.Volume(VolumeAction.MUTE), parser.parse("اكتمه"))
    }

    @Test
    fun extractsContactAndMessage() {
        val call = parser.parse("اتصل بأحمد") as Command.CallContact
        assertTrue(call.name.contains("أحمد"))

        val message = parser.parse("ابعت واتساب لمحمد وقول له أهلا") as Command.SendMessage
        assertEquals(MessageChannel.WHATSAPP, message.channel)
        assertTrue(message.contact.orEmpty().contains("محمد"))
        assertEquals("أهلا", message.text)
    }

    @Test
    fun understandsCorrectionAndCancellation() {
        val correction = parser.parse("لا أقصد، افتح الخرائط") as Command.Correction
        assertTrue(correction.replacement.contains("الخرائط"))
        assertEquals(Command.Cancel, parser.parse("اسكت"))
    }

    @Test
    fun distinguishesReminderFromClockQuestion() {
        val reminder = parser.parse("فكرني بالدوا بعد 10 دقائق") as Command.Reminder
        assertEquals("بالدوا", reminder.text)
        assertTrue(reminder.whenText.orEmpty().contains("10"))
        assertEquals(Command.TimeDate, parser.parse("كم الساعة؟"))
        assertEquals(Command.TimeDate, parser.parse("الساعة كام"))
    }

    @Test
    fun extractsMathAndDirections() {
        assertEquals(Command.Math("2+3*4"), parser.parse("احسب 2+3*4"))
        val directions = parser.parse("وجهني إلى المنزل") as Command.Directions
        assertEquals("المنزل", directions.destination)
        assertTrue(parser.parse("وجهني إلى أقرب صيدلية") is Command.Nearest)
    }
}
