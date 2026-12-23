package com.duofold.reader.opds

import android.content.Context
import com.duofold.reader.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.File
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit

@Serializable
data class OpdsCatalogConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val baseUrl: String,
    val username: String = "",
    val password: String = "",
    val defaultRtl: Boolean = false
)

data class OpdsEntry(
    val id: String,
    val title: String,
    val author: String,
    val summary: String,
    val coverUrl: String?,
    val navigationUrl: String?,
    val acquisitionUrl: String?,
    val acquisitionFormat: String?
) {
    val isNavigable: Boolean
        get() = !navigationUrl.isNullOrBlank() && acquisitionUrl.isNullOrBlank()

    val hasAcquisition: Boolean
        get() = !acquisitionUrl.isNullOrBlank()
}

data class OpdsFeedPage(
    val title: String,
    val feedUrl: String,
    val entries: List<OpdsEntry>,
    val nextUrl: String? = null,
    val searchTemplateUrl: String? = null
)

/**
 * Custom OPDS 1.x Atom client supporting Komga, Kavita, Suwayomi-Server (Mihon/Foldchiyomi bridge),
 * Calibre-Web, and any standard OPDS catalog with optional HTTP Basic Auth.
 */
class OpdsRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("duofold_opds_catalogs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val userAgent = "DuoFoldReader/${BuildConfig.VERSION_NAME}"

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun loadCatalogs(): List<OpdsCatalogConfig> {
        val raw = prefs.getString("catalogs_json", null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<OpdsCatalogConfig>>(raw)
        }.getOrDefault(emptyList())
    }

    fun saveCatalogs(list: List<OpdsCatalogConfig>) {
        prefs.edit().putString("catalogs_json", json.encodeToString(list)).apply()
    }

    fun addCatalog(config: OpdsCatalogConfig): List<OpdsCatalogConfig> {
        val normalized = config.copy(baseUrl = config.baseUrl.trim())
        val updated = loadCatalogs() + normalized
        saveCatalogs(updated)
        return updated
    }

    fun removeCatalog(id: String): List<OpdsCatalogConfig> {
        val updated = loadCatalogs().filterNot { it.id == id }
        saveCatalogs(updated)
        return updated
    }

    suspend fun fetchFeed(
        url: String,
        username: String = "",
        password: String = ""
    ): Result<OpdsFeedPage> = withContext(Dispatchers.IO) {
        runCatching {
            val reqBuilder = Request.Builder()
                .url(url.trim())
                .header("User-Agent", userAgent)
                .header("Accept", "application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.8")

            if (username.isNotBlank()) {
                reqBuilder.header("Authorization", Credentials.basic(username, password))
            }

            http.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 401) {
                    throw IllegalStateException("Authentication failed (HTTP 401). Check username and password.")
                }
                if (!resp.isSuccessful) {
                    throw IllegalStateException("OPDS server returned HTTP ${resp.code}")
                }

                val xml = resp.body?.string().orEmpty()
                val doc = Jsoup.parse(xml, "", Parser.xmlParser())
                val feedTitle = doc.selectFirst("feed > title")?.text()?.trim().orEmpty().ifBlank { "OPDS Catalog" }

                val baseUri = runCatching { URI(url.trim()) }.getOrNull()
                fun resolveUrl(href: String?): String? {
                    if (href.isNullOrBlank()) return null
                    return runCatching {
                        if (baseUri != null) baseUri.resolve(href.trim()).toString() else href.trim()
                    }.getOrDefault(href.trim())
                }

                val nextUrl = doc.selectFirst("feed > link[rel=next]")?.attr("href")?.let(::resolveUrl)
                val searchTemplateUrl = doc.select("feed > link[rel=search]")
                    .firstOrNull { link ->
                        val href = link.attr("href")
                        href.contains("{searchTerms}")
                    }?.attr("href")?.let(::resolveUrl)

                val entries = doc.select("feed > entry").mapNotNull { entry ->
                    val title = entry.selectFirst("title")?.text()?.trim().orEmpty()
                    if (title.isBlank()) return@mapNotNull null

                    val id = entry.selectFirst("id")?.text()?.trim().orEmpty()
                        .ifBlank { "${url}_${title.hashCode()}" }
                    val author = entry.select("author > name").joinToString(", ") { it.text().trim() }
                    val summary = entry.selectFirst("summary, content")?.text()?.trim().orEmpty()

                    val links = entry.select("link")

                    val coverHref = links.firstOrNull { link ->
                        val rel = link.attr("rel").lowercase()
                        val type = link.attr("type").lowercase()
                        rel.contains("image") || rel.contains("thumbnail") || type.startsWith("image/")
                    }?.attr("href")

                    // Prefer readable formats (CBZ, CBR, EPUB, PDF)
                    val acquisitionCandidates = links.filter { link ->
                        val rel = link.attr("rel").lowercase()
                        val type = link.attr("type").lowercase()
                        rel.startsWith("http://opds-spec.org/acquisition") ||
                            type.contains("epub") ||
                            type.contains("cbz") ||
                            type.contains("cbr") ||
                            type.contains("comicbook") ||
                            type.contains("application/pdf")
                    }

                    val chosenAcq = acquisitionCandidates.firstOrNull { it.attr("type").contains("cbz", true) || it.attr("type").contains("comicbook+zip", true) || it.attr("href").endsWith(".cbz", true) }
                        ?: acquisitionCandidates.firstOrNull { it.attr("type").contains("epub", true) || it.attr("href").endsWith(".epub", true) }
                        ?: acquisitionCandidates.firstOrNull { it.attr("type").contains("cbr", true) || it.attr("type").contains("comicbook-rar", true) || it.attr("href").endsWith(".cbr", true) }
                        ?: acquisitionCandidates.firstOrNull { it.attr("type").contains("pdf", true) || it.attr("href").endsWith(".pdf", true) }
                        ?: acquisitionCandidates.firstOrNull()

                    val acqHref = chosenAcq?.attr("href")
                    val acqFormat = chosenAcq?.let { inferFormat(it.attr("type"), it.attr("href")) }

                    val navHref = links.firstOrNull { link ->
                        val rel = link.attr("rel").lowercase()
                        val type = link.attr("type").lowercase()
                        !rel.contains("acquisition") && (type.contains("application/atom+xml") || rel == "subsection")
                    }?.attr("href")

                    OpdsEntry(
                        id = id,
                        title = title,
                        author = author,
                        summary = summary.take(240),
                        coverUrl = resolveUrl(coverHref),
                        navigationUrl = resolveUrl(navHref),
                        acquisitionUrl = resolveUrl(acqHref),
                        acquisitionFormat = acqFormat
                    )
                }

                OpdsFeedPage(
                    title = feedTitle,
                    feedUrl = url.trim(),
                    entries = entries,
                    nextUrl = nextUrl,
                    searchTemplateUrl = searchTemplateUrl
                )
            }
        }
    }

    suspend fun downloadAcquisition(
        entry: OpdsEntry,
        config: OpdsCatalogConfig,
        destinationDir: File,
        onProgress: (Float) -> Unit = {}
    ): Result<Pair<File, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = entry.acquisitionUrl ?: throw IllegalStateException("No downloadable file URL for this item.")
            val ext = (entry.acquisitionFormat ?: "cbz").lowercase()
            val safeName = entry.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48)
            val targetFile = File(destinationDir, "opds_${safeName}_${entry.id.hashCode()}.$ext")
            destinationDir.mkdirs()

            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
            if (config.username.isNotBlank()) {
                reqBuilder.header("Authorization", Credentials.basic(config.username, config.password))
            }

            http.newCall(reqBuilder.build()).execute().use { resp ->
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

    private fun inferFormat(mimeType: String, href: String): String {
        val m = mimeType.lowercase()
        val h = href.lowercase().substringBefore('?')
        return when {
            m.contains("comicbook+zip") || m.contains("cbz") || h.endsWith(".cbz") -> "cbz"
            m.contains("comicbook-rar") || m.contains("cbr") || h.endsWith(".cbr") -> "cbr"
            m.contains("epub") || h.endsWith(".epub") -> "epub"
            m.contains("pdf") || h.endsWith(".pdf") -> "pdf"
            else -> "cbz"
        }
    }
}
