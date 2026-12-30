package ru.vox.core.audio.tinyasr

class FakeTinyAsrBackend : TinyAsrBackend {
    var available = true
    var loadError: Exception? = null
    val outputs = ArrayDeque<String?>()
    var finishOutput: String? = "[]"
    var onPush: () -> Unit = {}
    var onLoad: () -> Unit = {}

    var loads = 0
    var openModels = 0
    var openSessions = 0
    var sessions = 0
    var language: String? = null
    val pcm = mutableListOf<Float>()

    override fun isAvailable() = available
    override val unavailableReason: String?
        get() = if (available) null else "UnsatisfiedLinkError"

    override fun load(asrPath: String, vadPath: String, threads: Int): Long {
        onLoad()
        loadError?.let { throw it }
        loads++
        openModels++
        return 1L
    }

    override fun free(models: Long) {
        check(openSessions == 0) { "model freed under a live session" }
        openModels--
    }

    override fun newSession(models: Long, language: String, beam: Int): Long {
        this.language = language
        sessions++
        openSessions++
        return 2L
    }

    override fun push(session: Long, pcm: FloatArray, count: Int): String? {
        this.pcm += pcm.take(count)
        onPush()
        return if (outputs.isEmpty()) "[]" else outputs.removeFirst()
    }

    override fun finish(session: Long): String? = finishOutput

    override fun freeSession(session: Long) {
        openSessions--
    }
}

internal fun partialEvent(vararg words: String) = """[{"type":"partial","open":${wordsJson(words)},"tail":[]}]"""

internal fun eouEvent(p: Double) = """[{"type":"eou","at":1.0,"p":$p}]"""

internal fun commitEvent(vararg words: String) =
    """[{"type":"commit","words":${wordsJson(words)}},{"type":"partial","open":[],"tail":[]}]"""

private fun wordsJson(words: Array<out String>) =
    words.joinToString(",", "[", "]") { """{"text":"$it","start":0.1,"end":0.2}""" }
