package com.duofold.reader.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.duofold.reader.model.TocEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

object PdfEngine {

    suspend fun extractMetadata(file: File, coversDir: File): BookMetadataResult =
        withContext(Dispatchers.IO) {
            runCatching {
                coversDir.mkdirs()
                val coverTarget = File(coversDir, "${file.nameWithoutExtension.hashCode()}_pdf_cover.jpg")
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val count = renderer.pageCount.coerceAtLeast(1)
                        if (renderer.pageCount > 0) {
                            renderer.openPage(0).use { page ->
                                val scale = 600f / page.width.coerceAtLeast(1)
                                val bmp = Bitmap.createBitmap(
                                    (page.width * scale).toInt().coerceAtLeast(1),
                                    (page.height * scale).toInt().coerceAtLeast(1),
                                    Bitmap.Config.ARGB_8888
                                )
                                Canvas(bmp).drawColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                coverTarget.outputStream().use { out ->
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                                }
                                bmp.recycle()
                            }
                        }
                        BookMetadataResult(
                            title = file.nameWithoutExtension.replace('_', ' '),
                            author = "PDF Document",
                            coverFile = if (coverTarget.exists()) coverTarget else null,
                            totalPages = count
                        )
                    }
                }
            }.getOrElse {
                BookMetadataResult(
                    title = file.nameWithoutExtension,
                    author = "PDF Document",
                    totalPages = 1
                )
            }
        }

    suspend fun open(file: File): ReaderDocument = withContext(Dispatchers.IO) {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(pfd)
        PdfReaderDocument(pfd, renderer)
    }

    private class PdfReaderDocument(
        private val pfd: ParcelFileDescriptor,
        private val renderer: PdfRenderer
    ) : ReaderDocument {
        private val renderMutex = Mutex()

        override val pageCount: Int
            get() = renderer.pageCount.coerceAtLeast(1)

        override val tableOfContents: List<TocEntry> =
            listOf(TocEntry("Page 1", 0))

        override suspend fun loadPage(index: Int): RenderedPage = withContext(Dispatchers.IO) {
            if (index < 0 || index >= renderer.pageCount) {
                return@withContext RenderedPage.EmptyPage(index)
            }
            renderMutex.withLock {
                renderer.openPage(index).use { page ->
                    val targetWidth = 1400
                    val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                    val w = (page.width * scale).toInt().coerceAtLeast(1)
                    val h = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    Canvas(bmp).drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    RenderedPage.ImagePage(pageIndex = index, bitmap = bmp, label = "Page ${index + 1}")
                }
            }
        }

        override fun close() {
            runCatching { renderer.close() }
            runCatching { pfd.close() }
        }
    }
}
