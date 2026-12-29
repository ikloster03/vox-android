package ru.vox.core.audio.tinyasr

import ru.vox.core.debug.VoxDebugLog

/** TinyASR C API behind handles; faked in unit tests. 16 kHz mono float PCM in [-1, 1]. */
interface TinyAsrBackend {
    fun isAvailable(): Boolean
    val unavailableReason: String?

    /** Loads the uncompressed `.tzf` and Silero VAD; throws on failure. */
    fun load(asrPath: String, vadPath: String, threads: Int): Long
    fun free(models: Long)

    /** Throws when [language] is not supported by the model. */
    fun newSession(models: Long, language: String, beam: Int): Long

    /** Returns the events JSON array, or null when the native call failed. */
    fun push(session: Long, pcm: FloatArray, count: Int): String?
    fun finish(session: Long): String?
    fun freeSession(session: Long)
}

/** Failure of the native TinyASR pipeline; [code] is stable and PII-free. */
class TinyAsrException(val code: String, detail: String? = null, cause: Throwable? = null) :
    Exception(if (detail.isNullOrBlank()) code else "$code: $detail", cause)

/**
 * JNI binding for `libvox_tinyasr.so`. The library is loaded on first use; a missing ABI or a
 * link error only marks the backend unavailable.
 */
object TinyAsrNative : TinyAsrBackend {

    private const val TAG = "TinyAsrNative"
    private const val LIBRARY_NAME = "vox_tinyasr"

    /** API version of the pinned `include/tinyasr.h`. */
    private const val EXPECTED_VERSION = 10

    private val loadFailure: String? by lazy { loadLibrary() }

    private fun loadLibrary(): String? {
        val failure = try {
            System.loadLibrary(LIBRARY_NAME)
            val version = nativeVersion()
            if (version == EXPECTED_VERSION) {
                VoxDebugLog.i(TAG, "loaded $LIBRARY_NAME version=$version")
                null
            } else {
                "unexpected TinyASR API version $version (expected $EXPECTED_VERSION)"
            }
        } catch (t: Throwable) {
            VoxDebugLog.w(TAG, "System.loadLibrary failed: ${t.stackTraceToString()}")
            "${t.javaClass.simpleName}: ${t.message}"
        }
        if (failure != null) VoxDebugLog.w(TAG, "$LIBRARY_NAME unavailable: $failure")
        return failure
    }

    override fun isAvailable(): Boolean = loadFailure == null

    override val unavailableReason: String?
        get() = loadFailure

    override fun load(asrPath: String, vadPath: String, threads: Int): Long {
        requireAvailable()
        val err = arrayOfNulls<String>(1)
        val models = nativeLoadFile(asrPath, vadPath, err)
        if (models == 0L) throw TinyAsrException("load_failed", err[0])
        nativeSetThreads(models, threads)
        return models
    }

    override fun free(models: Long) = nativeFreeModels(models)

    override fun newSession(models: Long, language: String, beam: Int): Long {
        val err = arrayOfNulls<String>(1)
        val session = nativeSessionNew(models, language, beam, 0, err)
        if (session == 0L) throw TinyAsrException("session_failed", err[0])
        return session
    }

    override fun push(session: Long, pcm: FloatArray, count: Int): String? =
        nativeSessionPush(session, pcm, count)?.toString(Charsets.UTF_8)

    override fun finish(session: Long): String? =
        nativeSessionFinish(session)?.toString(Charsets.UTF_8)

    override fun freeSession(session: Long) = nativeSessionFree(session)

    private fun requireAvailable() {
        val failure = loadFailure
        if (failure != null) throw TinyAsrException("native_unavailable", failure)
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
    private external fun nativeSessionPush(session: Long, pcm: FloatArray, count: Int): ByteArray?

    @JvmStatic
    private external fun nativeSessionFinish(session: Long): ByteArray?

    @JvmStatic
    private external fun nativeSessionFree(session: Long)
}
