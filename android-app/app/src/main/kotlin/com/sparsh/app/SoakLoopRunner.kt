package com.sparsh.app

import android.util.Log
import com.sparsh.ai.CarePlanRequest
import com.sparsh.ai.DeterministicCarePlan
import com.sparsh.dsp.CanonicalJson
import com.sparsh.dsp.ClinicalFusion
import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.DnsSymptoms
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.FusionInputs
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.PatientProfile
import com.sparsh.dsp.model.PriorExam
import com.sparsh.sensors.AssetFixtureReplay
import com.sparsh.sensors.CalibrationRunner
import com.sparsh.sensors.CalibrationUiState
import com.sparsh.sensors.RombergRunner
import com.sparsh.sensors.SensoryExamRunner
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * SOAK-01 10x headless end-to-end soak runner:
 * Phase A (Calibration + Sensory + Romberg) -> Barrier -> ClinicalFusion -> Room -> A4 PDF -> Phase B gate.
 */
class SoakLoopRunner(private val container: AppContainer) {

    suspend fun runSingleCycle(loopIndex: Int): Result<String> = runCatching {
        val replay = AssetFixtureReplay(container.app.assets, "fixtures")
        val nowMs = System.currentTimeMillis()
        val profile = ensureSoakProfile()

        container.lifecycle.enterPhaseA()

        // 1. Calibration
        var calibration: CalibrationProfile? = null
        val calRunner = CalibrationRunner(replay.haptics, replay.imu, container.telemetry)
        calRunner.run().collect { state ->
            if (state is CalibrationUiState.Result) {
                calibration = state.profile
            } else if (state is CalibrationUiState.Error) {
                error("Calibration failed: ${state.code}")
            }
        }
        val cal = calibration ?: error("Calibration produced null profile")

        // 2. Sensory (FINGERTIP_DEMO w/ automated simulated answers)
        val sensoryRunner = SensoryExamRunner(
            haptics = replay.haptics,
            imu = replay.imu,
            profile = cal,
            site = ExamSite.FINGERTIP_DEMO,
            posture = ExamPosture.CORNER_TOUCH_DEMO,
            maskingController = null,
            seed = 1000L + loopIndex
        )
        val sensoryResult = coroutineScope {
            val responder = launch {
                sensoryRunner.ui.collect { ui ->
                    if (ui.phase == "RESPONSE") {
                        delay(40L)
                        sensoryRunner.answer(ui.trialNumber % 2 == 1, "TOUCH")
                    } else if (ui.phase == "PAUSED_OVERDAMPED" || ui.phase == "PAUSED_TIMEOUT") {
                        delay(40L)
                        sensoryRunner.resumeAfterPause()
                    }
                }
            }
            val out = sensoryRunner.run()
            responder.cancel()
            when (out) {
                is Outcome.Ok -> out.value
                is Outcome.Retry -> error("Sensory retry exhausted: ${out.code}")
                is Outcome.Unavailable -> error("Sensory unavailable: ${out.code}")
            }
        }

        // 3. Romberg paired EO + EC (or fallback EC metrics cleanly if aborted)
        val rombergRunner = RombergRunner(replay.imu)
        val rombergResult = when (val rbOut = rombergRunner.runEcOnly()) {
            is Outcome.Ok -> rbOut.value
            else -> null
        }

        // 4. Phase A -> Clean Barrier
        val barrierPss = container.lifecycle.closePhaseA {
            replay.haptics.cancel()
            replay.imu.stop()
        }

        // 5. Clinical Fusion + Room + PDF
        val prior = container.reports.trendSnapshot(profile.profileId, nowMs).map {
            PriorExam(it.timestampMs, it.provisionalVeqv, ExamSite.HALLUX_RIGHT, it.reliabilityGrade, it.isSampleRecord)
        }
        val fusionInputs = FusionInputs(
            profile = profile,
            sensory = sensoryResult,
            romberg = rombergResult,
            priorExams = prior,
            nowMs = nowMs
        )
        val core = ClinicalFusion.evaluate(fusionInputs)
        val templatePlan = DeterministicCarePlan.render(core, core.borderlineSensory)
        val sessionId = UUID.randomUUID().toString()
        val assembled = ClinicalFusion.assemble(
            sessionId = sessionId,
            inputs = fusionInputs,
            core = core,
            carePlan = templatePlan,
            calibrationSummaryJson = container.calibrationSummaryJson(cal),
            telemetrySnapshotJson = container.telemetry.state.value.toCompactJson(),
            symptomChips = emptyList()
        )
        val report = when (assembled) {
            is Outcome.Ok -> assembled.value
            is Outcome.Retry -> error("Assemble retry: ${assembled.code}")
            is Outcome.Unavailable -> error("Assemble unavailable: ${assembled.code}")
        }
        container.reports.insertReport(report)

        val trend = container.reports.trendSnapshot(profile.profileId, nowMs)
        val pdfOut = container.pdfGenerator.generate(report, profile, cal, trend)
        val pdfFile = when (pdfOut) {
            is Outcome.Ok -> pdfOut.value
            is Outcome.Retry -> error("PDF retry: ${pdfOut.code}")
            is Outcome.Unavailable -> error("PDF unavailable: ${pdfOut.code}")
        }
        container.reports.updatePdfUri(sessionId, pdfFile.absolutePath)

        // 6. Verify Phase B gate transitions & releases cleanly (skip heavy VLM load if missing)
        val req = CarePlanRequest(
            report = report,
            isKnownDiabetic = profile.isKnownDiabetic,
            audioWav = null,
            symptomChips = emptyList(),
            preferredLang = profile.preferredLang
        )
        container.coPilot.generate(req).firstOrNull { true }
        container.coPilot.release()

        container.telemetry.refreshSystemMetrics()
        Log.i("SparshSoak", "LOOP_DONE $loopIndex pss=${"%.1f".format(barrierPss)}Mb pdf=${pdfFile.name}")
        pdfFile.absolutePath
    }

    private suspend fun ensureSoakProfile(): PatientProfile {
        val soakId = "soak-runner-profile"
        val existing = container.reports.getProfile(soakId)
        if (existing != null) return existing
        val p = PatientProfile(
            profileId = soakId,
            displayName = "Soak Test Profile",
            ageYears = 55,
            sex = "M",
            waistCm = 94f,
            activityLevel = 20,
            familyHistoryPts = 10,
            isKnownDiabetic = true,
            hasKnownPadOrClaudication = false,
            hasVisibleFootDeformity = false,
            hasPriorUlcerOrAmputation = false,
            hasEndStageRenalDisease = false,
            dnsSymptoms = DnsSymptoms(),
            preferredLang = "en",
            isSampleDemoProfile = false
        )
        container.reports.saveProfile(p)
        return p
    }
}
