package com.duofold.reader.engine

import com.duofold.reader.model.TocEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.File
import java.util.zip.ZipFile

object EpubEngine {

    private data class ChapterContent(
        val title: String,
        val paragraphs: List<StyledParagraph>
    )

    private data class ParsedEpub(
        val title: String,
        val author: String,
        val description: String,
        val language: String,
        val coverEntryPath: String?,
        val chapters: List<ChapterContent>
    )

    suspend fun extractMetadata(file: File, coversDir: File): BookMetadataResult =
        withContext(Dispatchers.IO) {
            runCatching {
                ZipFile(file).use { zip ->
                    val parsed = parseEpubStructure(zip, file.nameWithoutExtension, loadChapters = false)
                    var coverOut: File? = null
                    if (parsed.coverEntryPath != null) {
                        val entry = zip.getEntry(parsed.coverEntryPath)
                        if (entry != null) {
                            coversDir.mkdirs()
                            val ext = parsed.coverEntryPath.substringAfterLast('.', "jpg")
                            val target = File(coversDir, "${file.nameWithoutExtension.hashCode()}_cover.$ext")
                            zip.getInputStream(entry).use { input ->
                                target.outputStream().use { output -> input.copyTo(output) }
                            }
                            coverOut = target
                        }
                    }
                    BookMetadataResult(
                        title = parsed.title,
                        author = parsed.author,
                        description = parsed.description,
                        language = parsed.language,
                        coverFile = coverOut,
                        totalPages = 1
                    )
                }
            }.getOrElse {
                BookMetadataResult(
                    title = file.nameWithoutExtension,
                    author = "Unknown Author",
                    totalPages = 1
                )
            }
        }

    suspend fun open(file: File, charsPerPage: Int = 1350): ReaderDocument =
        withContext(Dispatchers.IO) {
            val zip = ZipFile(file)
            val parsed = parseEpubStructure(zip, file.nameWithoutExtension, loadChapters = true)
            EpubReaderDocument(zip, parsed.chapters, charsPerPage)
        }

    private fun parseEpubStructure(
        zip: ZipFile,
        fallbackTitle: String,
        loadChapters: Boolean
    ): ParsedEpub {
        val containerEntry = zip.getEntry("META-INF/container.xml")
        val opfPath = if (containerEntry != null) {
            val containerXml = zip.getInputStream(containerEntry).bufferedReader().readText()
            val doc = Jsoup.parse(containerXml, "", Parser.xmlParser())
            doc.selectFirst("rootfile")?.attr("full-path")
        } else null

        val resolvedOpfPath = opfPath ?: zip.entries().asSequence()
            .firstOrNull { it.name.endsWith(".opf", ignoreCase = true) }?.name

        if (resolvedOpfPath == null) {
            return ParsedEpub(fallbackTitle, "Unknown Author", "", "en", null, emptyList())
        }

        val opfDir = resolvedOpfPath.substringBeforeLast('/', "")
        fun resolveRelative(href: String): String {
            val clean = href.substringBefore('#')
            return if (opfDir.isEmpty()) clean else "$opfDir/$clean"
        }

        val opfXml = zip.getInputStream(zip.getEntry(resolvedOpfPath)).bufferedReader().readText()
        val opfDoc: Document = Jsoup.parse(opfXml, "", Parser.xmlParser())

        val title = opfDoc.selectFirst("metadata > dc|title, metadata > title")?.text()?.trim()
            ?.takeIf { it.isNotEmpty() } ?: fallbackTitle
        val author = opfDoc.selectFirst("metadata > dc|creator, metadata > creator")?.text()?.trim()
            ?.takeIf { it.isNotEmpty() } ?: "Unknown Author"
        val description = opfDoc.selectFirst("metadata > dc|description, metadata > description")?.text()?.trim() ?: ""
        val language = opfDoc.selectFirst("metadata > dc|language, metadata > language")?.text()?.trim() ?: "en"

        val manifestById = mutableMapOf<String, Pair<String, String>>() // id -> (href, mediaType)
        var coverId: String? = null
        var coverHrefFromProps: String? = null

        opfDoc.select("metadata > meta[name=cover]").firstOrNull()?.let {
            coverId = it.attr("content")
        }

        for (item in opfDoc.select("manifest > item")) {
            val id = item.attr("id")
            val href = item.attr("href")
            val mediaType = item.attr("media-type")
            val properties = item.attr("properties")
            manifestById[id] = href to mediaType
            if (properties.contains("cover-image")) {
                coverHrefFromProps = href
            }
        }

        val coverHref = coverHrefFromProps
            ?: coverId?.let { manifestById[it]?.first }
            ?: manifestById.values.firstOrNull { (href, mt) ->
                mt.startsWith("image/") && href.contains("cover", ignoreCase = true)
            }?.first
            ?: manifestById.values.firstOrNull { (_, mt) -> mt.startsWith("image/") }?.first

        val coverEntryPath = coverHref?.let { resolveRelative(it) }

        val chapters = if (loadChapters) {
            val spineItems = opfDoc.select("spine > itemref").mapNotNull { itemref ->
                val idref = itemref.attr("idref")
                manifestById[idref]?.first?.let { resolveRelative(it) }
            }

            spineItems.mapIndexedNotNull { idx, entryPath ->
                val entry = zip.getEntry(entryPath) ?: return@mapIndexedNotNull null
                val html = zip.getInputStream(entry).bufferedReader().readText()
                val doc = Jsoup.parse(html)
                val chapterTitle = doc.selectFirst("h1, h2, title")?.text()?.trim()
                    ?.takeIf { it.isNotEmpty() } ?: "Chapter ${idx + 1}"

                val paragraphs = extractParagraphs(doc.body())
                if (paragraphs.isEmpty()) null else ChapterContent(chapterTitle, paragraphs)
            }
        } else {
            emptyList()
        }

        return ParsedEpub(
            title = title,
            author = author,
            description = description,
            language = language,
            coverEntryPath = coverEntryPath,
            chapters = chapters
        )
    }

    private fun extractParagraphs(body: Element?): List<StyledParagraph> {
        if (body == null) return emptyList()
        val result = mutableListOf<StyledParagraph>()
        val elements = body.select("h1, h2, h3, h4, p, blockquote, li")
        val seen = HashSet<Element>()
        for (el in elements) {
            if (seen.contains(el)) continue
            // Avoid duplicating nested p inside blockquote
            if (el.tagName() == "p" && el.parents().any { it.tagName() == "blockquote" }) continue
            seen.add(el)
            val text = el.text().trim()
            if (text.isEmpty()) continue
            val style = when (el.tagName().lowercase()) {
                "h1" -> ParagraphStyle.CHAPTER_TITLE
                "h2", "h3", "h4" -> ParagraphStyle.HEADING
                "blockquote" -> ParagraphStyle.QUOTE
                else -> ParagraphStyle.BODY
            }
            result.add(StyledParagraph(text = text, style = style))
        }
        if (result.isEmpty()) {
            val fallback = body.text().trim()
            if (fallback.isNotEmpty()) {
                result.add(StyledParagraph(fallback, ParagraphStyle.BODY))
            }
        }
        return result
    }

    private class EpubReaderDocument(
        private val zip: ZipFile,
        private val chapters: List<ChapterContent>,
        initialCharsPerPage: Int
    ) : ReaderDocument {

        private var pages: List<RenderedPage.TextPage> = emptyList()
        private var toc: List<TocEntry> = emptyList()

        init {
            paginate(initialCharsPerPage)
        }

        override val pageCount: Int
            get() = pages.size.coerceAtLeast(1)

        override val tableOfContents: List<TocEntry>
            get() = toc

        override suspend fun loadPage(index: Int): RenderedPage {
            return pages.getOrElse(index) {
                RenderedPage.EmptyPage(index)
            }
        }

        override fun repaginate(charsPerPage: Int) {
            paginate(charsPerPage)
        }

        private fun paginate(charsPerPage: Int) {
            val targetChars = charsPerPage.coerceIn(500, 2600)
            val builtPages = mutableListOf<RenderedPage.TextPage>()
            val builtToc = mutableListOf<TocEntry>()

            for (chapter in chapters) {
                val chapterStartPage = builtPages.size
                builtToc.add(TocEntry(title = chapter.title, pageIndex = chapterStartPage))

                val currentParagraphs = mutableListOf<StyledParagraph>()
                var currentChars = 0

                fun flushPage() {
                    if (currentParagraphs.isNotEmpty()) {
                        builtPages.add(
                            RenderedPage.TextPage(
                                pageIndex = builtPages.size,
                                chapterTitle = chapter.title,
                                paragraphs = currentParagraphs.toList()
                            )
                        )
                        currentParagraphs.clear()
                        currentChars = 0
                    }
                }

                for (para in chapter.paragraphs) {
                    val weight = when (para.style) {
                        ParagraphStyle.CHAPTER_TITLE -> para.text.length + 180
                        ParagraphStyle.HEADING -> para.text.length + 100
                        else -> para.text.length + 40
                    }

                    if (para.text.length > targetChars) {
                        // Split very long paragraph at sentence/word boundaries
                        var remaining = para.text
                        while (remaining.isNotEmpty()) {
                            val spaceLeft = (targetChars - currentChars).coerceAtLeast(240)
                            if (remaining.length <= spaceLeft) {
                                currentParagraphs.add(para.copy(text = remaining))
                                currentChars += remaining.length + 40
                                remaining = ""
                            } else {
                                var splitAt = remaining.lastIndexOf(' ', spaceLeft)
                                if (splitAt <= 0) splitAt = spaceLeft.coerceAtMost(remaining.length)
                                val chunk = remaining.substring(0, splitAt).trim()
                                if (chunk.isNotEmpty()) {
                                    currentParagraphs.add(para.copy(text = chunk))
                                }
                                flushPage()
                                remaining = remaining.substring(splitAt).trimStart()
                            }
                        }
                    } else {
                        if (currentChars + weight > targetChars && currentParagraphs.isNotEmpty()) {
                            flushPage()
                        }
                        currentParagraphs.add(para)
                        currentChars += weight
                    }
                }
                flushPage()
            }

            if (builtPages.isEmpty()) {
                builtPages.add(
                    RenderedPage.TextPage(
                        pageIndex = 0,
                        chapterTitle = "Empty Book",
                        paragraphs = listOf(StyledParagraph("No readable text content found in this EPUB."))
                    )
                )
            }

            pages = builtPages
            toc = builtToc
        }

        override fun close() {
            runCatching { zip.close() }
        }
    }
}
