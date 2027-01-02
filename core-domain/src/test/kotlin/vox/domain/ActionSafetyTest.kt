package vox.domain

import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class ActionSafetyTest {
    @Test
    fun ordinarySensitiveAndRejectedActionsStayDistinct() {
        assertEquals(Authorization.ALLOW, ActionSafety.decide(false, false))
        assertEquals(Authorization.CONFIRM, ActionSafety.decide(true, false))
        val session = ConsentSession<String>()
        val action = ActionIdentity("delete_plan_task", "7", "{}")
        session.publish(action, "delete")
        val request = requireNotNull(session.pending)
        assertEquals(Authorization.DENY, session.consume(request, action, false))
        assertEquals(Authorization.DENY, session.consume(request, action, true))
    }

    @Test
    fun routingCannotBypassDeletionConsent() {
        for (explicit in listOf(false, true)) {
            for (default in listOf(false, true)) {
                assertEquals(
                    if (explicit || default) Authorization.ALLOW else Authorization.CLARIFY,
                    ActionSafety.decide(false, false, true, explicit, default),
                )
                assertEquals(Authorization.CONFIRM, ActionSafety.decide(false, true, true, explicit, default))
            }
        }
        assertEquals(Authorization.DENY, ActionSafety.decide(true, true, valid = false))
    }

    @Test
    fun editsReplacementsAndRacesCannotReuseConsent() {
        val session = ConsentSession<String>()
        val pool = Executors.newFixedThreadPool(2)
        try {
            for (tool in listOf("vox_tasks_projects", "vox_notes_notebooks", "delete_plan_task", "forget_fact")) {
                val action = ActionIdentity(tool, "7", """{"id":"7"}""")
                for (edit in listOf(action.copy(target = "8"), action.copy(canonicalArguments = "{}"))) {
                    session.publish(action, "delete")
                    val request = requireNotNull(session.pending)
                    assertEquals(Authorization.DENY, session.consume(request, edit, true))
                    assertEquals(Authorization.DENY, session.consume(request, action, true))
                }
                session.publish(action, "delete")
                val stale = requireNotNull(session.pending)
                session.clear()
                session.publish(action, "delete")
                assertEquals(Authorization.DENY, session.consume(stale, action, true))
                val current = requireNotNull(session.pending)
                val barrier = CyclicBarrier(2)
                val replies = List(2) {
                    pool.submit<Authorization> {
                        barrier.await(5, TimeUnit.SECONDS)
                        session.consume(current, action, true)
                    }
                }
                assertEquals(
                    setOf(Authorization.DENY, Authorization.ALLOW),
                    replies.map { it.get(10, TimeUnit.SECONDS) }.toSet(),
                )
            }
        } finally {
            pool.shutdownNow()
        }
    }
}
