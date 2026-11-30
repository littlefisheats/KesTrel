package com.example.ui.components

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.DetectedStream
import com.example.data.model.Formatters
import com.example.data.model.StreamFormat
import com.example.ui.theme.AmberGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.StreamBlue

/**
 * Modal bottom sheet that triggers when a video source is detected (or opened via the Download FAB),
 * allowing users to filter by format (MP4 / HLS / WEBM / AUDIO), select between available resolutions
 * (4K / 2K / 1080P / 720P / 480P / 360P), optionally rename or preview, and start downloading.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamPickerSheet(
    streams: List<DetectedStream>,
    onDismiss: () -> Unit,
    onDownload: (DetectedStream, String) -> Unit,
    onPreview: (DetectedStream) -> Unit,
    onRescan: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboardManager = LocalClipboardManager.current

    // Available formats for filter pills when multiple formats are detected
    val availableFormats = remember(streams) {
        streams.map { it.format }.distinct()
    }
    var selectedFormatFilter by remember { mutableStateOf<StreamFormat?>(null) }

    // Reset format filter if the selected format disappears after a rescan
    LaunchedEffect(availableFormats) {
        if (selectedFormatFilter != null && selectedFormatFilter !in availableFormats) {
            selectedFormatFilter = null
        }
    }

    val filteredStreams = remember(streams, selectedFormatFilter) {
        val base = if (selectedFormatFilter == null) {
            streams
        } else {
            streams.filter { it.format == selectedFormatFilter }
        }
        base.sortedWith(
            compareBy<DetectedStream> { it.isDrmProtected }
                .thenByDescending { resolutionOrderScore(it) }
                .thenByDescending { it.bitrateBps }
                .thenByDescending { it.fileSizeBytes }
        )
    }

    val bestDownloadableId = remember(filteredStreams) {
        filteredStreams.firstOrNull { !it.isDrmProtected }?.id
    }

    var selectedStreamId by remember { mutableStateOf<String?>(null) }
    var userHasPickedManually by remember { mutableStateOf(false) }

    // Keep user's explicit selection if still present; otherwise auto-pick best non-DRM resolution
    LaunchedEffect(filteredStreams) {
        val stillPresent = filteredStreams.any { it.id == selectedStreamId }
        if (!stillPresent || !userHasPickedManually) {
            selectedStreamId = bestDownloadableId ?: filteredStreams.firstOrNull()?.id
        }
    }

    val selectedStream = remember(filteredStreams, selectedStreamId) {
        filteredStreams.firstOrNull { it.id == selectedStreamId }
            ?: filteredStreams.firstOrNull { !it.isDrmProtected }
            ?: filteredStreams.firstOrNull()
    }

    var customTitle by remember { mutableStateOf(selectedStream?.title ?: "Captured Video") }
    var isEditingTitle by remember { mutableStateOf(false) }
    var copiedStreamId by remember(selectedStream?.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(selectedStream?.id) {
        val title = selectedStream?.title
        if (!title.isNullOrBlank() && !isEditingTitle) {
            customTitle = title
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("video_detection_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Peak-moment Header: Thumbnail + Live Detection Badge + Quick Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    VideoPreviewThumbnail(
                        thumbnailUrl = selectedStream?.thumbnailUrl,
                        durationSec = selectedStream?.durationSec ?: -1L
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (streams.isNotEmpty()) {
                                LiveDetectionDot()
                            }
                            Text(
                                text = if (streams.isEmpty()) "No Video Detected" else "Video Detected",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val hostSummary = remember(selectedStream?.url) {
                            selectedStream?.url?.let { u ->
                                runCatching { Uri.parse(u).host?.removePrefix("www.") }.getOrNull()
                            }.orEmpty()
                        }
                        val subtitle = when {
                            streams.isEmpty() -> "Tap Play on the video, then rescan"
                            hostSummary.isNotBlank() -> "${streams.size} option${if (streams.size > 1) "s" else ""} • $hostSummary"
                            else -> "${streams.size} quality option${if (streams.size > 1) "s" else ""} ready"
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (streams.isNotEmpty()) {
                        IconButton(
                            onClick = onRescan,
                            modifier = Modifier.testTag("stream_picker_header_rescan_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Rescan page for more qualities",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (selectedStream != null) {
                        val isCopied = copiedStreamId == selectedStream.id
                        IconButton(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(selectedStream.url))
                                copiedStreamId = selectedStream.id
                            },
                            modifier = Modifier.testTag("stream_picker_copy_url_button")
                        ) {
                            Icon(
                                imageVector = if (isCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = "Copy stream URL",
                                tint = if (isCopied) ShieldEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (selectedStream != null && !selectedStream.isDrmProtected) {
                        OutlinedButton(
                            onClick = { onPreview(selectedStream) },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("stream_picker_preview_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Preview video",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Preview", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            if (streams.isEmpty()) {
                EmptyStreamStateCard(
                    onRescan = {
                        onRescan()
                        onDismiss()
                    }
                )
            } else {
                // Compact File Name Row (expands to text input only when user taps Edit)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isEditingTitle = !isEditingTitle }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("stream_filename_toggle"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Save as",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = customTitle.ifBlank { selectedStream?.title ?: "Captured Video" },
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = if (isEditingTitle) Icons.Rounded.Check else Icons.Rounded.Edit,
                                contentDescription = if (isEditingTitle) "Done editing title" else "Rename file",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        AnimatedVisibility(visible = isEditingTitle) {
                            OutlinedTextField(
                                value = customTitle,
                                onValueChange = { customTitle = it },
                                placeholder = { Text("Enter file name") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                                    .testTag("stream_filename_input")
                            )
                        }
                    }
                }

                // Format Filter Row (shown when multiple formats such as MP4 + HLS + AUDIO exist)
                if (availableFormats.size > 1) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item {
                            FilterChip(
                                selected = selectedFormatFilter == null,
                                onClick = { selectedFormatFilter = null },
                                label = { Text("All (${streams.size})") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StreamBlue.copy(alpha = 0.14f),
                                    selectedLabelColor = StreamBlue
                                ),
                                modifier = Modifier.testTag("format_filter_all")
                            )
                        }
                        items(availableFormats, key = { it.name }) { fmt ->
                            val count = streams.count { it.format == fmt }
                            FilterChip(
                                selected = selectedFormatFilter == fmt,
                                onClick = { selectedFormatFilter = fmt },
                                label = { Text("${fmt.label} ($count)") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StreamBlue.copy(alpha = 0.14f),
                                    selectedLabelColor = StreamBlue
                                ),
                                modifier = Modifier.testTag("format_filter_${fmt.name.lowercase()}")
                            )
                        }
                    }
                }

                // Resolution & Format Selector Section Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Choose Resolution & Format",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
                    )
                    if (selectedStream != null && !selectedStream.isDrmProtected) {
                        Text(
                            text = selectedStream.format.label,
                            fontFamily = JetBrainsMono,
                            style = MaterialTheme.typography.labelSmall,
                            color = StreamBlue
                        )
                    }
                }

                // 2-Column Resolution & Format Grid (4K / 2K / 1080P / 720P / 480P / 360P)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 276.dp)
                ) {
                    items(filteredStreams, key = { it.id }) { stream ->
                        val isSelected = selectedStream?.id == stream.id
                        val isBestQuality = stream.id == bestDownloadableId && filteredStreams.size > 1
                        QualityOptionCard(
                            stream = stream,
                            selected = isSelected,
                            isBestQuality = isBestQuality,
                            onClick = {
                                userHasPickedManually = true
                                selectedStreamId = stream.id
                                if (customTitle.isBlank() || customTitle == "Captured Video") {
                                    customTitle = stream.title
                                }
                            }
                        )
                    }
                }

                // Thumb-Zone Primary Download CTA
                val canDownload = selectedStream != null && !selectedStream.isDrmProtected
                Button(
                    onClick = {
                        if (selectedStream != null && !selectedStream.isDrmProtected) {
                            onDownload(selectedStream, customTitle.ifBlank { selectedStream.title })
                        }
                    },
                    enabled = canDownload,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SignalCrimson,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .testTag("stream_picker_download_button")
                ) {
                    Icon(
                        imageVector = if (selectedStream?.isDrmProtected == true) Icons.Rounded.Lock else Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            selectedStream == null -> "Select a resolution"
                            selectedStream.isDrmProtected -> "DRM Protected (Unavailable)"
                            selectedStream.fileSizeBytes > 0L ->
                                "Download ${selectedStream.qualityLabel} ${selectedStream.format.label} • ${Formatters.formatFileSize(selectedStream.fileSizeBytes)}"
                            else ->
                                "Download ${selectedStream.qualityLabel} (${selectedStream.format.label})"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoPreviewThumbnail(
    thumbnailUrl: String?,
    durationSec: Long
) {
    Box(
        modifier = Modifier
            .size(width = 64.dp, height = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        if (!thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = thumbnailUrl,
                contentDescription = "Video thumbnail",
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.HighQuality,
                contentDescription = "Detected video source",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
        }

        if (durationSec > 0L) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
            ) {
                Text(
                    text = Formatters.formatDuration(durationSec),
                    fontFamily = JetBrainsMono,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
private fun LiveDetectionDot() {
    val transition = rememberInfiniteTransition(label = "detect_pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_alpha"
    )
    Box(
        modifier = Modifier
            .size(8.dp)
            .alpha(alpha)
            .clip(CircleShape)
            .background(ShieldEmerald)
    )
}

@Composable
private fun EmptyStreamStateCard(onRescan: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Tap Play on the video in the browser so Kestrel can detect available resolutions and formats.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onRescan,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("stream_picker_rescan_button")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Rescan Current Page")
            }
        }
    }
}

@Composable
private fun QualityOptionCard(
    stream: DetectedStream,
    selected: Boolean,
    isBestQuality: Boolean,
    onClick: () -> Unit
) {
    val targetBorder = when {
        stream.isDrmProtected -> MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)
        selected -> StreamBlue
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    }
    val targetBg = when {
        selected -> StreamBlue.copy(alpha = 0.09f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }
    val borderColor by animateColorAsState(targetBorder, label = "card_border")
    val bgColor by animateColorAsState(targetBg, label = "card_bg")

    val hostLabel = remember(stream.url) {
        runCatching { Uri.parse(stream.url).host?.removePrefix("www.") }.getOrNull().orEmpty()
    }
    val isHighDef = stream.qualityLabel.uppercase().let {
        it == "4K" || it == "2K" || it == "1080P" || it == "720P"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 84.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(14.dp)
            .testTag("quality_option_${stream.qualityLabel.lowercase()}")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stream.qualityLabel,
                        fontFamily = JetBrainsMono,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        color = if (isHighDef) {
                            AmberGold.copy(alpha = 0.18f)
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                        },
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (stream.audioUrl != null) "${stream.format.label}+A" else stream.format.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isHighDef) AmberGold else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                if (stream.isDrmProtected) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "DRM protected",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                } else if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected quality",
                        tint = StreamBlue,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    )
                }
            }

            val metaParts = buildList {
                if (stream.fileSizeBytes > 0L) add(Formatters.formatFileSize(stream.fileSizeBytes))
                if (stream.resolution.isNotBlank()) add(stream.resolution)
                if (isBestQuality) add("Best")
            }
            Text(
                text = metaParts.joinToString(" • ").ifBlank {
                    if (stream.isDrmProtected) "Encrypted DRM" else "Ready to save"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (isBestQuality && metaParts.lastOrNull() == "Best") {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (hostLabel.isNotBlank()) {
                Text(
                    text = if (stream.audioUrl != null) "$hostLabel • Audio mux" else hostLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun resolutionOrderScore(stream: DetectedStream): Int {
    val height = stream.resolution.substringAfter('x', "").toIntOrNull() ?: 0
    if (height > 0) return height
    val label = stream.qualityLabel.uppercase()
    return when {
        label.contains("4K") || label.contains("2160") -> 2160
        label.contains("2K") || label.contains("1440") -> 1440
        label.contains("1080") -> 1080
        label.contains("720") -> 720
        label.contains("540") -> 540
        label.contains("480") -> 480
        label.contains("360") -> 360
        label.contains("240") -> 240
        label == "HD" -> 700
        label == "HLS" -> 600
        label == "FILE" -> 500
        label == "AUDIO" -> 100
        else -> 300
    }
}
