package ru.vox.assistant.device

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import kotlin.math.roundToInt
import ru.vox.core.debug.VoxDebugLog

/**
 * Controls the active media session via media key events and sets stream volumes
 * through [AudioManager]. Needs only normal permissions (MODIFY_AUDIO_SETTINGS).
 */
object MediaVolumeController {

    data class Result(
        val ok: Boolean,
        val message: String,
    )

    enum class MediaAction(val id: String, val keyCode: Int, val label: String) {
        PLAY_PAUSE("play_pause", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Пауза / воспроизведение"),
        NEXT("next", KeyEvent.KEYCODE_MEDIA_NEXT, "Следующий трек"),
        PREVIOUS("previous", KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Предыдущий трек"),
        STOP("stop", KeyEvent.KEYCODE_MEDIA_STOP, "Остановлено"),
        ;

        companion object {
            fun fromId(id: String): MediaAction? =
                entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }
        }
    }

    enum class VolumeStream(val id: String, val streamType: Int, val label: String) {
        MEDIA("media", AudioManager.STREAM_MUSIC, "мультимедиа"),
        RING("ring", AudioManager.STREAM_RING, "звонка"),
        ALARM("alarm", AudioManager.STREAM_ALARM, "будильника"),
        ;

        companion object {
            fun fromId(id: String): VolumeStream? =
                entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }
        }
    }

    fun mediaControl(context: Context, action: String): Result {
        val mediaAction = MediaAction.fromId(action)
            ?: return Result(
                false,
                "Неизвестное действие «$action». Допустимо: " +
                    MediaAction.entries.joinToString(", ") { it.id } + ".",
            )
        val audio = audioManager(context)
            ?: return Result(false, "Управление медиа недоступно на этом устройстве.")
        return runCatching {
            val now = SystemClock.uptimeMillis()
            audio.dispatchMediaKeyEvent(
                KeyEvent(now, now, KeyEvent.ACTION_DOWN, mediaAction.keyCode, 0),
            )
            audio.dispatchMediaKeyEvent(
                KeyEvent(now, now, KeyEvent.ACTION_UP, mediaAction.keyCode, 0),
            )
            Result(true, "${mediaAction.label}: команда отправлена активному плееру.")
        }.getOrElse {
            VoxDebugLog.e(TAG, "mediaControl ${mediaAction.id} failed: ${it.message}")
            Result(false, "Не удалось отправить медиа-команду: ${it.message}")
        }
    }

    fun setVolume(context: Context, stream: String, levelPercent: Int): Result {
        val volumeStream = VolumeStream.fromId(stream)
            ?: return Result(
                false,
                "Неизвестный поток «$stream». Допустимо: " +
                    VolumeStream.entries.joinToString(", ") { it.id } + ".",
            )
        if (levelPercent !in 0..100) {
            return Result(false, "Громкость должна быть от 0 до 100 %, получено $levelPercent.")
        }
        val audio = audioManager(context)
            ?: return Result(false, "Управление громкостью недоступно на этом устройстве.")
        return runCatching {
            val max = audio.getStreamMaxVolume(volumeStream.streamType)
            val min = audio.getStreamMinVolume(volumeStream.streamType)
            val index = percentToIndex(levelPercent, min, max)
            audio.setStreamVolume(volumeStream.streamType, index, AudioManager.FLAG_SHOW_UI)
            val actual = audio.getStreamVolume(volumeStream.streamType)
            val actualPercent = if (max > 0) (actual * 100f / max).roundToInt() else 0
            if (actual != index) {
                Result(
                    false,
                    "Система не применила громкость ${volumeStream.label}: " +
                        "сейчас $actualPercent % (возможно, включён режим «Не беспокоить»).",
                )
            } else {
                Result(true, "Громкость ${volumeStream.label}: $actualPercent %.")
            }
        }.getOrElse {
            VoxDebugLog.e(TAG, "setVolume ${volumeStream.id} failed: ${it.message}")
            Result(false, "Не удалось изменить громкость: ${it.message}")
        }
    }

    fun percentToIndex(levelPercent: Int, min: Int, max: Int): Int {
        if (max <= 0) return 0
        val raw = (levelPercent.coerceIn(0, 100) * max / 100f).roundToInt()
        return raw.coerceIn(min.coerceAtLeast(0), max)
    }

    private fun audioManager(context: Context): AudioManager? =
        context.getSystemService(AudioManager::class.java)

    private const val TAG = "MediaVolumeController"
}
