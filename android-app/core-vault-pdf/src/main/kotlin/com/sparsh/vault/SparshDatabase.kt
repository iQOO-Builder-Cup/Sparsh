package com.sparsh.vault

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey val profileId: String,
    val displayName: String,
    val ageYears: Int,
    val sex: String,
    val waistCm: Float,
    val activityLevel: Int,
    val familyHistoryPts: Int,
    val isKnownDiabetic: Boolean,
    val hasKnownPadOrClaudication: Boolean,
    val hasVisibleFootDeformity: Boolean,
    val hasPriorUlcerOrAmputation: Boolean,
    val hasEndStageRenalDisease: Boolean,
    val dnsSymptomsCsv: String = "",
    val preferredLang: String,
    val isSampleDemoProfile: Boolean = false,
    val consentAcceptedAtMs: Long,
    val createdAtMs: Long
)

@Entity(
    tableName = "calibration_profiles",
    indices = [Index(value = ["calibratedAtMs"])]
)
data class CalibrationEntity(
    @PrimaryKey val calibrationId: String,
    val deviceModel: String,
    val androidApi: Int,
    val lraDriverMode: String,
    val targetFreqHz: Float,
    val imuActualHz: Float,
    val imuJitterMs: Float,
    val dominantOrAliasHz: Float,
    val noiseFloorG: Float,
    val deadzoneAmpMin: Int,
    val lutAmpsCsv: String,
    val lutGrmsCsv: String,
    val fitR2: Float,
    val warningFlags: Int,
    val calibratedAtMs: Long,
    val actuatorLatencyMs: Float = 0f
)

@Entity(
    tableName = "screening_reports",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["profileId"],
            childColumns = ["profileId"],
            onUpdate = ForeignKey.NO_ACTION,
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["profileId", "timestampMs"])]
)
data class ScreeningReportEntity(
    @PrimaryKey val sessionId: String,
    val profileId: String,
    val timestampMs: Long,
    val isSampleRecord: Boolean,
    val calibrationSummaryJson: String,
    val idrsScore: Int,
    val idrsBand: String,
    val iwgdfTier: String,
    val site: String,
    val thresholdGrms: Float,
    val estimatedDisplacementUm: Float,
    val isoDb: Float,
    val provisionalVeqv: Float,
    val ci95LowVeqv: Float,
    val ci95HighVeqv: Float,
    val catchHonestyPct: Int,
    val reliabilityGrade: String,
    val acousticMasking: String,
    val posture: String,
    val balanceStabilityPct: Int?,
    val rombergRatio: Float?,
    val sensoryJson: String,
    val rombergJson: String?,
    val dnsSymptomsCsv: String,
    val discordanceFlagsCsv: String,
    val symptomChipsCsv: String,
    val carePlanEn: String,
    val carePlanHi: String,
    val carePlanSource: String,
    val fhirR4Json: String,
    val sha256Checksum: String,
    val pdfUri: String?,
    val telemetrySnapshotJson: String
)

data class TrendRow(
    val timestampMs: Long,
    val provisionalVeqv: Float,
    val ci95LowVeqv: Float,
    val ci95HighVeqv: Float,
    val reliabilityGrade: String,
    val isSampleRecord: Boolean
)

/**
 * SAF-08 Clinical Firewall DAO: intentionally exposes ONLY insert, updateCarePlan, updatePdfUri,
 * trend, latest, byId, listForProfile, and delete. Zero @Update methods exist so Phase B can NEVER
 * mutate numeric screening columns.
 */
@Dao
interface ReportDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(row: ScreeningReportEntity)

    @Query("UPDATE screening_reports SET carePlanEn = :en, carePlanHi = :hi, carePlanSource = :source WHERE sessionId = :sessionId")
    suspend fun updateCarePlan(sessionId: String, en: String, hi: String, source: String): Int

    @Query("UPDATE screening_reports SET pdfUri = :uri WHERE sessionId = :sessionId")
    suspend fun updatePdfUri(sessionId: String, uri: String): Int

    @Query(
        "SELECT timestampMs, provisionalVeqv, ci95LowVeqv, ci95HighVeqv, reliabilityGrade, isSampleRecord " +
            "FROM screening_reports " +
            "WHERE profileId = :profileId AND site != 'FINGERTIP_DEMO' AND timestampMs >= :sinceMs " +
            "ORDER BY timestampMs ASC"
    )
    fun trend(profileId: String, sinceMs: Long): Flow<List<TrendRow>>

    @Query(
        "SELECT timestampMs, provisionalVeqv, ci95LowVeqv, ci95HighVeqv, reliabilityGrade, isSampleRecord " +
            "FROM screening_reports " +
            "WHERE profileId = :profileId AND site != 'FINGERTIP_DEMO' AND timestampMs >= :sinceMs " +
            "ORDER BY timestampMs ASC"
    )
    suspend fun trendSnapshot(profileId: String, sinceMs: Long): List<TrendRow>

    @Query("SELECT * FROM screening_reports WHERE profileId = :profileId ORDER BY timestampMs DESC LIMIT 1")
    suspend fun latest(profileId: String): ScreeningReportEntity?

    @Query("SELECT * FROM screening_reports WHERE sessionId = :sessionId LIMIT 1")
    suspend fun byId(sessionId: String): ScreeningReportEntity?

    @Query("SELECT sessionId FROM screening_reports WHERE profileId = :profileId")
    suspend fun sessionIdsForProfile(profileId: String): List<String>

    @Query("SELECT * FROM screening_reports WHERE profileId = :profileId ORDER BY timestampMs DESC")
    fun listForProfile(profileId: String): Flow<List<ScreeningReportEntity>>

    @Query("DELETE FROM screening_reports WHERE sessionId = :sessionId")
    suspend fun delete(sessionId: String): Int
}

@Dao
interface ProfileDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(row: ProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: ProfileEntity)

    @Update
    suspend fun update(row: ProfileEntity): Int

    @Query("SELECT * FROM profiles ORDER BY createdAtMs ASC")
    fun all(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles WHERE profileId = :profileId LIMIT 1")
    suspend fun byId(profileId: String): ProfileEntity?

    @Query("DELETE FROM profiles WHERE profileId = :profileId")
    suspend fun deleteCascade(profileId: String): Int
}

@Dao
interface CalibrationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: CalibrationEntity)

    @Query(
        "SELECT * FROM calibration_profiles " +
            "WHERE deviceModel = :deviceModel AND calibratedAtMs >= :notBeforeMs " +
            "ORDER BY calibratedAtMs DESC LIMIT 1"
    )
    suspend fun latestValid(deviceModel: String, notBeforeMs: Long): CalibrationEntity?

    @Query("SELECT * FROM calibration_profiles ORDER BY calibratedAtMs DESC LIMIT 1")
    suspend fun latestAny(): CalibrationEntity?

    @Query("DELETE FROM calibration_profiles")
    suspend fun invalidateAll(): Int
}

@Database(
    entities = [
        ProfileEntity::class,
        CalibrationEntity::class,
        ScreeningReportEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class SparshDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun calibrationDao(): CalibrationDao
    abstract fun reportDao(): ReportDao

    companion object {
        fun build(context: Context): SparshDatabase =
            Room.databaseBuilder(context.applicationContext, SparshDatabase::class.java, "sparsh_core.db")
                .build()
    }
}
