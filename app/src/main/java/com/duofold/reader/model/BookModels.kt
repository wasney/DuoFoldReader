package com.duofold.reader.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntRect
import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

enum class BookFormat(val extension: String, val displayName: String) {
    EPUB("epub", "EPUB"),
    CBZ("cbz", "CBZ Comic"),
    CBR("cbr", "CBR Comic"),
    PDF("pdf", "PDF");

    val isComicOrFixed: Boolean
        get() = this == CBZ || this == CBR || this == PDF

    companion object {
        fun fromFileName(name: String): BookFormat? {
            val lower = name.lowercase()
            return when {
                lower.endsWith(".epub") -> EPUB
                lower.endsWith(".cbz") -> CBZ
                lower.endsWith(".cbr") -> CBR
                lower.endsWith(".pdf") -> PDF
                else -> null
            }
        }
    }
}

enum class BookSource(val label: String) {
    LOCAL("On Device"),
    GOOGLE_DRIVE("Google Drive"),
    GUTENDEX("Project Gutenberg"),
    STANDARD_EBOOKS("Standard Ebooks"),
    INTERNET_ARCHIVE("Internet Archive"),
    MANGADEX("MangaDex"),
    OPDS("OPDS Catalog")
}

enum class ReadingDirection(val displayName: String, val shortLabel: String) {
    LEFT_TO_RIGHT("Left to Right (Books & Comics)", "LTR"),
    RIGHT_TO_LEFT("Right to Left (Manga)", "RTL")
}

@Entity(tableName = "library_books")
data class LibraryBook(
    @PrimaryKey val id: String,
    val title: String,
    val author: String,
    val format: BookFormat,
    val source: BookSource,
    val localPath: String,
    val coverPath: String? = null,
    val remoteId: String? = null,
    val description: String = "",
    val language: String = "en",
    val totalPages: Int = 1,
    val currentPage: Int = 0,
    val lastOpenedAt: Long = System.currentTimeMillis(),
    val addedAt: Long = System.currentTimeMillis(),
    val readingDirection: ReadingDirection = ReadingDirection.LEFT_TO_RIGHT
) {
    val progressFraction: Float
        get() = if (totalPages <= 1) 0f else (currentPage.toFloat() / (totalPages - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
}

enum class ReaderTheme(
    val displayName: String,
    val background: Color,
    val pageSurface: Color,
    val textColor: Color,
    val secondaryText: Color,
    val spineColor: Color,
    val isDark: Boolean
) {
    WARM_PAPER(
        displayName = "Warm Paper",
        background = Color(0xFFE7DFD3),
        pageSurface = Color(0xFFFBF7F0),
        textColor = Color(0xFF231F1C),
        secondaryText = Color(0xFF6E655D),
        spineColor = Color(0xFFD6C9B8),
        isDark = false
    ),
    DAYLIGHT(
        displayName = "Daylight",
        background = Color(0xFFEAECEF),
        pageSurface = Color(0xFFFFFFFF),
        textColor = Color(0xFF16181A),
        secondaryText = Color(0xFF5D646B),
        spineColor = Color(0xFFD5D9DF),
        isDark = false
    ),
    SEPIA(
        displayName = "Sepia",
        background = Color(0xFFDCCCB2),
        pageSurface = Color(0xFFF2E5CE),
        textColor = Color(0xFF3A2B1D),
        secondaryText = Color(0xFF7B634B),
        spineColor = Color(0xFFC5B191),
        isDark = false
    ),
    FOREST_SAGE(
        displayName = "Sage",
        background = Color(0xFF1B241E),
        pageSurface = Color(0xFF232F27),
        textColor = Color(0xFFDCE7DF),
        secondaryText = Color(0xFF8EA194),
        spineColor = Color(0xFF131A15),
        isDark = true
    ),
    MIDNIGHT_OLED(
        displayName = "Midnight",
        background = Color(0xFF000000),
        pageSurface = Color(0xFF111214),
        textColor = Color(0xFFE5E5EA),
        secondaryText = Color(0xFF8E8E93),
        spineColor = Color(0xFF050506),
        isDark = true
    )
}

enum class ReaderFontFamily(val displayName: String) {
    SERIF("Literata Serif"),
    SANS("Clean Sans"),
    MONO("Typewriter")
}

enum class PageTurnStyle(val displayName: String) {
    CURL_3D("3D Book Curl"),
    SLIDE("Smooth Slide")
}

data class ReaderPreferences(
    val theme: ReaderTheme = ReaderTheme.WARM_PAPER,
    val fontSizeSp: Float = 18f,
    val lineHeightMultiplier: Float = 1.5f,
    val fontFamily: ReaderFontFamily = ReaderFontFamily.SERIF,
    val twoPageSpreadWhenUnfolded: Boolean = true,
    val pageTurnStyle: PageTurnStyle = PageTurnStyle.CURL_3D,
    val autoShowCoverOnOuterDisplay: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val includeBetaUpdates: Boolean = false
)

data class FoldPostureState(
    val isUnfolded: Boolean = false,
    val isHalfOpened: Boolean = false,
    val isVerticalHinge: Boolean = true,
    val hingeBounds: IntRect = IntRect.Zero,
    val hasRearDisplaySupport: Boolean = false,
    val isOuterCoverActive: Boolean = false,
    val outerCoverStatusMessage: String = "Ready for cover display"
)

data class TocEntry(
    val title: String,
    val pageIndex: Int,
    val level: Int = 0
)

@Serializable
data class OnlineBookItem(
    val id: String,
    val title: String,
    val author: String,
    val source: String,
    val format: String,
    val downloadUrl: String,
    val coverUrl: String? = null,
    val description: String = "",
    val subjects: List<String> = emptyList(),
    val language: String = "en"
)
