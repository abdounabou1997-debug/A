package com.example.ai

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BatteryUsageServiceTest {

    @After
    fun tearDown() {
        BatteryUsageService.setActiveInstance(null)
    }

    @Test
    fun sampleDeviceBattery_readsBatteryStickyBroadcastAndHardwareTelemetry() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val batteryIntent = Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            putExtra(BatteryManager.EXTRA_LEVEL, 64)
            putExtra(BatteryManager.EXTRA_SCALE, 100)
            putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
            putExtra(BatteryManager.EXTRA_PLUGGED, 0)
            putExtra(BatteryManager.EXTRA_VOLTAGE, 4050)
            putExtra(BatteryManager.EXTRA_TEMPERATURE, 335)
        }
        app.sendStickyBroadcast(batteryIntent)

        val batteryManager = app.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        Shadows.shadowOf(batteryManager).setIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW, -420_000)

        val service = BatteryUsageService(app)
        val snapshot = service.sampleDeviceBattery()

        assertEquals(64, snapshot.batteryPercent)
        assertEquals(false, snapshot.isCharging)
        assertEquals("BATTERY", snapshot.chargeSource)
        assertEquals(4050, snapshot.voltageMv)
        assertEquals(33.5f, snapshot.temperatureCelsius, 0.05f)
        assertEquals(420f, snapshot.hardwareCurrentMa, 0.5f)
        assertTrue(snapshot.hardwarePowerMw > 1600f)
        assertEquals(PowerOptimizationProfile.BALANCED, snapshot.recommendedProfile)
    }

    @Test
    fun sarahNeuralEngineV1_attributesInferenceTrainingAndHebbianEnergyToBatteryUsageService() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val service = BatteryUsageService(context)
        BatteryUsageService.setActiveInstance(service)

        val engine: SarahNeuralEngine = SarahNeuralEngineV1(
            installer = SarahModelInstaller(context),
            batteryUsageService = service
        )
        engine.ensureInitialized(forceWarmup = true)
        engine.processInput("analyze kotlin coroutines and gradle compile error")
        engine.processInput("compute sqrt(256) + 12")
        engine.updateWeights("github pull request review", CognitiveExpert.CODING_GITHUB, positive = true)
        engine.triggerHebbianLearning("hebbian synaptic plasticity consolidation", CognitiveExpert.MEMORY_RECALL, reward = 0.85f)

        val snap = service.state.value
        assertTrue("Expected neural ops > 0", snap.totalNeuralOps > 0L)
        assertTrue("Expected non-zero energy consumption", snap.sessionEnergyMwh > 0.0)
        assertTrue("Expected non-zero mAh draw", snap.sessionConsumedMah > 0.0)
        assertTrue("Expected positive mW estimate", snap.estimatedNeuralPowerMw > 0f)
        assertTrue("Expected sparkline history populated", snap.powerHistoryMw.size >= 2)

        val categoriesSeen = snap.breakdown.filter { it.invocations > 0L }.map { it.category }.toSet()
        assertTrue(categoriesSeen.contains(NeuralWorkloadCategory.INFERENCE))
        assertTrue(categoriesSeen.contains(NeuralWorkloadCategory.TRAINING))
        assertTrue(categoriesSeen.contains(NeuralWorkloadCategory.HEBBIAN))

        val shareSum = snap.breakdown.sumOf { it.sharePercent.toDouble() }
        assertEquals(100.0, shareSum, 0.5)

        val ecoSnap = service.toggleEcoMode()
        assertTrue(ecoSnap.ecoModeForced)
        assertEquals(PowerOptimizationProfile.ECO_SAVER, ecoSnap.recommendedProfile)

        val resetSnap = service.resetSession()
        assertEquals(0L, resetSnap.totalNeuralOps)
        assertEquals(0.0, resetSnap.sessionEnergyMwh, 1e-9)
    }
}
