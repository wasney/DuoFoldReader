package com.duofold.reader.opds

import android.net.Uri
import com.duofold.reader.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class MangaSeriesItem(
    val id: String,
    val title: String,
    val author: String,
    val description: String,
    val coverThumbUrl: String?,
    val coverLargeUrl: String?,
    val tags: List<String>,
    val status: String,
    val year: Int?
)

data class MangaChapterItem(
    val id: String,
    val volume: String?,
    val chapter: String?,
    val title: String,
    val pages: Int,
    val scanlationGroup: String,
    val language: String,
    val publishAt: String
) {
    val displayLabel: String
        get() = buildString {
            if (!volume.isNullOrBlank()) append("Vol. $volume ")
            if (!chapter.isNullOrBlank()) append("Ch. $chapter") else append("Oneshot")
            if (title.isNotBlank()) append(" — $title")
        }.trim()
}

@Serializable
private data class MdMangaListResponse(
    val data: List<MdMangaEntity> = emptyList()
)

@Serializable
private data class MdMangaEntity(
    val id: String,
    val attributes: MdMangaAttributes = MdMangaAttributes(),
    val relationships: List<MdRelationship> = emptyList()
)

@Serializable
private data class MdMangaAttributes(
    val title: Map<String, String> = emptyMap(),
    val description: Map<String, String> = emptyMap(),
    val status: String? = null,
    val year: Int? = null,
    val tags: List<MdTag> = emptyList()
)

@Serializable
private data class MdTag(
    val attributes: MdTagAttributes = MdTagAttributes()
)

@Serializable
private data class MdTagAttributes(
    val name: Map<String, String> = emptyMap()
)

@Serializable
private data class MdRelationship(
    val id: String = "",
    val type: String = "",
    val attributes: JsonObject? = null
)

@Serializable
private data class MdChapterFeedResponse(
    val data: List<MdChapterEntity> = emptyList()
)

@Serializable
private data class MdChapterEntity(
    val id: String,
    val attributes: MdChapterAttributes = MdChapterAttributes(),
    val relationships: List<MdRelationship> = emptyList()
)

@Serializable
private data class MdChapterAttributes(
    val volume: String? = null,
    val chapter: String? = null,
    val title: String? = null,
    val translatedLanguage: String? = null,
    val externalUrl: String? = null,
    val isUnavailable: Boolean = false,
    val pages: Int = 0,
    val publishAt: String? = null
)

@Serializable
private data class MdAtHomeResponse(
    val baseUrl: String = "",
    val chapter: MdAtHomeChapter = MdAtHomeChapter()
)

@Serializable
private data class MdAtHomeChapter(
    val hash: String = "",
    val data: List<String> = emptyList(),
    val dataSaver: List<String> = emptyList()
)

/**
 * Built-in MangaDex public REST API v5 client.
 * Searches manga with active readable chapters, lists chapter feeds (filtering out external/empty entries),
 * and packages chapter pages into local CBZ archives for offline 3D spread reading.
 */
class MangaDexRepository {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }
    private val userAgent = "DuoFoldReader/${BuildConfig.VERSION_NAME}"

    suspend fun searchManga(
        query: String,
        demographic: String = ""
    ): Result<List<MangaSeriesItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val builder = Uri.parse("https://api.mangadex.org/manga").buildUpon()
                .appendQueryParameter("limit", "24")
                .appendQueryParameter("hasAvailableChapters", "true")
                .appendQueryParameter("availableTranslatedLanguage[]", "en")
                .appendQueryParameter("contentRating[]", "safe")
                .appendQueryParameter("contentRating[]", "suggestive")
                .appendQueryParameter("includes[]", "cover_art")
                .appendQueryParameter("includes[]", "author")

            if (query.isNotBlank()) {
                builder.appendQueryParameter("title", query.trim())
            } else {
                builder.appendQueryParameter("order[latestUploadedChapter]", "desc")
            }

            if (demographic.isNotBlank()) {
                builder.appendQueryParameter("publicationDemographic[]", demographic.trim().lowercase())
            }

            val req = Request.Builder()
                .url(builder.build().toString())
                .header("User-Agent", userAgent)
                .build()

            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("MangaDex HTTP ${resp.code}")
                }
                val parsed = json.decodeFromString<MdMangaListResponse>(resp.body?.string().orEmpty())
                parsed.data.map { entity ->
                    val title = entity.attributes.title["en"]
                        ?: entity.attributes.title["ja-ro"]
                        ?: entity.attributes.title.values.firstOrNull()
                        ?: "Untitled Manga"
                    val desc = entity.attributes.description["en"]
                        ?: entity.attributes.description.values.firstOrNull()
                        ?: ""
                    val author = entity.relationships
                        .firstOrNull { it.type == "author" }
                        ?.attributes
                        ?.get("name")
                        ?.jsonPrimitive
                        ?.contentOrNull
                        ?: "MangaDex"
                    val coverFile = entity.relationships
                        .firstOrNull { it.type == "cover_art" }
                        ?.attributes
                        ?.get("fileName")
                        ?.jsonPrimitive
                        ?.contentOrNull
                    val tags = entity.attributes.tags.mapNotNull { tag ->
                        tag.attributes.name["en"]
                    }.take(4)

                    MangaSeriesItem(
                        id = entity.id,
                        title = title,
                        author = author,
                        description = desc.take(360),
                        coverThumbUrl = coverFile?.let { "https://uploads.mangadex.org/covers/${entity.id}/$it.256.jpg" },
                        coverLargeUrl = coverFile?.let { "https://uploads.mangadex.org/covers/${entity.id}/$it.512.jpg" },
                        tags = tags,
                        status = entity.attributes.status?.replaceFirstChar { it.uppercase() } ?: "",
                        year = entity.attributes.year
                    )
                }
            }
        }
    }

    suspend fun fetchChapters(mangaId: String): Result<List<MangaChapterItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val english = fetchChaptersInternal(mangaId, englishOnly = true)
            if (english.isNotEmpty()) {
                english
            } else {
                // Fallback to all languages if no readable English chapters exist
                fetchChaptersInternal(mangaId, englishOnly = false)
            }
        }
    }

    private fun fetchChaptersInternal(mangaId: String, englishOnly: Boolean): List<MangaChapterItem> {
        val builder = Uri.parse("https://api.mangadex.org/manga/$mangaId/feed").buildUpon()
            .appendQueryParameter("includeExternalUrl", "0")
            .appendQueryParameter("includeEmptyPages", "0")
            .appendQueryParameter("includeFuturePublishAt", "0")
            .appendQueryParameter("limit", "100")
            .appendQueryParameter("order[chapter]", "desc")
            .appendQueryParameter("includes[]", "scanlation_group")

        if (englishOnly) {
            builder.appendQueryParameter("translatedLanguage[]", "en")
        }

        val req = Request.Builder()
            .url(builder.build().toString())
            .header("User-Agent", userAgent)
            .build()

        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("MangaDex chapters HTTP ${resp.code}")
            }
            val parsed = json.decodeFromString<MdChapterFeedResponse>(resp.body?.string().orEmpty())
            return parsed.data
                .filter { entity ->
                    entity.attributes.pages > 0 &&
                        entity.attributes.externalUrl.isNullOrBlank() &&
                        !entity.attributes.isUnavailable
                }
                .map { entity ->
                    val group = entity.relationships
                        .firstOrNull { it.type == "scanlation_group" }
                        ?.attributes
                        ?.get("name")
                        ?.jsonPrimitive
                        ?.contentOrNull
                        ?: ""
                    MangaChapterItem(
                        id = entity.id,
                        volume = entity.attributes.volume,
                        chapter = entity.attributes.chapter,
                        title = entity.attributes.title.orEmpty(),
                        pages = entity.attributes.pages,
                        scanlationGroup = group,
                        language = entity.attributes.translatedLanguage ?: "en",
                        publishAt = entity.attributes.publishAt.orEmpty()
                    )
                }
        }
    }

    /**
     * Downloads a MangaDex chapter via the at-home server into a CBZ archive
     * and optionally downloads the series cover image to [coversDir].
     */
    suspend fun downloadChapterAsCbz(
        series: MangaSeriesItem,
        chapter: MangaChapterItem,
        booksDir: File,
        coversDir: File,
        onProgress: (Float) -> Unit = {}
    ): Result<Pair<File, File?>> = withContext(Dispatchers.IO) {
        runCatching {
            val atHomeReq = Request.Builder()
                .url("https://api.mangadex.org/at-home/server/${chapter.id}")
                .header("User-Agent", userAgent)
                .build()

            val atHome = http.newCall(atHomeReq).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("MangaDex at-home HTTP ${resp.code}")
                json.decodeFromString<MdAtHomeResponse>(resp.body?.string().orEmpty())
            }

            val baseUrl = atHome.baseUrl.trimEnd('/')
            val hash = atHome.chapter.hash
            val fullPages = atHome.chapter.data
            val saverPages = atHome.chapter.dataSaver
            val pageCount = maxOf(fullPages.size, saverPages.size)
            if (baseUrl.isBlank() || hash.isBlank() || pageCount == 0) {
                throw IllegalStateException("No downloadable pages returned for this chapter.")
            }

            booksDir.mkdirs()
            coversDir.mkdirs()

            val safeTitle = series.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(36)
            val safeCh = (chapter.chapter ?: "oneshot").replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val cbzFile = File(booksDir, "md_${safeTitle}_ch${safeCh}_${chapter.id.take(8)}.cbz")
            val tempFile = File(booksDir, "${cbzFile.name}.tmp")

            var downloadedCount = 0
            try {
                ZipOutputStream(tempFile.outputStream().buffered()).use { zos ->
                    for (i in 0 until pageCount) {
                        val fullFile = fullPages.getOrNull(i)
                        val saverFile = saverPages.getOrNull(i)
                        val candidates = buildList {
                            if (fullFile != null) add("$baseUrl/data/$hash/$fullFile" to fullFile)
                            if (saverFile != null) add("$baseUrl/data-saver/$hash/$saverFile" to saverFile)
                        }

                        var pageBytes: ByteArray? = null
                        var chosenExt = "jpg"
                        for ((url, fname) in candidates) {
                            val pageReq = Request.Builder()
                                .url(url)
                                .header("User-Agent", userAgent)
                                .build()
                            val attempt = runCatching {
                                http.newCall(pageReq).execute().use { r ->
                                    if (r.isSuccessful) r.body?.bytes() else null
                                }
                            }.getOrNull()
                            if (attempt != null && attempt.isNotEmpty()) {
                                pageBytes = attempt
                                chosenExt = fname.substringAfterLast('.', "jpg").lowercase()
                                break
                            }
                        }

                        if (pageBytes != null) {
                            val entryName = String.format("%04d.%s", i + 1, chosenExt)
                            zos.putNextEntry(ZipEntry(entryName))
                            zos.write(pageBytes)
                            zos.closeEntry()
                            downloadedCount++
                        }

                        onProgress(((i + 1).toFloat() / pageCount).coerceIn(0.02f, 0.98f))
                    }
                }

                if (downloadedCount == 0) {
                    throw IllegalStateException("Failed to download chapter pages from MangaDex.")
                }

                if (cbzFile.exists()) cbzFile.delete()
                if (!tempFile.renameTo(cbzFile)) {
                    tempFile.copyTo(cbzFile, overwrite = true)
                    tempFile.delete()
                }
            } catch (e: Exception) {
                tempFile.delete()
                throw e
            }

            // Download series cover art for bookshelf and outer cover display
            val coverUrl = series.coverLargeUrl ?: series.coverThumbUrl
            val coverFile = if (!coverUrl.isNullOrBlank()) {
                val targetCover = File(coversDir, "md_cover_${series.id}.jpg")
                if (targetCover.exists()) {
                    targetCover
                } else {
                    runCatching {
                        val cReq = Request.Builder()
                            .url(coverUrl)
                            .header("User-Agent", userAgent)
                            .build()
                        http.newCall(cReq).execute().use { r ->
                            if (r.isSuccessful) {
                                r.body?.byteStream()?.use { inp ->
                                    targetCover.outputStream().use { out -> inp.copyTo(out) }
                                }
                            }
                        }
                        if (targetCover.exists() && targetCover.length() > 0) targetCover else null
                    }.getOrNull()
                }
            } else null

            onProgress(1f)
            cbzFile to coverFile
        }
    }
}
