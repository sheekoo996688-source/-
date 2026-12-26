package com.basira.assistant.voice

class DialogueManager(
    private val handler: CommandHandler,
    private val parser: CommandParser = CommandParser()
) {
    private var pendingConfirmation: Command? = null
    private var pendingPrompt: String? = null
    private var pendingInput: Command? = null

    fun handleText(text: String): String {
        if (ArabicText.isNo(text) || ArabicText.normalize(text) == "اسكت") {
            clearPending()
            return "تم إلغاء الأمر"
        }
        if (ArabicText.containsAny(text, "لا اقصد", "صحح", "غير الامر")) {
            clearPending()
            val replacement = replacement(text)
            return if (replacement.isBlank()) "ماذا تقصد؟" else handleText(replacement)
        }

        val confirmation = pendingConfirmation
        if (confirmation != null) {
            return when {
                ArabicText.isYes(text) -> {
                    val response = handler.execute(confirmation)
                    clearPending()
                    response
                }
                ArabicText.isNo(text) -> {
                    clearPending()
                    "تم إلغاء الأمر"
                }
                else -> pendingPrompt ?: "هل أؤكد تنفيذ الأمر؟"
            }
        }

        handler.resolveText(text)?.let { resolved ->
            return executeOrConfirm(resolved)
        }

        pendingInput?.let { pending ->
            val updated = withInput(pending, text)
            val question = inputQuestion(updated)
            if (question != null) {
                pendingInput = updated
                return question
            }
            pendingInput = null
            return executeOrConfirm(updated)
        }

        val command = parser.parse(text)
        return when (command) {
            is Command.Cancel -> {
                clearPending()
                "تم إلغاء الأمر"
            }
            is Command.Correction -> {
                clearPending()
                if (command.replacement.isBlank()) "ماذا تقصد؟" else handleText(command.replacement)
            }
            else -> {
                val question = inputQuestion(command)
                if (question != null) {
                    pendingInput = command
                    question
                } else {
                    executeOrConfirm(command)
                }
            }
        }
    }

    fun interrupt() {
        clearPending()
    }

    private fun executeOrConfirm(command: Command): String {
        val prompt = handler.confirmation(command)
        if (prompt != null) {
            pendingConfirmation = command
            pendingPrompt = prompt
            return prompt
        }
        return handler.execute(command)
    }

    private fun inputQuestion(command: Command): String? = when (command) {
        is Command.OpenApp -> if (command.name.isBlank()) "ما التطبيق الذي تريد فتحه؟" else null
        is Command.CallContact -> if (command.name.isBlank()) "من الشخص الذي تريد الاتصال به؟" else null
        is Command.SendMessage -> when {
            command.contact.isNullOrBlank() -> "من الشخص الذي تريد إرسال الرسالة إليه؟"
            command.text.isNullOrBlank() -> "ما نص الرسالة؟"
            else -> null
        }
        is Command.Click -> if (command.text.isBlank()) "على أي عنصر تريد الضغط؟" else null
        is Command.SaveNote -> if (command.text.isBlank()) "ما الملحوظة التي تريد حفظها؟" else null
        is Command.Search -> if (command.query.isBlank()) "عمّ تريد البحث؟" else null
        is Command.YouTube -> if (command.query.isBlank()) "عمّ تريد البحث على يوتيوب؟" else null
        is Command.Math -> if (command.expression.isBlank()) "ما العملية الحسابية؟" else null
        is Command.Nearest -> if (command.place.isBlank()) "ما المكان القريب الذي تبحث عنه؟" else null
        is Command.Reminder -> if (command.whenText.isNullOrBlank()) "متى تذكرني؟" else null
        is Command.Weather -> if (command.place.isNullOrBlank()) "ما المدينة التي تريد معرفـة طقسها؟" else null
        is Command.Translate -> when {
            command.text.isBlank() -> "ما النص الذي تريد ترجمته؟"
            command.target == null -> "إلى أي لغة تريد الترجمة؟"
            else -> null
        }
        is Command.Directions -> if (command.destination.isBlank()) "إلى أين تريد التوجيه؟" else null
        is Command.ReadWebPage -> if (command.url.isNullOrBlank()) "ما رابط الصفحة؟" else null
        else -> null
    }

    private fun withInput(command: Command, input: String): Command = when (command) {
        is Command.OpenApp -> command.copy(name = input)
        is Command.CallContact -> command.copy(name = input)
        is Command.SendMessage -> when {
            command.contact.isNullOrBlank() -> command.copy(contact = input)
            else -> command.copy(text = input)
        }
        is Command.Click -> command.copy(text = input)
        is Command.SaveNote -> command.copy(text = input)
        is Command.Search -> command.copy(query = input)
        is Command.YouTube -> command.copy(query = input)
        is Command.Math -> command.copy(expression = input)
        is Command.Nearest -> command.copy(place = input)
        is Command.Reminder -> command.copy(
            text = if (command.text.isBlank()) "تذكير" else command.text,
            whenText = if (command.whenText.isNullOrBlank()) input else command.whenText
        )
        is Command.Weather -> command.copy(place = input)
        is Command.Translate -> when {
            command.text.isBlank() -> command.copy(text = input)
            else -> command.copy(target = languageCode(input))
        }
        is Command.Directions -> command.copy(destination = input)
        is Command.ReadWebPage -> command.copy(url = input)
        else -> command
    }

    private fun languageCode(input: String): String? {
        val text = ArabicText.normalize(input)
        return when {
            text.contains("انجليز") -> "en"
            text.contains("فرنس") -> "fr"
            text.contains("المان") -> "de"
            text.contains("عرب") -> "ar"
            else -> null
        }
    }

    private fun replacement(text: String): String {
        val lower = text.lowercase()
        val marker = listOf("لا اقصد", "لا أقصد", "صحح", "غير الامر", "غيّر الأمر").firstOrNull { lower.contains(it) } ?: return ""
        val index = lower.indexOf(marker)
        return text.substring(index + marker.length).trim()
    }

    private fun clearPending() {
        pendingConfirmation = null
        pendingPrompt = null
        pendingInput = null
        handler.clearPending()
    }
}
