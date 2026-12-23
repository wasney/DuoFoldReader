package com.duofold.reader.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.duofold.reader.model.BookFormat
import com.duofold.reader.model.TocEntry
import com.github.junrar.Archive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile

object ComicEngine {

    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif")

    private fun isImageEntry(name: String): Boolean {
        if (name.contains("__MACOSX") || name.substringAfterLast('/').startsWith(".")) return false
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in imageExtensions
    }

    suspend fun extractMetadata(
        file: File,
        format: BookFormat,
        coversDir: File
    ): BookMetadataResult = withContext(Dispatchers.IO) {
        runCatching {
            coversDir.mkdirs()
            val coverTarget = File(coversDir, "${file.nameWithoutExtension.hashCode()}_comic_cover.jpg")
            var totalPages = 1

            if (format == BookFormat.CBZ) {
                ZipFile(file).use { zip ->
                    val entries = zip.entries().asSequence()
                        .filter { !it.isDirectory && isImageEntry(it.name) }
                        .sortedWith(compareBy(NaturalOrderComparator) { it.name })
                        .toList()
                    totalPages = entries.size.coerceAtLeast(1)
                    entries.firstOrNull()?.let { first ->
                        zip.getInputStream(first).use { input ->
                            saveScaledThumbnail(input.readBytes(), coverTarget)
                        }
                    }
                }
            } else {
                Archive(file).use { rar ->
                    val headers = rar.fileHeaders
                        .filter { !it.isDirectory && isImageEntry(it.fileName) }
                        .sortedWith(compareBy(NaturalOrderComparator) { it.fileName })
                    totalPages = headers.size.coerceAtLeast(1)
                    headers.firstOrNull()?.let { first ->
                        val baos = ByteArrayOutputStream()
                        rar.extractFile(first, baos)
                        saveScaledThumbnail(baos.toByteArray(), coverTarget)
                    }
                }
            }

            BookMetadataResult(
                title = file.nameWithoutExtension.replace('_', ' '),
                author = "Comic Archive (${format.displayName})",
                coverFile = if (coverTarget.exists()) coverTarget else null,
                totalPages = totalPages
            )
        }.getOrElse {
            BookMetadataResult(
                title = file.nameWithoutExtension,
                author = "Comic Archive",
                totalPages = 1
            )
        }
    }

    suspend fun open(file: File, format: BookFormat): ReaderDocument =
        withContext(Dispatchers.IO) {
            if (format == BookFormat.CBZ) {
                CbzReaderDocument(file)
            } else {
                CbrReaderDocument(file)
            }
        }

    private fun saveScaledThumbnail(bytes: ByteArray, outFile: File) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        val sample = calculateInSampleSize(opts.outWidth, opts.outHeight, 600, 900)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return
        outFile.outputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
        }
        bmp.recycle()
    }

    internal fun decodeSampledBitmap(bytes: ByteArray, maxWidth: Int = 1800, maxHeight: Int = 2400): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        val sample = calculateInSampleSize(opts.outWidth, opts.outHeight, maxWidth, maxHeight)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private class CbzReaderDocument(file: File) : ReaderDocument {
        private val zip = ZipFile(file)
        private val entries = zip.entries().asSequence()
            .filter { !it.isDirectory && isImageEntry(it.name) }
            .sortedWith(compareBy(NaturalOrderComparator) { it.name })
            .toList()

        override val pageCount: Int
            get() = entries.size.coerceAtLeast(1)

        override val tableOfContents: List<TocEntry> =
            listOf(TocEntry("Cover", 0)) +
                entries.chunked(10).mapIndexed { idx, _ ->
                    val pageIdx = idx * 10
                    if (pageIdx == 0) null else TocEntry("Pages ${pageIdx + 1}–${minOf(pageIdx + 10, entries.size)}", pageIdx)
                }.filterNotNull()

        override suspend fun loadPage(index: Int): RenderedPage = withContext(Dispatchers.IO) {
            val entry = entries.getOrNull(index) ?: return@withContext RenderedPage.EmptyPage(index)
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            val bmp = decodeSampledBitmap(bytes)
            RenderedPage.ImagePage(pageIndex = index, bitmap = bmp, label = "Page ${index + 1}")
        }

        override fun close() {
            runCatching { zip.close() }
        }
    }

    private class CbrReaderDocument(file: File) : ReaderDocument {
        private val rar = Archive(file)
        private val headers = rar.fileHeaders
            .filter { !it.isDirectory && isImageEntry(it.fileName) }
            .sortedWith(compareBy(NaturalOrderComparator) { it.fileName })

        override val pageCount: Int
            get() = headers.size.coerceAtLeast(1)

        override val tableOfContents: List<TocEntry> = listOf(TocEntry("Cover", 0))

        override suspend fun loadPage(index: Int): RenderedPage = withContext(Dispatchers.IO) {
            val header = headers.getOrNull(index) ?: return@withContext RenderedPage.EmptyPage(index)
            val baos = ByteArrayOutputStream()
            synchronized(rar) {
                rar.extractFile(header, baos)
            }
            val bmp = decodeSampledBitmap(baos.toByteArray())
            RenderedPage.ImagePage(pageIndex = index, bitmap = bmp, label = "Page ${index + 1}")
        }

        override fun close() {
            runCatching { rar.close() }
        }
    }
}
