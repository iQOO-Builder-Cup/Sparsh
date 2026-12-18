package com.sparsh.vault

import android.content.Context
import android.os.Build
import androidx.room.withTransaction
import com.sparsh.dsp.ProfileValidator
import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.PatientProfile
import com.sparsh.dsp.model.ScreeningReport
import com.sparsh.dsp.model.TrendPoint
import com.sparsh.vault.VaultMappers.toDomain
import com.sparsh.vault.VaultMappers.toEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Local-only vault repository (FR-07).
 *
 * - 24-hour calibration validity keyed by device model.
 * - Narrow care-plan and PDF URI updates preserve the Clinical Safety Firewall (SAF-08).
 */
class ReportRepository(
    private val context: Context,
    private val db: SparshDatabase
) {
    companion object {
        const val CALIBRATION_TTL_MS = 86_400_000L // 24 hours
        const val TREND_WINDOW_MS = 183L * 86_400_000L // 6 months (183 days)
    }

    fun observeProfiles(): Flow<List<PatientProfile>> =
        db.profileDao().all().map { list -> list.map { it.toDomain() } }

    suspend fun getProfile(profileId: String): PatientProfile? = withContext(Dispatchers.IO) {
        db.profileDao().byId(profileId)?.toDomain()
    }

    suspend fun saveProfile(profile: PatientProfile) = withContext(Dispatchers.IO) {
        val errors = ProfileValidator.validate(profile)
        require(errors.isEmpty()) { "Invalid profile fields: ${errors.joinToString()}" }
        // Never use INSERT OR REPLACE on profiles: SQLite DELETE+INSERT triggers ON DELETE CASCADE
        // and wipes all screening_reports for this profile.
        db.withTransaction {
            val existing = db.profileDao().byId(profile.profileId)
            if (existing != null) {
                db.profileDao().update(
                    profile.toEntity(
                        consentAcceptedAtMs = existing.consentAcceptedAtMs,
                        createdAtMs = existing.createdAtMs
                    )
                )
            } else {
                db.profileDao().insert(profile.toEntity())
            }
        }
    }

    suspend fun deleteProfile(profileId: String) = withContext(Dispatchers.IO) {
        val sessionIds = db.reportDao().sessionIdsForProfile(profileId)
        db.profileDao().deleteCascade(profileId)
        val reportsRoot = File(context.filesDir, "reports")
        for (sid in sessionIds) {
            val shortSid = sid.take(8)
            reportsRoot.listFiles { _, name -> name.contains(shortSid) }?.forEach { it.delete() }
        }
    }

    suspend fun deleteReport(sessionId: String) = withContext(Dispatchers.IO) {
        db.reportDao().delete(sessionId)
    }

    suspend fun insertReport(report: ScreeningReport) = withContext(Dispatchers.IO) {
        db.reportDao().insert(report.toEntity())
    }

    suspend fun updateCarePlan(sessionId: String, en: String, hi: String, source: String) = withContext(Dispatchers.IO) {
        db.reportDao().updateCarePlan(sessionId, en, hi, source)
    }

    suspend fun updatePdfUri(sessionId: String, uri: String) = withContext(Dispatchers.IO) {
        db.reportDao().updatePdfUri(sessionId, uri)
    }

    suspend fun latestReport(profileId: String): ScreeningReport? = withContext(Dispatchers.IO) {
        db.reportDao().latest(profileId)?.toDomain()
    }

    suspend fun reportById(sessionId: String): ScreeningReport? = withContext(Dispatchers.IO) {
        db.reportDao().byId(sessionId)?.toDomain()
    }

    fun observeReports(profileId: String): Flow<List<ScreeningReport>> =
        db.reportDao().listForProfile(profileId).map { rows -> rows.map { it.toDomain() } }

    fun observeTrend(profileId: String, nowMs: Long = System.currentTimeMillis()): Flow<List<TrendPoint>> =
        db.reportDao().trend(profileId, nowMs - TREND_WINDOW_MS).map { rows -> rows.map { it.toDomain() } }

    suspend fun trendSnapshot(profileId: String, nowMs: Long = System.currentTimeMillis()): List<TrendPoint> =
        withContext(Dispatchers.IO) {
            db.reportDao().trendSnapshot(profileId, nowMs - TREND_WINDOW_MS).map { it.toDomain() }
        }

    suspend fun saveCalibration(profile: CalibrationProfile) = withContext(Dispatchers.IO) {
        db.calibrationDao().upsert(profile.toEntity())
    }

    suspend fun latestValidCalibration(
        deviceModel: String = Build.MODEL,
        nowMs: Long = System.currentTimeMillis()
    ): CalibrationProfile? = withContext(Dispatchers.IO) {
        db.calibrationDao().latestValid(deviceModel, nowMs - CALIBRATION_TTL_MS)?.toDomain()
    }

    suspend fun latestAnyCalibration(): CalibrationProfile? = withContext(Dispatchers.IO) {
        db.calibrationDao().latestAny()?.toDomain()
    }

    suspend fun invalidateCalibrations() = withContext(Dispatchers.IO) {
        db.calibrationDao().invalidateAll()
    }

    suspend fun setSampleHistoryEnabled(enabled: Boolean, anchorMs: Long = System.currentTimeMillis()) {
        if (enabled) {
            SampleHistorySeeder.seed(db, anchorMs)
        } else {
            SampleHistorySeeder.clear(db)
        }
    }
}
