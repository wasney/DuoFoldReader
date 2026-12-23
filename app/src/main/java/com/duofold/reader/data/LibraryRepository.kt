package com.duofold.reader.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.duofold.reader.data.db.AppDatabase
import com.duofold.reader.engine.BookEngineFactory
import com.duofold.reader.model.BookFormat
import com.duofold.reader.model.BookSource
import com.duofold.reader.model.LibraryBook
import com.duofold.reader.model.OnlineBookItem
import com.duofold.reader.model.ReadingDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class LibraryRepository(private val context: Context) {

    private val dao = AppDatabase.getInstance(context).bookDao()
    val booksDir = File(context.filesDir, "books").apply { mkdirs() }
    val coversDir = File(context.filesDir, "covers").apply { mkdirs() }

    fun observeLibrary(): Flow<List<LibraryBook>> = dao.observeAllBooks()

    suspend fun getBook(id: String): LibraryBook? = dao.getBookById(id)

    suspend fun updateProgress(id: String, currentPage: Int, totalPages: Int) {
        dao.updateProgress(id, currentPage, totalPages)
    }

    suspend fun updateReadingDirection(id: String, direction: ReadingDirection) {
        dao.updateReadingDirection(id, direction)
    }

    suspend fun deleteBook(book: LibraryBook) = withContext(Dispatchers.IO) {
        dao.deleteBook(book.id)
        runCatching { File(book.localPath).delete() }
        book.coverPath?.let { runCatching { File(it).delete() } }
    }

    suspend fun importLocalUri(uri: Uri): Result<LibraryBook> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = resolveFileName(uri) ?: "book_${System.currentTimeMillis()}.epub"
            val format = BookFormat.fromFileName(fileName)
                ?: throw IllegalArgumentException("Unsupported format. Please select an EPUB, CBZ, CBR, or PDF file.")

            val destFile = File(booksDir, "${UUID.randomUUID()}_${fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
            context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Unable to read selected file.")

            importLocalFile(
                file = destFile,
                format = format,
                source = BookSource.LOCAL,
                fallbackTitle = fileName.substringBeforeLast('.')
            )
        }
    }

    suspend fun importLocalFile(
        file: File,
        format: BookFormat,
        source: BookSource,
        remoteId: String? = null,
        fallbackTitle: String? = null,
        fallbackAuthor: String? = null,
        description: String = "",
        readingDirection: ReadingDirection = ReadingDirection.LEFT_TO_RIGHT,
        overrideCoverFile: File? = null
    ): LibraryBook = withContext(Dispatchers.IO) {
        if (remoteId != null) {
            dao.getBookByRemoteId(remoteId)?.let { existing ->
                if (File(existing.localPath).exists()) return@withContext existing
            }
        }

        val meta = BookEngineFactory.extractMetadata(file, format, coversDir)
        val resolvedTitle = if (format.isComicOrFixed && !fallbackTitle.isNullOrBlank()) {
            fallbackTitle
        } else {
            meta.title.ifBlank { fallbackTitle ?: file.nameWithoutExtension }
        }
        val resolvedAuthor = if (
            !fallbackAuthor.isNullOrBlank() &&
            (format.isComicOrFixed || meta.author == "Unknown Author" || meta.author.startsWith("Comic Archive"))
        ) {
            fallbackAuthor
        } else {
            meta.author
        }
        val resolvedCoverPath = if (overrideCoverFile != null && overrideCoverFile.exists()) {
            overrideCoverFile.absolutePath
        } else {
            meta.coverFile?.absolutePath
        }

        val book = LibraryBook(
            id = UUID.randomUUID().toString(),
            title = resolvedTitle,
            author = resolvedAuthor,
            format = format,
            source = source,
            localPath = file.absolutePath,
            coverPath = resolvedCoverPath,
            remoteId = remoteId,
            description = meta.description.ifBlank { description },
            language = meta.language,
            totalPages = meta.totalPages,
            currentPage = 0,
            readingDirection = readingDirection
        )
        dao.upsertBook(book)
        book
    }

    suspend fun importOnlineBook(
        item: OnlineBookItem,
        downloadedFile: File,
        resolvedExtension: String,
        readingDirection: ReadingDirection = ReadingDirection.LEFT_TO_RIGHT,
        overrideCoverFile: File? = null
    ): LibraryBook {
        val format = BookFormat.fromFileName("file.$resolvedExtension") ?: BookFormat.EPUB
        val source = when (item.source) {
            "STANDARD_EBOOKS" -> BookSource.STANDARD_EBOOKS
            "INTERNET_ARCHIVE" -> BookSource.INTERNET_ARCHIVE
            "MANGADEX" -> BookSource.MANGADEX
            "OPDS" -> BookSource.OPDS
            else -> BookSource.GUTENDEX
        }
        return importLocalFile(
            file = downloadedFile,
            format = format,
            source = source,
            remoteId = item.id,
            fallbackTitle = item.title,
            fallbackAuthor = item.author,
            description = item.description,
            readingDirection = readingDirection,
            overrideCoverFile = overrideCoverFile
        )
    }

    private fun resolveFileName(uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else null
        }
    }
}
