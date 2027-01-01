package ru.vox.assistant.ui.assistant

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import vox.domain.PlanRun

/** Follows this turn across dispatcher hops. Voice resume can switch its target mid-turn. */
internal class PlanTurn : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<PlanTurn>

    @Volatile
    var owner: PlanRun? = null
}
