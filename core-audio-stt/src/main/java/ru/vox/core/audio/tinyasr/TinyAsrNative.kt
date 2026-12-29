package ru.vox.core.audio.tinyasr

import ru.vox.core.debug.VoxDebugLog

/**
 * JNI façade for [libvox_tinyasr]. Load is lazy and failure-safe:
 * [isAvailable] stays false when the ABI/.so is missing — callers must fall back.
 */
object TinyAsrNative {

    const val TAG = "TinyAsrNative"
    const val LIBRARY_NAME = "vox_tinyasr"

    @Volatile
    private var loadAttempted: Boolean = false

    @Volatile
    private var available: Boolean = false

    @Volatile
    private var loadError: String? = null

    fun isAvailable(): Boolean {
        ensureLoaded()
        return available
    }

    fun loadErrorOrNull(): String? {
        ensureLoaded()
        return loadError
    }

    @Synchronized
    private fun ensureLoaded() {
        if (loadAttempted) return
        loadAttempted = true
        try {
            System.loadLibrary(LIBRARY_NAME)
            val ver = nativeVersion()
            available = true
            loadError = null
            VoxDebugLog.i(TAG, "loaded $LIBRARY_NAME version=$ver")
        } catch (t: Throwable) {
            available = false
            loadError = t.javaClass.simpleName + (t.message?.let { ": $it" } ?: "")
            VoxDebugLog.w(TAG, "native library unavailable: $loadError")
        }
    }

    /** Test hook — resets load state (JVM unit tests across modules). */
    @Synchronized
    fun resetForTests(availableOverride: Boolean? = null, error: String? = null) {
        loadAttempted = availableOverride != null
        available = availableOverride ?: false
        loadError = error
    }

    fun version(): Int {
        if (!isAvailable()) return -1
        return runCatching { nativeVersion() }.getOrDefault(-1)
    }

    fun loadFile(asrPath: String, vadPath: String): Long {
        checkAvailable()
        val err = arrayOfNulls<String>(1)
        val handle = nativeLoadFile(asrPath, vadPath, err)
        if (handle == 0L) {
            throw IllegalStateException(err[0] ?: "tinyasr_load_file failed")
        }
        return handle
    }

    fun freeModels(handle: Long) {
        if (handle == 0L || !available) return
        runCatching { nativeFreeModels(handle) }
    }

    fun setThreads(handle: Long, threads: Int) {
        if (handle == 0L || !available) return
        nativeSetThreads(handle, threads)
    }

    fun sessionNew(models: Long, lang: String, beam: Int = 4, lowCpu: Int = 0): Long {
        checkAvailable()
        val err = arrayOfNulls<String>(1)
        val session = nativeSessionNew(models, lang, beam, lowCpu, err)
        if (session == 0L) {
            throw IllegalStateException(err[0] ?: "tinyasr_session_new failed")
        }
        return session
    }

    fun sessionPush(session: Long, pcm: FloatArray): String? {
        if (session == 0L || !available) return null
        return nativeSessionPush(session, pcm)
    }

    fun sessionFinish(session: Long): String? {
        if (session == 0L || !available) return null
        return nativeSessionFinish(session)
    }

    fun sessionFree(session: Long) {
        if (session == 0L || !available) return
        runCatching { nativeSessionFree(session) }
    }

    fun langCount(models: Long): Int {
        if (models == 0L || !available) return 0
        return nativeLangCount(models)
    }

    fun lang(models: Long, index: Int): String? {
        if (models == 0L || !available) return null
        return nativeLang(models, index)
    }

    private fun checkAvailable() {
        if (!isAvailable()) {
            throw IllegalStateException(loadError ?: "libvox_tinyasr unavailable")
        }
    }

    @JvmStatic
    private external fun nativeVersion(): Int

    @JvmStatic
    private external fun nativeLoadFile(asrPath: String, vadPath: String, errOut: Array<String?>): Long

    @JvmStatic
    private external fun nativeFreeModels(handle: Long)

    @JvmStatic
    private external fun nativeSetThreads(handle: Long, threads: Int)

    @JvmStatic
    private external fun nativeSessionNew(
        models: Long,
        lang: String?,
        beam: Int,
        lowCpu: Int,
        errOut: Array<String?>,
    ): Long

    @JvmStatic
    private external fun nativeSessionPush(session: Long, pcm: FloatArray): String?

    @JvmStatic
    private external fun nativeSessionFinish(session: Long): String?

    @JvmStatic
    private external fun nativeSessionFree(session: Long)

    @JvmStatic
    private external fun nativeLangCount(models: Long): Int

    @JvmStatic
    private external fun nativeLang(models: Long, index: Int): String?
}
