package vox.domain

enum class Authorization { ALLOW, CLARIFY, CONFIRM, DENY }

object ActionSafety {
    fun decide(
        sensitive: Boolean,
        destructive: Boolean,
        needsChannel: Boolean = false,
        explicitChannel: Boolean = false,
        defaultChannel: Boolean = false,
        valid: Boolean = true,
    ): Authorization = when {
        !valid -> Authorization.DENY
        destructive || sensitive -> Authorization.CONFIRM
        needsChannel && !explicitChannel && !defaultChannel -> Authorization.CLARIFY
        else -> Authorization.ALLOW
    }
}

data class ActionIdentity(val tool: String, val target: String, val canonicalArguments: String)

/** Each publication has a distinct identity even if the same action is requested twice. */
class ConsentSession<T> {
    class Request<T> internal constructor(val identity: ActionIdentity, val payload: T)

    @Volatile
    var pending: Request<T>? = null
        private set

    @Synchronized
    fun publish(identity: ActionIdentity, payload: T) {
        pending = Request(identity, payload)
    }

    @Synchronized
    fun consume(expected: Request<T>, current: ActionIdentity, approved: Boolean): Authorization {
        if (pending !== expected) return Authorization.DENY
        pending = null
        return if (approved && current == expected.identity) Authorization.ALLOW else Authorization.DENY
    }

    @Synchronized
    fun clear() {
        pending = null
    }
}
