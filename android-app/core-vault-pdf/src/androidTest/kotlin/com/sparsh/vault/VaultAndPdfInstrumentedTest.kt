package com.sparsh.vault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.sparsh.dsp.CanonicalJson
import com.sparsh.dsp.FhirBundleBuilder
import com.sparsh.dsp.Sha256
import com.sparsh.dsp.model.CalibrationProfile
import com.sparsh.dsp.model.LraDriverMode
import com.sparsh.vault.VaultMappers.toDomain
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VaultAndPdfInstrumentedTest {

    private lateinit var context: Context
    private lateinit var db: SparshDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SparshDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun itPdf01_generatesValidSinglePageA4Pdf(): Unit = runBlocking {
        SampleHistorySeeder.seed(db, SampleHistorySeeder.REFERENCE_ANCHOR_MS)
        val profile = db.profileDao().byId(SampleHistorySeeder.SAMPLE_PROFILE_ID)!!.toDomain()
        val report = db.reportDao().latest(SampleHistorySeeder.SAMPLE_PROFILE_ID)!!.toDomain()
        val trend = db.reportDao().trendSnapshot(profile.profileId, 0L).map { it.toDomain() }
        val cal = sampleCalibration()

        val gen = PdfReportGenerator(context, QrEncoder()).generate(
            report = report,
            profile = profile,
            calibration = cal,
            trend = trend
        )
        assertTrue("PDF generation must succeed", gen is com.sparsh.dsp.model.Outcome.Ok)
        val pdfFile = (gen as com.sparsh.dsp.model.Outcome.Ok).value
        assertTrue("PDF file must exist", pdfFile.exists() && pdfFile.length() > 1024L)

        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                assertEquals("Doctor PDF must be strictly 1 page", 1, renderer.pageCount)
                renderer.openPage(0).use { page ->
                    assertEquals(PdfReportGenerator.PAGE_PT_W, page.width)
                    assertEquals(PdfReportGenerator.PAGE_PT_H, page.height)
                    val bmp = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val nonWhite = countNonWhitePixels(bmp)
                    assertTrue("Rendered PDF must contain vector ink (nonWhite=$nonWhite)", nonWhite > 5_000)
                    bmp.recycle()
                }
            }
        }
        pdfFile.delete()
    }

    @Test
    fun itPdf02_qrBitmapRoundTripsViaZxingToExactSha256(): Unit = runBlocking {
        SampleHistorySeeder.seed(db, SampleHistorySeeder.REFERENCE_ANCHOR_MS)
        val report = db.reportDao().latest(SampleHistorySeeder.SAMPLE_PROFILE_ID)!!.toDomain()

        val qrEncoder = QrEncoder()
        val encoded = qrEncoder.encodeReport(report, "male")
        assertTrue(encoded is com.sparsh.dsp.model.Outcome.Ok)
        val matrix = (encoded as com.sparsh.dsp.model.Outcome.Ok).value.matrix
        val bmp = qrEncoder.renderBitmap(matrix, 600)

        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val lum = RGBLuminanceSource(bmp.width, bmp.height, pixels)
        val binary = BinaryBitmap(HybridBinarizer(lum))
        val decoded = QRCodeReader().decode(binary)
        bmp.recycle()

        val bundleJson = FhirBundleBuilder.decodeQrPayload(decoded.text)
        val reconstructedCanonical = FhirBundleBuilder.canonicalPayloadFromBundle(bundleJson)
        val shaRecomputed = Sha256.hex(reconstructedCanonical)
        assertEquals(report.sha256Checksum, shaRecomputed)
    }

    @Test
    fun itPdf03_rendersHindiDevanagariCarePlanTextCleanly(): Unit = runBlocking {
        SampleHistorySeeder.seed(db, SampleHistorySeeder.REFERENCE_ANCHOR_MS)
        val profile = db.profileDao().byId(SampleHistorySeeder.SAMPLE_PROFILE_ID)!!.toDomain()
        val base = db.reportDao().latest(SampleHistorySeeder.SAMPLE_PROFILE_ID)!!.toDomain()
        val hindiPlan = "1. रोज़ दोनों पैरों को, उँगलियों के बीच भी, ध्यान से देखें।\n2. कभी नंगे पैर न चलें।"
        val report = base.withCarePlan(base.carePlanEn, hindiPlan, "GEMMA_3N_E2B")

        val out = PdfReportGenerator(context).generate(report, profile, sampleCalibration(), emptyList())
        assertTrue(out is com.sparsh.dsp.model.Outcome.Ok)
        val file = (out as com.sparsh.dsp.model.Outcome.Ok).value

        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                renderer.openPage(0).use { page ->
                    val bmp = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    var hiInk = 0
                    for (y in 450 until 720) {
                        for (x in 300 until 560) {
                            if (bmp.getPixel(x, y) != android.graphics.Color.TRANSPARENT &&
                                android.graphics.Color.red(bmp.getPixel(x, y)) < 220
                            ) {
                                hiInk++
                            }
                        }
                    }
                    assertTrue("Hindi Devanagari care-plan region must render visible ink ($hiInk px)", hiInk > 200)
                    bmp.recycle()
                }
            }
        }
        file.delete()
    }

    @Test
    fun itPdf04_sampleHistoryWatermarkRendersAndRoomPersistsAcrossReopen(): Unit = runBlocking {
        val dbName = "sparsh_it_persist_test.db"
        context.deleteDatabase(dbName)
        val fileDb = Room.databaseBuilder(context, SparshDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            SampleHistorySeeder.seed(fileDb, SampleHistorySeeder.REFERENCE_ANCHOR_MS)
        } finally {
            fileDb.close()
        }

        val reopened = Room.databaseBuilder(context, SparshDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val loaded = reopened.reportDao().latest(SampleHistorySeeder.SAMPLE_PROFILE_ID)!!.toDomain()
            val prof = reopened.profileDao().byId(SampleHistorySeeder.SAMPLE_PROFILE_ID)!!.toDomain()
            val samplePdf = (PdfReportGenerator(context).generate(loaded, prof, sampleCalibration(), emptyList())
                as com.sparsh.dsp.model.Outcome.Ok).value
            val sampleBytes = samplePdf.readBytes()
            val nonSamplePdf = (PdfReportGenerator(context).generate(
                loaded.copy(isSampleRecord = false),
                prof.copy(isSampleDemoProfile = false),
                sampleCalibration(),
                emptyList()
            ) as com.sparsh.dsp.model.Outcome.Ok).value
            val nonSampleBytes = nonSamplePdf.readBytes()

            assertFalse("Sample PDF bytes must differ due to watermark", sampleBytes.contentEquals(nonSampleBytes))
            samplePdf.delete()
            nonSamplePdf.delete()
        } finally {
            reopened.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun saf08_roomCarePlanUpdateNeverMutatesDeterministicScores(): Unit = runBlocking {
        SampleHistorySeeder.seed(db, SampleHistorySeeder.REFERENCE_ANCHOR_MS)
        val before = db.reportDao().latest(SampleHistorySeeder.SAMPLE_PROFILE_ID)!!
        val originalCanonical = CanonicalJson.payload(before.toDomain())

        val updatedRows = db.reportDao().updateCarePlan(
            sessionId = before.sessionId,
            en = "1. Check both feet daily.\n2. Wear closed footwear.",
            hi = "1. रोज़ दोनों पैर देखें।\n2. बंद जूते पहनें।",
            source = "GEMMA_3N_E2B"
        )
        assertEquals(1, updatedRows)

        val after = db.reportDao().byId(before.sessionId)!!
        assertEquals("GEMMA_3N_E2B", after.carePlanSource)
        assertEquals(before.provisionalVeqv, after.provisionalVeqv, 0f)
        assertEquals(before.thresholdGrms, after.thresholdGrms, 0f)
        assertEquals(before.iwgdfTier, after.iwgdfTier)
        assertEquals(before.idrsScore, after.idrsScore)
        assertEquals(before.sha256Checksum, after.sha256Checksum)
        assertEquals(originalCanonical, CanonicalJson.payload(after.toDomain()))
    }

    @Test
    fun saveProfile_preservesReportHistoryAndExcludesIncompleteTrend(): Unit = runBlocking {
        SampleHistorySeeder.seed(db, SampleHistorySeeder.REFERENCE_ANCHOR_MS)
        val repo = ReportRepository(context, db)
        val originalEntity = db.profileDao().byId(SampleHistorySeeder.SAMPLE_PROFILE_ID)!!
        val originalReportsCount = db.reportDao().sessionIdsForProfile(SampleHistorySeeder.SAMPLE_PROFILE_ID).size
        assertEquals(5, originalReportsCount)

        // Updating profile via saveProfile() MUST NOT trigger ON DELETE CASCADE.
        val updated = originalEntity.toDomain().copy(waistCm = 99f, activityLevel = 30)
        repo.saveProfile(updated)
        val afterEntity = db.profileDao().byId(SampleHistorySeeder.SAMPLE_PROFILE_ID)!!
        assertEquals(99f, afterEntity.waistCm, 0.01f)
        assertEquals(originalEntity.createdAtMs, afterEntity.createdAtMs)
        assertEquals(originalEntity.consentAcceptedAtMs, afterEntity.consentAcceptedAtMs)
        assertEquals(5, db.reportDao().sessionIdsForProfile(SampleHistorySeeder.SAMPLE_PROFILE_ID).size)

        // INCOMPLETE (balance-only) report must NOT pollute the 6-month sensitivity trend.
        val sampleLatest = db.reportDao().latest(SampleHistorySeeder.SAMPLE_PROFILE_ID)!!
        db.reportDao().insert(
            sampleLatest.copy(
                sessionId = "incomplete-balance-only-1",
                timestampMs = SampleHistorySeeder.REFERENCE_ANCHOR_MS + 1000L,
                reliabilityGrade = "INCOMPLETE",
                provisionalVeqv = 0f
            )
        )
        val trendRows = repo.trendSnapshot(SampleHistorySeeder.SAMPLE_PROFILE_ID, 0L)
        assertEquals(5, trendRows.size)
        assertTrue(trendRows.none { it.reliabilityGrade == com.sparsh.dsp.model.ReliabilityGrade.INCOMPLETE })
    }

    private fun countNonWhitePixels(bmp: Bitmap): Int {
        var count = 0
        for (y in 0 until bmp.height step 2) {
            for (x in 0 until bmp.width step 2) {
                val p = bmp.getPixel(x, y)
                if (android.graphics.Color.red(p) < 245 ||
                    android.graphics.Color.green(p) < 245 ||
                    android.graphics.Color.blue(p) < 245
                ) {
                    count++
                }
            }
        }
        return count
    }

    private fun sampleCalibration(): CalibrationProfile = CalibrationProfile(
        calibrationId = "cal-12345678",
        deviceModel = "TestPhone",
        androidApi = 36,
        lraDriverMode = LraDriverMode.API_36_ENVELOPE,
        targetFreqHz = 110f,
        imuActualHz = 400f,
        imuJitterMs = 0.25f,
        dominantOrAliasHz = 110.2f,
        noiseFloorG = 0.0012f,
        deadzoneAmpMin = 45,
        lutAmps = intArrayOf(0, 20, 45, 80, 120, 165, 210, 255),
        lutGrms = floatArrayOf(0f, 0.0006f, 0.021f, 0.092f, 0.198f, 0.25f, 0.3565f, 0.448f),
        fitR2 = 0.96f,
        warningFlags = 0,
        calibratedAtMs = SampleHistorySeeder.REFERENCE_ANCHOR_MS,
        actuatorLatencyMs = 10f
    )
}
