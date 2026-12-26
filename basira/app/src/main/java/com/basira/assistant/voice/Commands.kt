package com.basira.assistant.voice

enum class MessageChannel {
    SMS,
    WHATSAPP
}

enum class VolumeAction {
    UP,
    DOWN,
    MUTE
}

sealed interface Command {
    data class OpenApp(val name: String) : Command
    data class CallContact(val name: String, val phone: String? = null) : Command
    object ReadCallLog : Command
    data class SendMessage(
        val contact: String?,
        val text: String?,
        val channel: MessageChannel,
        val phone: String? = null
    ) : Command
    object ReadNotifications : Command
    object ReadScreen : Command
    object GoBack : Command
    object GoHome : Command
    data class Click(val text: String) : Command
    data class CameraQuery(val query: String) : Command
    data class LocationQuery(val query: String? = null) : Command
    data class Directions(val destination: String) : Command
    data class Nearest(val place: String) : Command
    data class NavigationStatus(val query: String) : Command
    object TimeDate : Command
    data class Reminder(val text: String, val whenText: String? = null) : Command
    object StopReading : Command
    object ResumeReading : Command
    object Repeat : Command
    data class Flashlight(val on: Boolean) : Command
    data class Volume(val action: VolumeAction) : Command
    object Battery : Command
    data class SaveNote(val text: String) : Command
    object ReadNotes : Command
    data class Search(val query: String) : Command
    data class YouTube(val query: String) : Command
    data class Translate(val text: String, val target: String? = null) : Command
    data class Math(val expression: String) : Command
    data class Weather(val place: String? = null) : Command
    object Emergency : Command
    object ReadDocument : Command
    data class ReadWebPage(val url: String? = null) : Command
    data class Correction(val replacement: String) : Command
    object Cancel : Command
    data class Question(val text: String) : Command
    data class Conversation(val text: String) : Command
    data class Unknown(val text: String) : Command
}

interface CommandHandler {
    fun execute(command: Command): String
    fun confirmation(command: Command): String? = null
    fun resolveText(text: String): Command? = null
    fun clearPending() {}
}

interface SpeechControls {
    fun stopReading()
    fun resumeReading()
    fun repeatReading()
}
