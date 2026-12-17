package ru.vox.core.audio

/**
 * Speech-to-text engine contract.
 */
interface SttEngine {
    val id: String

    suspend fun startListening(listener: SttListener)

    fun stopListening()

    fun destroy()
}

interface SttListener {
    fun onPartialResult(text: String)
    fun onFinalResult(text: String)
    fun onError(message: String)
    fun onListeningStarted() {}
    fun onListeningStopped() {}
}

sealed class SttState {
    data object Idle : SttState()
    data object Listening : SttState()
    data class Partial(val text: String) : SttState()
    data class Final(val text: String) : SttState()
    data class Error(val message: String) : SttState()
}
