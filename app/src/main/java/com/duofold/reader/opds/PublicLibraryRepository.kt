package com.duofold.reader.opds

import android.net.Uri
import com.duofold.reader.model.OnlineBookItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.File

enum class OnlineCatalogSource(val displayName: String, val subtitle: String) {
    MANGADEX("MangaDex", "Free manga chapters (Right-to-Left)"),
    INTERNET_ARCHIVE_COMICS("Archive.org Comics", "Free public domain comics, manga & graphic novels"),
    CUSTOM_OPDS("OPDS / Servers", "Connect Komga, Kavita, Suwayomi & Calibre-Web"),
    GUTENDEX("Project Gutenberg", "70,000+ free classic EPUBs"),
    STANDARD_EBOOKS("Standard Ebooks", "Beautifully typeset public domain books")
}

@Serializable
private data class GutendexResponse(
    val results: List<GutendexBook> = emptyList()
)

@Serializable
private data class GutendexBook(
    val id: Int,
    val title: String,
    val authors: List<GutendexAuthor> = emptyList(),
    val subjects: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    val formats: Map<String, String> = emptyMap()
)

@Serializable
private data class GutendexAuthor(
    val name: String
)

@Serializable
private data class ArchiveSearchResponse(
    val response: ArchiveResponseBody? = null
)

@Serializable
private data class ArchiveResponseBody(
    val docs: List<ArchiveDoc> = emptyList()
)

@Serializable
private data class ArchiveDoc(
    val identifier: String,
    val title: String? = null,
    val creator: JsonElement? = null,
    val description: JsonElement? = null
)

@Serializable
private data class ArchiveMetadataResponse(
    val files: List<ArchiveFileEntry> = emptyList()
)

@Serializable
private data class ArchiveFileEntry(
    val name: String,
    val format: String? = null
)

private fun JsonElement?.asReadableString(): String {
    return when (this) {
        is JsonPrimitive -> this.contentOrNull.orEmpty()
        is JsonArray -> this.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.joinToString(", ")
        else -> ""
    }
}

/**
 * Fetches free, open-access books & comics from:
 * 1. Project Gutenberg (Gutendex JSON API)
 * 2. Standard Ebooks (OPDS Atom Feed)
 * 3. Internet Archive (Public Domain Comics, Manga & Graphic Novels)
 * (MangaDex and Custom OPDS catalogs are handled by their dedicated repositories.)
 */
class PublicLibraryRepository {

    private val http = OkHttpClient()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun searchCatalog(
        source: OnlineCatalogSource,
        query: String,
        topic: String = ""
    ): Result<List<OnlineBookItem>> = withContext(Dispatchers.IO) {
        when (source) {
            OnlineCatalogSource.GUTENDEX -> searchGutendex(query, topic)
            OnlineCatalogSource.STANDARD_EBOOKS -> searchStandardEbooks(query)
            OnlineCatalogSource.INTERNET_ARCHIVE_COMICS -> searchInternetArchiveComics(query, topic)
            OnlineCatalogSource.MANGADEX, OnlineCatalogSource.CUSTOM_OPDS -> Result.success(emptyList())
        }
    }

    private fun searchGutendex(query: String, topic: String): Result<List<OnlineBookItem>> = runCatching {
        val builder = Uri.parse("https://gutendex.com/books").buildUpon()
        if (query.isNotBlank()) builder.appendQueryParameter("search", query.trim())
        if (topic.isNotBlank()) builder.appendQueryParameter("topic", topic.trim())

        val req = Request.Builder()
            .url(builder.build().toString())
            .header("User-Agent", "DuoFoldReader/1.1")
            .build()

        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Gutendex HTTP ${resp.code}")
            val parsed = json.decodeFromString<GutendexResponse>(resp.body?.string().orEmpty())
            parsed.results.mapNotNull { book ->
                val epubUrl = book.formats["application/epub+zip"]
                    ?: book.formats.entries.firstOrNull { it.key.contains("epub") }?.value
                    ?: return@mapNotNull null
                val coverUrl = book.formats["image/jpeg"]
                val author = book.authors.firstOrNull()?.name ?: "Unknown Author"
                OnlineBookItem(
                    id = "gutendex_${book.id}",
                    title = book.title,
                    author = author,
                    source = "GUTENDEX",
                    format = "EPUB",
                    downloadUrl = epubUrl,
                    coverUrl = coverUrl,
                    subjects = book.subjects.take(4),
                    language = book.languages.firstOrNull() ?: "en"
                )
            }
        }
    }

    private fun searchStandardEbooks(query: String): Result<List<OnlineBookItem>> = runCatching {
        val url = if (query.isNotBlank()) {
            Uri.parse("https://standardebooks.org/feeds/opds/all").buildUpon()
                .appendQueryParameter("query", query.trim())
                .build()
                .toString()
        } else {
            "https://standardebooks.org/feeds/opds/new-releases"
        }

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "DuoFoldReader/1.1")
            .build()

        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Standard Ebooks HTTP ${resp.code}")
            val xml = resp.body?.string().orEmpty()
            val doc = Jsoup.parse(xml, "", Parser.xmlParser())
            doc.select("entry").mapNotNull { entry ->
                val title = entry.selectFirst("title")?.text()?.trim() ?: return@mapNotNull null
                val author = entry.selectFirst("author > name")?.text()?.trim() ?: "Standard Ebooks"
                val id = entry.selectFirst("id")?.text()?.trim() ?: title.hashCode().toString()
                val summary = entry.selectFirst("summary, content")?.text()?.trim() ?: ""

                val epubHref = entry.select("link[type*=epub]").firstOrNull()?.attr("href")
                    ?: return@mapNotNull null
                val coverHref = entry.select("link[rel*=image], link[rel*=thumbnail]").firstOrNull()?.attr("href")

                val absoluteEpub = if (epubHref.startsWith("http")) epubHref else "https://standardebooks.org$epubHref"
                val absoluteCover = coverHref?.let {
                    if (it.startsWith("http")) it else "https://standardebooks.org$it"
                }

                OnlineBookItem(
                    id = "se_${id.hashCode()}",
                    title = title,
                    author = author,
                    source = "STANDARD_EBOOKS",
                    format = "EPUB",
                    downloadUrl = absoluteEpub,
                    coverUrl = absoluteCover,
                    description = summary
                )
            }
        }
    }

    private fun searchInternetArchiveComics(query: String, topic: String): Result<List<OnlineBookItem>> = runCatching {
        val topicClause = when (topic.lowercase()) {
            "golden_age" -> "(collection:comics_golden_age OR subject:\"golden age\")"
            "manga" -> "(subject:manga OR collection:manga OR title:manga)"
            "scifi" -> "(subject:\"science fiction\" OR subject:\"sci-fi\") AND (collection:comics OR subject:comics)"
            "graphic_novels" -> "(subject:\"graphic novels\" OR subject:\"graphic novel\")"
            else -> "(collection:comics OR subject:comics)"
        }

        val searchClause = if (query.isNotBlank()) {
            "(${query.trim()}) AND mediatype:texts AND $topicClause"
        } else {
            "mediatype:texts AND $topicClause AND format:(Comic Book ZIP OR EPUB OR Text PDF)"
        }

        val url = Uri.parse("https://archive.org/advancedsearch.php").buildUpon()
            .appendQueryParameter("q", searchClause)
            .appendQueryParameter("fl[]", "identifier,title,creator,description")
            .appendQueryParameter("sort[]", "downloads desc")
            .appendQueryParameter("rows", "24")
            .appendQueryParameter("output", "json")
            .build()
            .toString()

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "DuoFoldReader/1.1")
            .build()

        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Internet Archive HTTP ${resp.code}")
            val parsed = json.decodeFromString<ArchiveSearchResponse>(resp.body?.string().orEmpty())
            val docs = parsed.response?.docs.orEmpty()
            docs.map { doc ->
                val creatorStr = doc.creator.asReadableString().ifBlank { "Internet Archive" }
                val descStr = doc.description.asReadableString().take(240)
                OnlineBookItem(
                    id = "ia_${doc.identifier}",
                    title = doc.title ?: doc.identifier,
                    author = creatorStr,
                    source = "INTERNET_ARCHIVE",
                    format = "CBZ/PDF",
                    downloadUrl = "https://archive.org/metadata/${doc.identifier}",
                    coverUrl = "https://archive.org/services/img/${doc.identifier}",
                    description = descStr
                )
            }
        }
    }

    /**
     * Resolves Internet Archive metadata URL into a direct CBZ/CBR/EPUB/PDF download URL when needed,
     * then downloads the file to [destinationDir].
     */
    suspend fun downloadBook(
        item: OnlineBookItem,
        destinationDir: File,
        onProgress: (Float) -> Unit = {}
    ): Result<Pair<File, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val (actualUrl, ext) = if (item.source == "INTERNET_ARCHIVE" && item.downloadUrl.contains("/metadata/")) {
                resolveArchiveDownloadUrl(item.downloadUrl)
            } else {
                item.downloadUrl to item.format.lowercase().ifBlank { "epub" }
            }

            val safeName = item.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48)
            val targetFile = File(destinationDir, "${safeName}_${item.id.hashCode()}.$ext")
            destinationDir.mkdirs()

            val req = Request.Builder()
                .url(actualUrl)
                .header("User-Agent", "DuoFoldReader/1.1")
                .build()

            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("Download HTTP ${resp.code}")
                val body = resp.body ?: throw IllegalStateException("Empty download body")
                val total = body.contentLength()
                body.byteStream().use { input ->
                    targetFile.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var copied = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            if (total > 0) {
                                onProgress((copied.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
            onProgress(1f)
            targetFile to ext
        }
    }

    private fun resolveArchiveDownloadUrl(metadataUrl: String): Pair<String, String> {
        val identifier = metadataUrl.substringAfterLast('/')
        val req = Request.Builder()
            .url(metadataUrl)
            .header("User-Agent", "DuoFoldReader/1.1")
            .build()

        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Archive metadata HTTP ${resp.code}")
            val meta = json.decodeFromString<ArchiveMetadataResponse>(resp.body?.string().orEmpty())
            val preferred = meta.files.firstOrNull { it.name.endsWith(".cbz", ignoreCase = true) }
                ?: meta.files.firstOrNull { it.name.endsWith(".epub", ignoreCase = true) }
                ?: meta.files.firstOrNull { it.name.endsWith(".cbr", ignoreCase = true) }
                ?: meta.files.firstOrNull { it.name.endsWith(".pdf", ignoreCase = true) }
                ?: throw IllegalStateException("No readable CBZ, EPUB, or PDF file found in this archive item")

            val ext = preferred.name.substringAfterLast('.', "pdf").lowercase()
            val encodedName = Uri.encode(preferred.name, "/")
            return "https://archive.org/download/$identifier/$encodedName" to ext
        }
    }
}
