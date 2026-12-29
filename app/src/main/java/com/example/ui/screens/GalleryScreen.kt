package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ClipTrigger
import com.example.data.StorageStats
import com.example.data.VideoClip
import com.example.ui.components.InfoChip
import com.example.ui.components.StorageHealthCard
import com.example.ui.theme.AmberWatch
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SentinelRed
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.theme.SlateElevated
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary
import java.io.File

/**
 * Offline-first local MP4 Clip Gallery fully localized in Arabic (RTL).
 */
@Composable
fun GalleryScreen(
    clips: List<VideoClip>,
    storageStats: StorageStats,
    onLoadThumbnail: suspend (File) -> Bitmap?,
    onPlayClip: (VideoClip) -> Unit,
    onShareClip: (VideoClip) -> Unit,
    onDeleteClip: (VideoClip) -> Unit,
    onRefresh: () -> Unit,
    onRunLoopCleanup: () -> Unit,
    onExitGallery: () -> Unit
) {
    val context = LocalContext.current
    BackHandler { onExitGallery() }

    var selectedFilter by remember { mutableStateOf<ClipTrigger?>(null) }
    var clipPendingDelete by remember { mutableStateOf<VideoClip?>(null) }

    val filteredClips = remember(clips, selectedFilter) {
        if (selectedFilter == null) clips else clips.filter { it.trigger == selectedFilter }
    }

    LaunchedEffect(Unit) {
        onRefresh()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.gallery_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.gallery_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("gallery_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.gallery_refresh_desc),
                            tint = SignalEmerald
                        )
                    }
                }
            }

            item {
                StorageHealthCard(
                    stats = storageStats,
                    trailingAction = {
                        TextButton(
                            onClick = onRunLoopCleanup,
                            modifier = Modifier.testTag("gallery_cleanup_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CleaningServices,
                                contentDescription = null,
                                tint = SignalEmerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.gallery_cleanup_action),
                                color = SignalEmerald
                            )
                        }
                    }
                )
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedFilter == null,
                            onClick = { selectedFilter = null },
                            label = { Text(stringResource(R.string.gallery_filter_all, clips.size)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SignalEmeraldContainer,
                                selectedLabelColor = SignalEmerald
                            ),
                            modifier = Modifier.testTag("filter_all")
                        )
                    }
                    items(ClipTrigger.entries) { trigger ->
                        val count = clips.count { it.trigger == trigger }
                        FilterChip(
                            selected = selectedFilter == trigger,
                            onClick = { selectedFilter = trigger },
                            label = {
                                Text(
                                    stringResource(
                                        R.string.gallery_filter_count,
                                        stringResource(trigger.labelRes),
                                        count
                                    )
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SignalEmeraldContainer,
                                selectedLabelColor = SignalEmerald
                            ),
                            modifier = Modifier.testTag("filter_${trigger.name.lowercase()}")
                        )
                    }
                }
            }

            if (filteredClips.isEmpty()) {
                item {
                    EmptyGalleryCard(hasAnyClips = clips.isNotEmpty())
                }
            } else {
                items(items = filteredClips, key = { it.file.absolutePath }) { clip ->
                    ClipListCard(
                        clip = clip,
                        onLoadThumbnail = onLoadThumbnail,
                        onPlay = { onPlayClip(clip) },
                        onShare = { onShareClip(clip) },
                        onDelete = { clipPendingDelete = clip }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }

    clipPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { clipPendingDelete = null },
            containerColor = SlateSurface,
            title = { Text(stringResource(R.string.dialog_delete_title)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.dialog_delete_message,
                        target.name,
                        target.formattedSize(context)
                    ),
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteClip(target)
                        clipPendingDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_clip")
                ) {
                    Text(stringResource(R.string.action_delete), color = SentinelRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { clipPendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel), color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ClipListCard(
    clip: VideoClip,
    onLoadThumbnail: suspend (File) -> Bitmap?,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var thumbnail by remember(clip.file.absolutePath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(clip.file.absolutePath) {
        thumbnail = onLoadThumbnail(clip.file)
    }

    val badgeColor = when (clip.trigger) {
        ClipTrigger.MOTION -> AmberWatch
        ClipTrigger.MANUAL -> SentinelRed
        ClipTrigger.CONTINUOUS -> SignalEmerald
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .clickable { onPlay() }
            .testTag("clip_item_card"),
        shape = RoundedCornerShape(18.dp),
        color = SlateSurface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(106.dp)
                    .height(74.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateElevated),
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumbnail
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = stringResource(R.string.gallery_thumb_desc, clip.formattedDate),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.gallery_play_desc),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Text(
                    text = clip.formattedDuration,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                InfoChip(
                    label = stringResource(clip.trigger.labelRes),
                    accentColor = badgeColor
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = clip.formattedDate,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = clip.formattedSize(context),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onShare,
                    modifier = Modifier.testTag("share_clip_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.gallery_share_desc),
                        tint = SignalEmerald,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_clip_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.gallery_delete_desc),
                        tint = SentinelRed,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyGalleryCard(hasAnyClips: Boolean) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_gallery)
    } else null

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderSubtle, RoundedCornerShape(22.dp)),
        shape = RoundedCornerShape(22.dp),
        color = SlateSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AsyncImage(
                model = R.drawable.img_empty_gallery,
                contentDescription = stringResource(R.string.gallery_empty_image_desc),
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(16.dp))
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(
                    if (hasAnyClips) R.string.gallery_empty_filtered_title else R.string.gallery_empty_title
                ),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(
                    if (hasAnyClips) R.string.gallery_empty_filtered_desc else R.string.gallery_empty_desc
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
    }
}
