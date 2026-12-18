package com.sparsh.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sparsh.ai.CarePlanRequest
import com.sparsh.ai.CoPilotEvent
import com.sparsh.ai.Gemma3nCoPilot
import com.sparsh.app.lifecycle.ExamLifecycleManager
import com.sparsh.dsp.ClinicalFusion
import com.sparsh.dsp.QuestPlusEngine
import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.DnsSymptoms
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.FusionInputs
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.PatientProfile
import com.sparsh.dsp.model.ReliabilityGrade
import com.sparsh.dsp.model.SensoryExamResult
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.Executors

@RunWith(AndroidJUnit4::class)
class LifecycleAndFallbackInstrumentedTest {

    @Test
    fun missingModelLowRamAndThermalThrottleProduceTemplateFallback(): Unit = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "inst-ml-thread") }
        try {
            val telemetry = TelemetryBus(ctx)
            val lifecycle = ExamLifecycleManager(exec, pssProbeMb = { 210f })
            lifecycle.enterPhaseA()
            lifecycle.closePhaseA {}

            val profile = PatientProfile(
                profileId = "inst-p1",
                displayName = "Test User",
                ageYears = 56,
                sex = "M",
                waistCm = 94f,
                activityLevel = 20,
                familyHistoryPts = 10,
                isKnownDiabetic = true,
                hasKnownPadOrClaudication = false,
                hasVisibleFootDeformity = false,
                hasPriorUlcerOrAmputation = false,
                hasEndStageRenalDisease = false,
                dnsSymptoms = DnsSymptoms(hasNumbness = true),
                preferredLang = "hi"
            )
            val sensory = SensoryExamResult(
                site = ExamSite.HALLUX_RIGHT,
                thresholdGrms = 0.25f,
                estimatedDisplacementUm = 2.7f,
                isoDb = QuestPlusEngine.gToIsoDb(0.25f),
                provisionalVeqv = 18.0f,
                ci95LowVeqv = 14.0f,
                ci95HighVeqv = 22.0f,
                activeTrialsCount = 12,
                rejectedTrialsCount = 0,
                shamTotal = 3,
                shamFalsePositives = 0,
                catchHonestyPct = 100,
                reliabilityGrade = ReliabilityGrade.RELIABLE,
                deviceMaxVeqv = 30.9f,
                aboveDeviceRange = false,
                fEstHz = 180f,
                fEstIsMeasured = false,
                acousticMasking = AcousticMaskingState.UNMASKED_QUIET_ROOM,
                posture = ExamPosture.FLOOR_REST_HOME
            )
            val inputs = FusionInputs(profile, sensory, null, emptyList(), 1_797_483_600_000L)
            val core = ClinicalFusion.evaluate(inputs)
            val report = (ClinicalFusion.assemble(
                sessionId = "inst-s1",
                inputs = inputs,
                core = core,
                carePlan = com.sparsh.dsp.model.CarePlanText("en", "hi", "DETERMINISTIC_TEMPLATE"),
                calibrationSummaryJson = "{}",
                telemetrySnapshotJson = "{}",
                symptomChips = emptyList()
            ) as Outcome.Ok).value

            val req = CarePlanRequest(report, true, null, emptyList(), "hi")

            // 1. Missing or Low RAM fallback
            val cpLowRam = Gemma3nCoPilot(
                context = ctx,
                mlExecutor = exec,
                phaseBGate = lifecycle,
                telemetry = telemetry,
                forcedAvailRamBytes = { 512L * 1024L * 1024L }
            )
            val events1 = cpLowRam.generate(req).toList()
            assertTrue(events1.last() is CoPilotEvent.Fallback)
            val fb1 = events1.last() as CoPilotEvent.Fallback
            assertEquals("DETERMINISTIC_TEMPLATE", fb1.plan.source)

            // 2. Thermal throttle fallback even when RAM is plentiful
            val cpHot = Gemma3nCoPilot(
                context = ctx,
                mlExecutor = exec,
                phaseBGate = lifecycle,
                telemetry = telemetry,
                thermalHeadroomProvider = { Gemma3nCoPilot.THERMAL_ABORT_THRESHOLD + 0.02f }
            )
            val events2 = cpHot.generate(req).toList()
            assertTrue(events2.last() is CoPilotEvent.Fallback)
            val fb2 = events2.last() as CoPilotEvent.Fallback
            assertEquals("DETERMINISTIC_TEMPLATE", fb2.plan.source)
        } finally {
            exec.shutdownNow()
        }
    }
}
