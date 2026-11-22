package com.example.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NeuralAlertNotifierTest {

    @Test
    fun notifier_emitsActiveToastTracksHistoryAndDismisses() {
        val notifier = NeuralAlertNotifier(maxHistory = 5)
        assertNull(notifier.activeToast.value)

        val alert = notifier.emitAlert(
            kind = NeuralAnomalyKind.SYNAPTIC_FIRING_ERROR,
            title = "Synaptic Firing Error",
            message = "Dead ReLU collapse on Coding & GitHub",
            remediationAction = "Sanitized 4 weights & restored ReLU floor",
            remediationStatus = RemediationStatus.AUTO_FIXED,
            synapticEnergy = 0f
        )

        assertEquals(alert, notifier.activeToast.value)
        assertEquals(1, notifier.recentAlerts.value.size)

        notifier.dismissActiveToast()
        assertNull(notifier.activeToast.value)
        assertEquals(1, notifier.recentAlerts.value.size)

        notifier.clearHistory()
        assertTrue(notifier.recentAlerts.value.isEmpty())
    }

    @Test
    fun engineV1_detectsCriticalLatencySpikeAndAutoRemediates() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val installer = SarahModelInstaller(context).also { it.modelDir.deleteRecursively() }
        val notifier = NeuralAlertNotifier()
        val latencyMonitor = InferenceLatencyMonitor()
        val engine = SarahNeuralEngineV1(
            installer = installer,
            latencyMonitor = latencyMonitor,
            alertNotifier = notifier,
            criticalLatencyThresholdMs = 0.05f // force threshold breach on real inference
        )
        engine.ensureInitialized()
        engine.processInput("analyze kotlin coroutines and memory layout")

        val active = notifier.activeToast.value
        assertNotNull(active)
        assertEquals(NeuralAnomalyKind.CRITICAL_LATENCY_SPIKE, active!!.kind)
        assertEquals(RemediationStatus.AUTO_FIXED, active.remediationStatus)
        assertTrue(active.remediationAction.contains("eligibility traces", ignoreCase = true))
    }

    @Test
    fun engineV1_selfHealingDiagnosticsRemediatesSynapticError() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val installer = SarahModelInstaller(context).also { it.modelDir.deleteRecursively() }
        val notifier = NeuralAlertNotifier()
        val engine = SarahNeuralEngineV1(
            installer = installer,
            alertNotifier = notifier
        )
        engine.ensureInitialized()
        val alert = engine.runSelfHealingDiagnostics(NeuralAnomalyKind.SYNAPTIC_FIRING_ERROR)

        assertNotNull(alert)
        assertEquals(NeuralAnomalyKind.SYNAPTIC_FIRING_ERROR, alert!!.kind)
        assertEquals(RemediationStatus.AUTO_FIXED, alert.remediationStatus)
        assertEquals(alert, engine.observeNeuralAlerts().value)

        engine.dismissNeuralAlert()
        assertNull(engine.observeNeuralAlerts().value)
    }
}
