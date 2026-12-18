package com.sparsh.vault

import androidx.room.Update
import com.sparsh.dsp.CanonicalJson
import com.sparsh.dsp.ClinicalFusion
import com.sparsh.dsp.FhirBundleBuilder
import com.sparsh.dsp.QuestPlusEngine
import com.sparsh.dsp.RombergEngine
import com.sparsh.dsp.Sha256
import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.CarePlanText
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.FusionInputs
import com.sparsh.dsp.model.Outcome
import com.sparsh.dsp.model.PriorExam
import com.sparsh.dsp.model.ReliabilityGrade
import com.sparsh.dsp.model.RombergPhaseMetrics
import com.sparsh.dsp.model.SensoryExamResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class QrEncoderAndFirewallTest {

    @Test
    @DisplayName("SAF-08 ReportDao exposes no @Update method and only narrow carePlan/pdfUri queries")
    fun reportDaoHasNoGeneralUpdate() {
        val methods = ReportDao::class.java.declaredMethods
        val hasUpdate = methods.any { it.isAnnotationPresent(Update::class.java) }
        assertTrue(!hasUpdate, "ReportDao must not expose a general @Update method")
        val names = methods.map { it.name }.toSet()
        assertTrue("updateCarePlan" in names)
        assertTrue("updatePdfUri" in names)
        assertTrue("insert" in names)
    }

    @Test
    @DisplayName("UT-QR-04 QrEncoder fits reference FHIR R4 bundle within QR version <= 33")
    fun qrEncoderFitsReferenceBundle() {
        val profile = SampleHistorySeeder.sampleProfile()
        val gRms = 0.1897f
        val sensory = SensoryExamResult(
            site = ExamSite.HALLUX_RIGHT,
            thresholdGrms = gRms,
            estimatedDisplacementUm = 2.06f,
            isoDb = QuestPlusEngine.gToIsoDb(gRms),
            provisionalVeqv = 14.2f,
            ci95LowVeqv = 11.9f,
            ci95HighVeqv = 16.4f,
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
        val eo = RombergPhaseMetrics(15f, 50f, 0.52f, 1.45f, 0.8f, 0.5f, 10f, 1.2f, 46f, 44f, 10f, 89)
        val ec = RombergPhaseMetrics(15f, 50f, 0.68f, 2.10f, 1.0f, 0.7f, 12f, 1.6f, 38f, 50f, 12f, 82)
        val romberg = RombergEngine.pairedResult(eo, ec)
        val prior = listOf(
            PriorExam(SampleHistorySeeder.REFERENCE_ANCHOR_MS - 168L * 86_400_000L, 10.8f, ExamSite.HALLUX_RIGHT, ReliabilityGrade.RELIABLE, true),
            PriorExam(SampleHistorySeeder.REFERENCE_ANCHOR_MS - 84L * 86_400_000L, 12.1f, ExamSite.HALLUX_RIGHT, ReliabilityGrade.RELIABLE, true)
        )
        val inputs = FusionInputs(
            profile = profile,
            sensory = sensory,
            romberg = romberg,
            priorExams = prior,
            nowMs = SampleHistorySeeder.REFERENCE_ANCHOR_MS
        )
        val core = ClinicalFusion.evaluate(inputs)
        val assembled = ClinicalFusion.assemble(
            sessionId = "3f6c1e0a-5b1d-4c58-9a57-2d1c0e7a9b10",
            inputs = inputs,
            core = core,
            carePlan = CarePlanText("en", "hi", "DETERMINISTIC_TEMPLATE"),
            calibrationSummaryJson = "{}",
            telemetrySnapshotJson = "{}",
            symptomChips = emptyList()
        ) as Outcome.Ok

        val report = assembled.value
        assertEquals(Sha256.hex(CanonicalJson.payload(report)), report.sha256Checksum)

        val qr = QrEncoder()
        val encoded = qr.encodeReport(report, "male")
        assertTrue(encoded is Outcome.Ok, "Expected QR Ok, got $encoded")
        val ok = encoded as Outcome.Ok
        assertTrue(ok.value.version <= QrEncoder.MAX_QR_VERSION, "QR version was ${ok.value.version}")
        assertTrue(ok.value.payload.startsWith("SPARSH1:"))
        val bundleJson = FhirBundleBuilder.decodeQrPayload(ok.value.payload)
        assertEquals(report.fhirR4Json, bundleJson)
        val rebuilt = FhirBundleBuilder.canonicalPayloadFromBundle(bundleJson)
        assertEquals(report.sha256Checksum, Sha256.hex(rebuilt))
    }
}
