package com.sparsh.vault

import com.sparsh.dsp.DnsSymptomChecker
import com.sparsh.dsp.model.AcousticMaskingState
import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.ExamPosture
import com.sparsh.dsp.model.ExamSite
import com.sparsh.dsp.model.IdrsBand
import com.sparsh.dsp.model.IwgdfScreeningTier
import com.sparsh.dsp.model.LraDriverMode
import com.sparsh.dsp.model.PatientProfile
import com.sparsh.dsp.model.ReliabilityGrade
import com.sparsh.dsp.model.RombergPhaseMetrics
import com.sparsh.dsp.model.RombergResult
import com.sparsh.dsp.model.ScreeningReport
import com.sparsh.dsp.model.SensoryExamResult
import com.sparsh.dsp.model.TrendPoint
import org.json.JSONObject

object VaultMappers {

    fun PatientProfile.toEntity(
        consentAcceptedAtMs: Long = System.currentTimeMillis(),
        createdAtMs: Long = System.currentTimeMillis()
    ) = ProfileEntity(
        profileId = profileId,
        displayName = displayName,
        ageYears = ageYears,
        sex = sex,
        waistCm = waistCm,
        activityLevel = activityLevel,
        familyHistoryPts = familyHistoryPts,
        isKnownDiabetic = isKnownDiabetic,
        hasKnownPadOrClaudication = hasKnownPadOrClaudication,
        hasVisibleFootDeformity = hasVisibleFootDeformity,
        hasPriorUlcerOrAmputation = hasPriorUlcerOrAmputation,
        hasEndStageRenalDisease = hasEndStageRenalDisease,
        dnsSymptomsCsv = DnsSymptomChecker.toCsv(dnsSymptoms),
        preferredLang = preferredLang,
        isSampleDemoProfile = isSampleDemoProfile,
        consentAcceptedAtMs = consentAcceptedAtMs,
        createdAtMs = createdAtMs
    )

    fun ProfileEntity.toDomain() = PatientProfile(
        profileId = profileId,
        displayName = displayName,
        ageYears = ageYears,
        sex = sex,
        waistCm = waistCm,
        activityLevel = activityLevel,
        familyHistoryPts = familyHistoryPts,
        isKnownDiabetic = isKnownDiabetic,
        hasKnownPadOrClaudication = hasKnownPadOrClaudication,
        hasVisibleFootDeformity = hasVisibleFootDeformity,
        hasPriorUlcerOrAmputation = hasPriorUlcerOrAmputation,
        hasEndStageRenalDisease = hasEndStageRenalDisease,
        dnsSymptoms = DnsSymptomChecker.fromCsv(dnsSymptomsCsv),
        preferredLang = preferredLang,
        isSampleDemoProfile = isSampleDemoProfile
    )

    fun CalibrationProfile.toEntity() = CalibrationEntity(
        calibrationId = calibrationId,
        deviceModel = deviceModel,
        androidApi = androidApi,
        lraDriverMode = lraDriverMode.name,
        targetFreqHz = targetFreqHz,
        imuActualHz = imuActualHz,
        imuJitterMs = imuJitterMs,
        dominantOrAliasHz = dominantOrAliasHz,
        noiseFloorG = noiseFloorG,
        deadzoneAmpMin = deadzoneAmpMin,
        lutAmpsCsv = lutAmps.joinToString(","),
        lutGrmsCsv = lutGrms.joinToString(","),
        fitR2 = fitR2,
        warningFlags = warningFlags,
        calibratedAtMs = calibratedAtMs,
        actuatorLatencyMs = actuatorLatencyMs
    )

    fun CalibrationEntity.toDomain(): CalibrationProfile {
        val amps = lutAmpsCsv.split(",").mapNotNull { it.toIntOrNull() }.toIntArray()
        val grms = lutGrmsCsv.split(",").mapNotNull { it.toFloatOrNull() }.toFloatArray()
        val dzIdx = amps.indexOfFirst { it >= deadzoneAmpMin }.coerceIn(0, (grms.size - 1).coerceAtLeast(0))
        val drDb = if (grms.size >= 2 && dzIdx < grms.lastIndex && grms[dzIdx] > 1e-6f) {
            (20.0 * kotlin.math.log10((grms.last() / grms[dzIdx]).toDouble().coerceAtLeast(1.0))).toFloat()
        } else {
            0f
        }
        val mode = runCatching { LraDriverMode.valueOf(lraDriverMode) }.getOrDefault(LraDriverMode.LEGACY_AMP_CONTROL)
        val restoredTargetFreq = if (mode == LraDriverMode.LEGACY_AMP_CONTROL && targetFreqHz <= 0f) {
            Float.NaN
        } else {
            targetFreqHz
        }
        return CalibrationProfile(
            calibrationId = calibrationId,
            deviceModel = deviceModel,
            androidApi = androidApi,
            lraDriverMode = mode,
            targetFreqHz = restoredTargetFreq,
            imuActualHz = imuActualHz,
            imuJitterMs = imuJitterMs,
            dominantOrAliasHz = dominantOrAliasHz,
            noiseFloorG = noiseFloorG,
            deadzoneAmpMin = deadzoneAmpMin,
            lutAmps = amps,
            lutGrms = grms,
            fitR2 = fitR2,
            warningFlags = warningFlags,
            calibratedAtMs = calibratedAtMs,
            actuatorLatencyMs = actuatorLatencyMs,
            dynamicRangeDb = drDb
        )
    }

    fun TrendRow.toDomain() = TrendPoint(
        timestampMs = timestampMs,
        provisionalVeqv = provisionalVeqv,
        ci95LowVeqv = ci95LowVeqv,
        ci95HighVeqv = ci95HighVeqv,
        reliabilityGrade = runCatching { ReliabilityGrade.valueOf(reliabilityGrade) }.getOrDefault(ReliabilityGrade.INCOMPLETE),
        isSampleRecord = isSampleRecord
    )

    fun ScreeningReport.toEntity() = ScreeningReportEntity(
        sessionId = sessionId,
        profileId = profileId,
        timestampMs = timestampMs,
        isSampleRecord = isSampleRecord,
        calibrationSummaryJson = calibrationSummaryJson,
        idrsScore = idrsScore,
        idrsBand = idrsBand.name,
        iwgdfTier = iwgdfTier.name,
        site = sensory.site.name,
        thresholdGrms = sensory.thresholdGrms,
        estimatedDisplacementUm = sensory.estimatedDisplacementUm,
        isoDb = sensory.isoDb,
        provisionalVeqv = sensory.provisionalVeqv,
        ci95LowVeqv = sensory.ci95LowVeqv,
        ci95HighVeqv = sensory.ci95HighVeqv,
        catchHonestyPct = sensory.catchHonestyPct,
        reliabilityGrade = sensory.reliabilityGrade.name,
        acousticMasking = sensory.acousticMasking.name,
        posture = sensory.posture.name,
        balanceStabilityPct = romberg?.balanceStabilityPct,
        rombergRatio = romberg?.rombergRatio,
        sensoryJson = encodeSensory(sensory),
        rombergJson = romberg?.let { encodeRomberg(it) },
        dnsSymptomsCsv = DnsSymptomChecker.toCsv(dnsSymptoms),
        discordanceFlagsCsv = discordanceFlags.joinToString(","),
        symptomChipsCsv = symptomChips.joinToString(","),
        carePlanEn = carePlanEn,
        carePlanHi = carePlanHi,
        carePlanSource = carePlanSource,
        fhirR4Json = fhirR4Json,
        sha256Checksum = sha256Checksum,
        pdfUri = pdfUri,
        telemetrySnapshotJson = telemetrySnapshotJson
    )

    fun ScreeningReportEntity.toDomain() = ScreeningReport(
        sessionId = sessionId,
        profileId = profileId,
        timestampMs = timestampMs,
        isSampleRecord = isSampleRecord,
        calibrationSummaryJson = calibrationSummaryJson,
        idrsScore = idrsScore,
        idrsBand = IdrsBand.valueOf(idrsBand),
        iwgdfTier = IwgdfScreeningTier.valueOf(iwgdfTier),
        sensory = decodeSensory(sensoryJson),
        romberg = rombergJson?.let { decodeRomberg(it) },
        dnsSymptoms = DnsSymptomChecker.fromCsv(dnsSymptomsCsv),
        discordanceFlags = if (discordanceFlagsCsv.isBlank()) emptyList() else discordanceFlagsCsv.split(","),
        symptomChips = if (symptomChipsCsv.isBlank()) emptyList() else symptomChipsCsv.split(","),
        carePlanEn = carePlanEn,
        carePlanHi = carePlanHi,
        carePlanSource = carePlanSource,
        fhirR4Json = fhirR4Json,
        sha256Checksum = sha256Checksum,
        pdfUri = pdfUri,
        telemetrySnapshotJson = telemetrySnapshotJson
    )

    private fun encodeSensory(s: SensoryExamResult): String = JSONObject().apply {
        put("site", s.site.name)
        put("thresholdGrms", s.thresholdGrms.toDouble())
        put("estimatedDisplacementUm", s.estimatedDisplacementUm.toDouble())
        put("isoDb", s.isoDb.toDouble())
        put("fEstHz", s.fEstHz.toDouble())
        put("fEstIsMeasured", s.fEstIsMeasured)
        put("provisionalVeqv", s.provisionalVeqv.toDouble())
        put("ci95LowVeqv", s.ci95LowVeqv.toDouble())
        put("ci95HighVeqv", s.ci95HighVeqv.toDouble())
        put("deviceMaxVeqv", s.deviceMaxVeqv.toDouble())
        put("aboveDeviceRange", s.aboveDeviceRange)
        put("activeTrialsCount", s.activeTrialsCount)
        put("rejectedTrialsCount", s.rejectedTrialsCount)
        put("shamTotal", s.shamTotal)
        put("shamFalsePositives", s.shamFalsePositives)
        put("catchHonestyPct", s.catchHonestyPct)
        put("reliabilityGrade", s.reliabilityGrade.name)
        put("acousticMasking", s.acousticMasking.name)
        put("posture", s.posture.name)
    }.toString()

    private fun decodeSensory(json: String): SensoryExamResult {
        val o = JSONObject(json)
        return SensoryExamResult(
            site = ExamSite.valueOf(o.getString("site")),
            thresholdGrms = o.getDouble("thresholdGrms").toFloat(),
            estimatedDisplacementUm = o.getDouble("estimatedDisplacementUm").toFloat(),
            isoDb = o.optDouble("isoDb", 0.0).toFloat(),
            provisionalVeqv = o.getDouble("provisionalVeqv").toFloat(),
            ci95LowVeqv = o.getDouble("ci95LowVeqv").toFloat(),
            ci95HighVeqv = o.getDouble("ci95HighVeqv").toFloat(),
            activeTrialsCount = o.getInt("activeTrialsCount"),
            rejectedTrialsCount = o.getInt("rejectedTrialsCount"),
            shamTotal = o.getInt("shamTotal"),
            shamFalsePositives = o.getInt("shamFalsePositives"),
            catchHonestyPct = o.getInt("catchHonestyPct"),
            reliabilityGrade = ReliabilityGrade.valueOf(o.getString("reliabilityGrade")),
            deviceMaxVeqv = o.optDouble("deviceMaxVeqv", 25.0).toFloat(),
            aboveDeviceRange = o.optBoolean("aboveDeviceRange", false),
            fEstHz = o.optDouble("fEstHz", 180.0).toFloat(),
            fEstIsMeasured = o.optBoolean("fEstIsMeasured", false),
            acousticMasking = runCatching {
                AcousticMaskingState.valueOf(o.optString("acousticMasking", AcousticMaskingState.UNMASKED_QUIET_ROOM.name))
            }.getOrDefault(AcousticMaskingState.UNMASKED_QUIET_ROOM),
            posture = runCatching {
                ExamPosture.valueOf(o.optString("posture", ExamPosture.FLOOR_REST_HOME.name))
            }.getOrDefault(ExamPosture.FLOOR_REST_HOME)
        )
    }

    private fun encodePhase(p: RombergPhaseMetrics): JSONObject = JSONObject().apply {
        put("durationSec", p.durationSec.toDouble())
        put("sampleRateHz", p.sampleRateHz.toDouble())
        put("rmsSwayDeg", p.rmsSwayDeg.toDouble())
        put("ellipseArea95Deg2", p.ellipseArea95Deg2.toDouble())
        put("semiMajorDeg", p.semiMajorDeg.toDouble())
        put("semiMinorDeg", p.semiMinorDeg.toDouble())
        put("ellipseAngleDeg", p.ellipseAngleDeg.toDouble())
        put("pathVelocityDegPerSec", p.pathVelocityDegPerSec.toDouble())
        put("psdVisualPct", p.psdVisualPct.toDouble())
        put("psdProprioceptivePct", p.psdProprioceptivePct.toDouble())
        put("psdTremorPct", p.psdTremorPct.toDouble())
        put("balanceStabilityPct", p.balanceStabilityPct)
    }

    private fun decodePhase(o: JSONObject): RombergPhaseMetrics = RombergPhaseMetrics(
        durationSec = o.getDouble("durationSec").toFloat(),
        sampleRateHz = o.optDouble("sampleRateHz", 50.0).toFloat(),
        rmsSwayDeg = o.optDouble("rmsSwayDeg", 0.5).toFloat(),
        ellipseArea95Deg2 = o.getDouble("ellipseArea95Deg2").toFloat(),
        semiMajorDeg = o.getDouble("semiMajorDeg").toFloat(),
        semiMinorDeg = o.getDouble("semiMinorDeg").toFloat(),
        ellipseAngleDeg = o.getDouble("ellipseAngleDeg").toFloat(),
        pathVelocityDegPerSec = o.getDouble("pathVelocityDegPerSec").toFloat(),
        psdVisualPct = o.getDouble("psdVisualPct").toFloat(),
        psdProprioceptivePct = o.getDouble("psdProprioceptivePct").toFloat(),
        psdTremorPct = o.getDouble("psdTremorPct").toFloat(),
        balanceStabilityPct = o.getInt("balanceStabilityPct")
    )

    private fun encodeRomberg(r: RombergResult): String = JSONObject().apply {
        r.eyesOpen?.let { put("eyesOpen", encodePhase(it)) }
        put("eyesClosed", encodePhase(r.eyesClosed))
        r.rombergRatio?.let { put("rombergRatio", it.toDouble()) }
        r.areaRatio?.let { put("areaRatio", it.toDouble()) }
    }.toString()

    private fun decodeRomberg(json: String): RombergResult {
        val o = JSONObject(json)
        val ec = if (o.has("eyesClosed")) decodePhase(o.getJSONObject("eyesClosed")) else decodePhase(o)
        val eo = if (o.has("eyesOpen")) decodePhase(o.getJSONObject("eyesOpen")) else null
        return RombergResult(
            eyesOpen = eo,
            eyesClosed = ec,
            rombergRatio = if (o.has("rombergRatio")) o.getDouble("rombergRatio").toFloat() else null,
            areaRatio = if (o.has("areaRatio")) o.getDouble("areaRatio").toFloat() else null
        )
    }
}
