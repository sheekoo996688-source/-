package com.basira.assistant

import com.basira.assistant.voice.Command
import com.basira.assistant.voice.CommandHandler
import com.basira.assistant.voice.DialogueManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DialogueManagerTest {
    private class FakeHandler : CommandHandler {
        val executed = mutableListOf<Command>()

        override fun execute(command: Command): String {
            executed += command
            return "تم: ${command::class.simpleName}"
        }

        override fun confirmation(command: Command): String? =
            if (command is Command.CallContact) "سأتصل بـ ${command.name}. هل أؤكد؟" else null
    }

    @Test
    fun asksForConfirmationBeforeSensitiveAction() {
        val handler = FakeHandler()
        val dialogue = DialogueManager(handler)
        val prompt = dialogue.handleText("اتصل بأحمد")
        assertTrue(prompt.contains("هل أؤكد"))
        assertTrue(handler.executed.isEmpty())
        dialogue.handleText("نعم")
        assertEquals(1, handler.executed.size)
        assertTrue(handler.executed.single() is Command.CallContact)
    }

    @Test
    fun cancellationPreventsSensitiveAction() {
        val handler = FakeHandler()
        val dialogue = DialogueManager(handler)
        dialogue.handleText("اتصل بأحمد")
        assertEquals("تم إلغاء الأمر", dialogue.handleText("لا"))
        assertTrue(handler.executed.isEmpty())
    }

    @Test
    fun asksOnlyForMissingMessageText() {
        val handler = FakeHandler()
        val dialogue = DialogueManager(handler)
        val question = dialogue.handleText("ابعت رسالة لمحمد")
        assertEquals("ما نص الرسالة؟", question)
        dialogue.handleText("مرحبا")
        val message = handler.executed.filterIsInstance<Command.SendMessage>().single()
        assertEquals("مرحبا", message.text)
    }

    @Test
    fun correctionReplacesPendingCommand() {
        val handler = FakeHandler()
        val dialogue = DialogueManager(handler)
        dialogue.handleText("اتصل بأحمد")
        dialogue.handleText("لا أقصد افتح الخرائط")
        assertTrue(handler.executed.filterIsInstance<Command.OpenApp>().isNotEmpty())
        assertTrue(handler.executed.filterIsInstance<Command.CallContact>().isEmpty())
    }
}
