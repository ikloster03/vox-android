package ru.vox.assistant

import android.app.Service
import android.content.Intent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.models.NetworkGuard

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ColdServiceEntry {
    fun bindings(): ApplicationBindings
}

class ColdService : Service() {
    lateinit var graph: ApplicationBindings

    override fun onCreate() {
        super.onCreate()
        graph = EntryPointAccessors.fromApplication(this, ColdServiceEntry::class.java).bindings()
    }

    override fun onBind(intent: Intent?) = null
}

@HiltAndroidTest
@UninstallModules(DeviceBindings::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class ApplicationBindingsTest {
    @get:Rule
    val rule = HiltAndroidRule(this)

    @BindValue
    @JvmField
    val network: NetworkGuard = object : NetworkGuard {
        override fun isActiveNetworkMetered(): Boolean = error("Unexpected network access")
    }

    @BindValue
    @JvmField
    val speech = SpeechFactory { _, _ -> error("Unexpected microphone access") }

    @Inject
    lateinit var plan: PlanRepository

    @Test
    fun serviceBeforeActivitySharesCommittedDataWithLaterConsumer() {
        val service = Robolectric.buildService(ColdService::class.java).create()
        val graph = service.get().graph
        assertSame(network, graph.network)
        assertSame(speech, graph.speech)
        graph.plan.add("First", "Service")
        rule.inject()
        assertSame(plan, graph.plan)
        assertEquals("Service", plan.list().single().details)
        service.destroy()
    }
}
