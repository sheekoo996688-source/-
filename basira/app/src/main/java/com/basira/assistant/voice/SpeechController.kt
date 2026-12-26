package com.basira.assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.os.VibrationEffect
import android.os.Vibrator
import com.basira.assistant.commands.AndroidCommandExecutor
import java.util.ArrayDeque
import java.util.Locale

class SpeechController(
    private val context: Context,
    private val onState: (String) -> Unit,
    private val onListeningChange: (Boolean) -> Unit,
    private val onPickDocument: () -> Unit
) : SpeechControls {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = AndroidCommandExecutor(context, this, onPickDocument) { text ->
        mainHandler.post { speak(text) }
    }
    private val dialogue = DialogueManager(executor)
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null
    private var wakeWordMode = false
    private var listening = false
    private var paused = false
    private var generation = 0
    private val queue = ArrayDeque<String>()
    private var currentSentence: String? = null
    private var lastSpoken: String = ""
    private var lastSentence: String = ""
    private var speechRate = 1f
    private var pitch = 1f

    init {
        tts = TextToSpeech(context) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            tts?.language = Locale("ar", "EG")
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        if (utteranceId != currentUtteranceId) return@post
                        currentSentence = null
                        speakNext()
                    }
                }

                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        if (utteranceId == currentUtteranceId) {
                            currentSentence = null
                            speakNext()
                        }
                    }
                }
            })
            pendingSpeech?.let {
                pendingSpeech = null
                speak(it)
            }
        }
    }

    fun handleText(text: String) {
        if (ArabicText.normalize(text) == "اسكت") {
            wakeWordMode = false
            stopReading()
            dialogue.interrupt()
            onState("تم إيقاف القراءة")
            return
        }
        val response = dialogue.handleText(text)
        onState(response)
        if (response.isNotBlank()) {
            val isError = listOf("لم ", "تعذر", "غير ", "لا ", "غير مدعوم", "غير متاح").any { response.contains(it) }
            vibrate(if (isError) longArrayOf(80, 80, 80) else longArrayOf(40))
            speak(response)
        }
    }

    fun startListening() {
        wakeWordMode = false
        stopReading()
        startRecognition()
    }

    fun startWakeWordLoop() {
        wakeWordMode = true
        if (currentSentence == null && queue.isEmpty()) startRecognition()
    }

    fun stopListening() {
        wakeWordMode = false
        listening = false
        recognizer?.stopListening()
        onListeningChange(false)
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        if (!ttsReady) {
            pendingSpeech = text
            return
        }
        recognizer?.stopListening()
        listening = false
        onListeningChange(false)
        generation++
        queue.clear()
        queue.addAll(splitSentences(text))
        lastSpoken = text
        paused = false
        currentSentence = null
        speakNext()
    }

    fun setSpeechRate(value: Float) {
        speechRate = value.coerceIn(0.5f, 2f)
        tts?.setSpeechRate(speechRate)
    }

    fun setPitch(value: Float) {
        pitch = value.coerceIn(0.5f, 2f)
        tts?.setPitch(pitch)
    }

    override fun stopReading() {
        paused = true
        generation++
        currentSentence?.let { queue.addFirst(it) }
        currentSentence = null
        tts?.stop()
        recognizer?.stopListening()
        listening = false
        onListeningChange(false)
        if (wakeWordMode) mainHandler.postDelayed({ startRecognition() }, 300)
    }

    override fun resumeReading() {
        if (queue.isEmpty()) {
            if (lastSpoken.isNotBlank()) speak(lastSpoken) else onState("لا يوجد نص متبقٍ")
            return
        }
        paused = false
        speakNext()
    }

    override fun repeatReading() {
        val text = lastSentence.ifBlank { lastSpoken }
        if (text.isBlank()) onState("لا يوجد نص مسموع سابقًا") else speak(text)
    }

    fun shutdown() {
        generation++
        recognizer?.destroy()
        recognizer = null
        tts?.shutdown()
        tts = null
    }

    private var currentUtteranceId: String? = null

    private fun speakNext() {
        if (paused || !ttsReady) return
        val sentence = queue.pollFirst() ?: run {
            if (wakeWordMode) startRecognition()
            return
        }
        currentSentence = sentence
        lastSentence = sentence
        val id = "basira_${generation}_${System.currentTimeMillis()}"
        currentUtteranceId = id
        tts?.speak(sentence, TextToSpeech.QUEUE_FLUSH, null, id)
    }

    private fun startRecognition() {
        if (listening) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onState("التعرف على الكلام غير متاح على هذا الجهاز")
            return
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).also { instance ->
                instance.setRecognitionListener(recognitionListener)
            }
        }
        val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG")
        }
        listening = true
        onListeningChange(true)
        onState(if (wakeWordMode) "قل يا بصيرة" else "اسمع الآن")
        runCatching { recognizer?.startListening(intent) }.onFailure {
            listening = false
            onListeningChange(false)
            onState("تعذر تشغيل الميكروفون")
        }
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull().orEmpty()
            if (ArabicText.normalize(partial).contains("اسكت")) {
                wakeWordMode = false
                stopReading()
                dialogue.interrupt()
                onState("تم إيقاف القراءة")
            }
        }

        override fun onResults(results: Bundle?) {
            listening = false
            onListeningChange(false)
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull().orEmpty()
            if (text.isBlank()) {
                restartIfNeeded()
                return
            }
            if (wakeWordMode) {
                val normalized = ArabicText.normalize(text)
                if (!normalized.contains("يا بصيره")) {
                    restartIfNeeded()
                    return
                }
                val command = text.replace(Regex("يا\\s+بصير[ةه]", RegexOption.IGNORE_CASE), "")
                    .trim().trimStart('،', ',')
                if (command.isBlank()) {
                    onState("أستمع لأمرك")
                    restartIfNeeded()
                } else {
                    handleText(command)
                }
            } else {
                handleText(text)
            }
        }

        override fun onError(error: Int) {
            listening = false
            onListeningChange(false)
            if (wakeWordMode && error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS &&
                error != SpeechRecognizer.ERROR_CLIENT
            ) {
                mainHandler.postDelayed({ startRecognition() }, 400)
            } else {
                onState("تعذر التعرف على الكلام. تأكد من الميكروفون وصلاحية RECORD_AUDIO.")
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun restartIfNeeded() {
        if (wakeWordMode) mainHandler.postDelayed({ startRecognition() }, 300)
    }

    private fun splitSentences(text: String): List<String> =
        text.split(Regex("(?<=[.!؟?])\\s+")).map { it.trim() }.filter { it.isNotBlank() }

    private fun vibrate(pattern: LongArray) {
        val vibrator = context.getSystemService(Vibrator::class.java)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            if (pattern.size == 1) {
                vibrator.vibrate(VibrationEffect.createOneShot(pattern[0], VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            }
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(pattern, -1)
        }
    }
}
