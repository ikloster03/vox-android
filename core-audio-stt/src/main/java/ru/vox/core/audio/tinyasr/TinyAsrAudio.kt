package ru.vox.core.audio.tinyasr

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import ru.vox.core.audio.AudioFocusController
import ru.vox.core.debug.VoxDebugLog

internal const val TINYASR_SAMPLE_RATE = 16_000

/** 80 ms: two TinyASR VAD frames. */
internal const val TINYASR_CHUNK_SAMPLES = 1_280

internal interface TinyAsrFocus {
    fun request(): Boolean
    fun abandon()
}

/** Microphone capture owned by one worker thread; only [stop] may come from another thread. */
internal interface TinyAsrCapture {
    fun start()

    /** Blocks for up to one chunk; returns samples read or a negative error code. */
    fun read(buffer: ShortArray): Int

    /** Ends recording at once and unblocks [read]. Idempotent. */
    fun stop()

    /** Stops and frees the recorder. Idempotent. */
    fun release()
}

internal class ExclusiveTinyAsrFocus(context: Context) : TinyAsrFocus {
    private val controller = AudioFocusController(context)
    override fun request(): Boolean = controller.requestExclusive()
    override fun abandon() = controller.abandon()
}

internal class AudioRecordCapture : TinyAsrCapture {

    private val lock = Any()
    private val record: AudioRecord = create()
    private var stopped = false
    private var released = false

    // RECORD_AUDIO is requested by every caller; a missing grant surfaces as SecurityException.
    @SuppressLint("MissingPermission")
    private fun create(): AudioRecord {
        val minBuffer = AudioRecord.getMinBufferSize(
            TINYASR_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) throw TinyAsrException("audio_unavailable", "minBuffer=$minBuffer")
        // 4 s of headroom while a slower full-context pass runs on the reading thread.
        val created = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            TINYASR_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, TINYASR_SAMPLE_RATE * 2 * 4),
        )
        if (created.state != AudioRecord.STATE_INITIALIZED) {
            created.release()
            throw TinyAsrException("audio_unavailable", "AudioRecord not initialized")
        }
        return created
    }

    override fun start() {
        synchronized(lock) {
            if (stopped) return
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw TinyAsrException("audio_unavailable", "AudioRecord did not start")
            }
        }
    }

    override fun read(buffer: ShortArray): Int = record.read(buffer, 0, buffer.size)

    override fun stop() {
        synchronized(lock) {
            if (stopped) return
            stopped = true
            try {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
            } catch (e: IllegalStateException) {
                VoxDebugLog.w(TAG, "AudioRecord.stop failed: ${e.stackTraceToString()}")
            }
        }
    }

    override fun release() {
        synchronized(lock) {
            if (released) return
            try {
                stop()
            } finally {
                released = true
                record.release()
            }
        }
    }

    private companion object {
        const val TAG = "TinyAsrStt"
    }
}
