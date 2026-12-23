package com.duofold.reader.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duofold.reader.BuildConfig
import com.duofold.reader.model.PageTurnStyle
import com.duofold.reader.model.ReaderFontFamily
import com.duofold.reader.model.ReaderPreferences
import com.duofold.reader.model.ReaderTheme
import com.duofold.reader.model.ReadingDirection
import com.duofold.reader.util.AppUpdateManager

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderSettingsSheet(
    preferences: ReaderPreferences,
    onUpdatePreferences: ((ReaderPreferences) -> ReaderPreferences) -> Unit,
    onReplayTutorial: (() -> Unit)? = null,
    activeReadingDirection: ReadingDirection? = null,
    onChangeReadingDirection: ((ReadingDirection) -> Unit)? = null,
    isCheckingUpdate: Boolean = false,
    updateStatusText: String? = null,
    onCheckForUpdates: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Reader & Foldable Settings", style = MaterialTheme.typography.titleLarge)

            // Per-book Reading Direction (shown when a book/comic/manga is open)
            if (activeReadingDirection != null && onChangeReadingDirection != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Reading Direction (This Book)", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReadingDirection.entries.forEach { dir ->
                            FilterChip(
                                selected = activeReadingDirection == dir,
                                onClick = { onChangeReadingDirection(dir) },
                                label = { Text(dir.displayName) }
                            )
                        }
                    }
                }
                HorizontalDivider()
            }

            // Outer Cover Display Auto-Show
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Auto-Show Cover on Outer Display", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Automatically project the book cover onto the outer screen when opening a book unfolded.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = preferences.autoShowCoverOnOuterDisplay,
                    onCheckedChange = { checked ->
                        onUpdatePreferences { it.copy(autoShowCoverOnOuterDisplay = checked) }
                    }
                )
            }

            // Two-page spread toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Two-Page Book Spread", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Show side-by-side pages across the hinge when unfolded.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = preferences.twoPageSpreadWhenUnfolded,
                    onCheckedChange = { checked ->
                        onUpdatePreferences { it.copy(twoPageSpreadWhenUnfolded = checked) }
                    }
                )
            }

            HorizontalDivider()

            // Theme circles
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Page Theme", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ReaderTheme.entries.forEach { themeOption ->
                        val selected = preferences.theme == themeOption
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable {
                                onUpdatePreferences { it.copy(theme = themeOption) }
                            }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(themeOption.pageSurface)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray,
                                        shape = CircleShape
                                    )
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(themeOption.displayName, fontSize = 11.sp)
                        }
                    }
                }
            }

            // Font size
            Column {
                Text("Font Size: ${preferences.fontSizeSp.toInt()} sp", style = MaterialTheme.typography.titleMedium)
                Slider(
                    value = preferences.fontSizeSp,
                    onValueChange = { v -> onUpdatePreferences { it.copy(fontSizeSp = v) } },
                    valueRange = 13f..26f
                )
            }

            // Font family
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Typeface", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReaderFontFamily.entries.forEach { ff ->
                        FilterChip(
                            selected = preferences.fontFamily == ff,
                            onClick = { onUpdatePreferences { it.copy(fontFamily = ff) } },
                            label = { Text(ff.displayName) }
                        )
                    }
                }
            }

            // Page turn animation style
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Page Turn Animation", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageTurnStyle.entries.forEach { style ->
                        FilterChip(
                            selected = preferences.pageTurnStyle == style,
                            onClick = { onUpdatePreferences { it.copy(pageTurnStyle = style) } },
                            label = { Text(style.displayName) }
                        )
                    }
                }
            }

            if (onReplayTutorial != null) {
                OutlinedButton(
                    onClick = {
                        onReplayTutorial()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Show Reader Controls Guide Next Open")
                }
            }

            HorizontalDivider()

            // App Updates Section (SiteVault-inspired GitHub Releases updater)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("App Updates", style = MaterialTheme.typography.titleLarge)
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        val betaSuffix = if (AppUpdateManager.isCurrentBuildPreRelease()) " • Beta" else ""
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}$betaSuffix",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Text(
                    text = "DuoFold Reader v${BuildConfig.VERSION_NAME} • Updates via GitHub Releases",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Auto-Check for Updates", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Automatically check GitHub Releases on launch.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = preferences.autoCheckUpdates,
                        onCheckedChange = { checked ->
                            onUpdatePreferences { it.copy(autoCheckUpdates = checked) }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Include Beta Versions", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Opt in to pre-release and beta builds.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = preferences.includeBetaUpdates,
                        onCheckedChange = { checked ->
                            onUpdatePreferences { it.copy(includeBetaUpdates = checked) }
                        }
                    )
                }

                if (onCheckForUpdates != null) {
                    Button(
                        onClick = onCheckForUpdates,
                        enabled = !isCheckingUpdate,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isCheckingUpdate) "Checking..." else "Check for Updates")
                    }
                }

                if (isCheckingUpdate) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }

                if (!updateStatusText.isNullOrBlank()) {
                    Text(
                        text = updateStatusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
