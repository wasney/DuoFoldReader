package com.duofold.reader.engine

import android.graphics.Bitmap
import com.duofold.reader.model.BookFormat
import com.duofold.reader.model.TocEntry
import java.io.File

sealed interface RenderedPage {
    data class TextPage(
        val pageIndex: Int,
        val chapterTitle: String,
        val paragraphs: List<StyledParagraph>
    ) : RenderedPage

    data class ImagePage(
        val pageIndex: Int,
        val bitmap: Bitmap?,
        val label: String = ""
    ) : RenderedPage

    data class EmptyPage(val pageIndex: Int) : RenderedPage
}

data class StyledParagraph(
    val text: String,
    val style: ParagraphStyle = ParagraphStyle.BODY
)

enum class ParagraphStyle {
    CHAPTER_TITLE,
    HEADING,
    BODY,
    QUOTE
}

data class BookMetadataResult(
    val title: String,
    val author: String,
    val description: String = "",
    val language: String = "en",
    val coverFile: File? = null,
    val totalPages: Int = 1
)

interface ReaderDocument : AutoCloseable {
    val pageCount: Int
    val tableOfContents: List<TocEntry>
    suspend fun loadPage(index: Int): RenderedPage
    fun repaginate(charsPerPage: Int) {}
}

object NaturalOrderComparator : Comparator<String> {
    private val chunkRegex = Regex("(\\d+|\\D+)")
    override fun compare(a: String, b: String): Int {
        val partsA = chunkRegex.findAll(a.lowercase()).map { it.value }.toList()
        val partsB = chunkRegex.findAll(b.lowercase()).map { it.value }.toList()
        val count = minOf(partsA.size, partsB.size)
        for (i in 0 until count) {
            val pa = partsA[i]
            val pb = partsB[i]
            val na = pa.toLongOrNull()
            val nb = pb.toLongOrNull()
            val cmp = if (na != null && nb != null) {
                na.compareTo(nb)
            } else {
                pa.compareTo(pb)
            }
            if (cmp != 0) return cmp
        }
        return partsA.size.compareTo(partsB.size)
    }
}

object BookEngineFactory {
    suspend fun extractMetadata(
        file: File,
        format: BookFormat,
        coversDir: File
    ): BookMetadataResult {
        return when (format) {
            BookFormat.EPUB -> EpubEngine.extractMetadata(file, coversDir)
            BookFormat.CBZ, BookFormat.CBR -> ComicEngine.extractMetadata(file, format, coversDir)
            BookFormat.PDF -> PdfEngine.extractMetadata(file, coversDir)
        }
    }

    suspend fun openDocument(
        file: File,
        format: BookFormat,
        charsPerPage: Int = 1350
    ): ReaderDocument {
        return when (format) {
            BookFormat.EPUB -> EpubEngine.open(file, charsPerPage)
            BookFormat.CBZ, BookFormat.CBR -> ComicEngine.open(file, format)
            BookFormat.PDF -> PdfEngine.open(file)
        }
    }
}
