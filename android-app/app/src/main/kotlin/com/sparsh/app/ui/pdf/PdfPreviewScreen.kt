package com.sparsh.app.ui.pdf

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.sparsh.app.AppContainer
import com.sparsh.app.R
import com.sparsh.app.ui.common.ClinicalActionButton
import com.sparsh.app.ui.common.SparshCard
import com.sparsh.app.ui.components.HeroTopActionRow
import com.sparsh.app.ui.components.SparshCurvedHeroHeader
import com.sparsh.app.ui.theme.LocalSparshColors
import com.sparsh.dsp.model.ScreeningReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun PdfPreviewScreen(
    container: AppContainer,
    sessionId: String,
    onOpenHud: () -> Unit,
    onBack: () -> Unit
) {
    val c = LocalSparshColors.current
    val context = LocalContext.current
    val lang by container.settings.preferredLangFlow.collectAsState()
    val session by container.session.collectAsState()

    var report by remember(sessionId) {
        mutableStateOf<ScreeningReport?>(
            session.activeReport?.takeIf { it.sessionId == sessionId }
        )
    }

    LaunchedEffect(sessionId) {
        if (report == null) {
            report = container.reports.reportById(sessionId)
        }
    }

    val pdfFile = report?.pdfUri?.let(::File)

    val previewBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = pdfFile?.absolutePath) {
        value = if (pdfFile != null && pdfFile.exists()) {
            withContext(Dispatchers.IO) {
                renderPdfFirstPage(pdfFile)
            }
        } else {
            null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        SparshCurvedHeroHeader(bottomCornerRadius = 26.dp) {
            HeroTopActionRow(
                title = stringResource(R.string.pdf_title),
                subtitle = report?.sha256Checksum?.take(8)?.let { "SHA-256 $it" },
                lang = lang,
                onOpenHud = onOpenHud,
                onBack = onBack,
                showOfflineBadge = true
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (pdfFile == null || !pdfFile.exists()) {
                Text("No PDF generated yet.", style = MaterialTheme.typography.bodyLarge, color = c.coral)
            } else {
                SparshCard(elevationDp = 4.dp) {
                    previewBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp,
                            contentDescription = "A4 Doctor PDF Preview",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(595f / 842f)
                        )
                    } ?: Text("Rendering A4 preview…", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                }

                ClinicalActionButton(
                    text = stringResource(R.string.pdf_share),
                    onClick = {
                        val uri = FileProvider.getUriForFile(context, "com.sparsh.app.fileprovider", pdfFile)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share Doctor Screening Report"))
                    }
                )
            }
            Spacer(modifier = Modifier.height(72.dp))
        }
    }
}

private fun renderPdfFirstPage(file: File): ImageBitmap? {
    return runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount <= 0) return null
                renderer.openPage(0).use { page ->
                    val w = 1240
                    val h = (1240f * page.height / page.width.toFloat()).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp.asImageBitmap()
                }
            }
        }
    }.getOrNull()
}
