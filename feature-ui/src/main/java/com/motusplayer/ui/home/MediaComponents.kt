package com.motusplayer.ui.home

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.motusplayer.library.MediaItem
import com.motusplayer.ui.R
import com.motusplayer.ui.common.formatDateTime
import com.motusplayer.ui.common.formatDuration
import com.motusplayer.ui.common.formatSize
import com.motusplayer.ui.common.progressFraction
import com.motusplayer.ui.theme.PlayerColors

@Composable
fun VideoThumbnailBox(
    uri: String,
    contentDescription: String,
    durationMs: Long,
    resolutionLabel: String? = null,
    progress: Float = 0f,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(12.dp))
            .border(0.75.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .background(Color(0xFF14171C))
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(uri)
                .videoFrameMillis(2_000L)
                .crossfade(true)
                .build(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        if (!resolutionLabel.isNullOrBlank()) {
            Surface(
                color = PlayerColors.badgeBg,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
            ) {
                Text(
                    text = resolutionLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }

        if (durationMs > 0L) {
            Surface(
                color = PlayerColors.badgeBg,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
            ) {
                Text(
                    text = formatDuration(durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        if (progress > 0f) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.BottomCenter),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.White.copy(alpha = 0.28f),
                strokeCap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun VideoListRow(
    item: MediaItem,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fraction = if (item.lastPositionMs > 0L && !item.finished) {
        progressFraction(item.lastPositionMs, item.durationMs)
    } else 0f

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VideoThumbnailBox(
                uri = item.path,
                contentDescription = item.displayName,
                durationMs = item.durationMs,
                resolutionLabel = item.resolutionLabel,
                progress = fraction,
                modifier = Modifier.width(136.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                val folderLabel = item.folderPath.trimStart('/').substringAfterLast('/').ifBlank { "/" }
                Text(
                    text = "${formatSize(item.sizeBytes)} · $folderLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onMore) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.player_more),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun VideoGridCard(
    item: MediaItem,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fraction = if (item.lastPositionMs > 0L && !item.finished) {
        progressFraction(item.lastPositionMs, item.durationMs)
    } else 0f

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            VideoThumbnailBox(
                uri = item.path,
                contentDescription = item.displayName,
                durationMs = item.durationMs,
                resolutionLabel = item.resolutionLabel,
                progress = fraction,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = formatSize(item.sizeBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                IconButton(onClick = onMore, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.player_more),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaActionSheet(
    item: MediaItem,
    onPlay: () -> Unit,
    onInfo: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = item.displayName,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            SheetActionRow(Icons.Rounded.PlayArrow, stringResource(R.string.media_action_play), onPlay)
            SheetActionRow(Icons.Rounded.Info, stringResource(R.string.media_action_info), onInfo)
            SheetActionRow(Icons.Rounded.Share, stringResource(R.string.media_action_share), onShare)
            SheetActionRow(Icons.Rounded.DriveFileRenameOutline, stringResource(R.string.media_action_rename), onRename)
            SheetActionRow(
                icon = Icons.Rounded.DeleteOutline,
                label = stringResource(R.string.media_action_delete),
                tint = MaterialTheme.colorScheme.error,
                onClick = onDelete
            )
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}

@Composable
fun MediaInfoDialog(item: MediaItem, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.media_info_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoLine(stringResource(R.string.media_info_name), item.displayName)
                InfoLine(stringResource(R.string.media_info_folder), item.folderPath)
                val resText = if (item.width > 0 && item.height > 0) {
                    "${item.width} × ${item.height}" + (item.resolutionLabel?.let { " ($it)" } ?: "")
                } else "—"
                InfoLine(stringResource(R.string.media_info_resolution), resText)
                InfoLine(stringResource(R.string.media_info_duration), formatDuration(item.durationMs))
                InfoLine(stringResource(R.string.media_info_size), formatSize(item.sizeBytes))
                InfoLine(stringResource(R.string.media_info_mime), item.mimeType ?: "—")
                InfoLine(stringResource(R.string.media_info_last_played), formatDateTime(item.lastPlayedAt))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_ok)) }
        }
    )
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Normal
        )
    }
}

@Composable
fun RenameMediaDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(initialName) {
        mutableStateOf(initialName.substringBeforeLast('.', initialName))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.media_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.media_rename_hint)) },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank()
            ) { Text(stringResource(R.string.common_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

@Composable
fun DeleteConfirmDialog(
    displayName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.media_delete_title)) },
        text = { Text(stringResource(R.string.media_delete_message, displayName)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text(stringResource(R.string.common_delete)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

fun shareMedia(context: android.content.Context, item: MediaItem) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = item.mimeType ?: "video/*"
        putExtra(Intent.EXTRA_STREAM, Uri.parse(item.path))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, item.displayName))
}

/**
 * 统一的媒体条目操作宿主（操作表 / 详情 / 分享 / 重命名 / 删除 + Android 11+ 系统授权）。
 */
@Composable
fun MediaActionsHost(
    selectedItem: MediaItem?,
    viewModel: HomeViewModel,
    onOpenMedia: (Long) -> Unit,
    onDismissSheet: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var infoTarget by remember { mutableStateOf<MediaItem?>(null) }
    var renameTarget by remember { mutableStateOf<MediaItem?>(null) }
    var deleteTarget by remember { mutableStateOf<MediaItem?>(null) }
    var pendingRename by remember { mutableStateOf<Pair<MediaItem, String>?>(null) }
    var pendingDelete by remember { mutableStateOf<Pair<MediaItem, Boolean>?>(null) }

    val renameDoneMsg = stringResource(R.string.media_rename_success)
    val renameFailMsg = stringResource(R.string.media_rename_failed)
    val deleteDoneMsg = stringResource(R.string.media_delete_success)
    val deleteFailMsg = stringResource(R.string.media_delete_failed)

    val renameConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val pending = pendingRename
        pendingRename = null
        if (result.resultCode == Activity.RESULT_OK && pending != null) {
            viewModel.completeRenameAfterConsent(pending.first, pending.second) { ok ->
                viewModel.showToast(if (ok) renameDoneMsg else renameFailMsg)
            }
        }
    }

    val deleteConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val pending = pendingDelete
        pendingDelete = null
        if (result.resultCode == Activity.RESULT_OK && pending != null) {
            viewModel.completeDeleteAfterConsent(pending.first, pending.second) { ok ->
                viewModel.showToast(if (ok) deleteDoneMsg else deleteFailMsg)
            }
        }
    }

    if (selectedItem != null) {
        MediaActionSheet(
            item = selectedItem,
            onPlay = {
                val id = selectedItem.id
                onDismissSheet()
                onOpenMedia(id)
            },
            onInfo = {
                infoTarget = selectedItem
                onDismissSheet()
            },
            onShare = {
                shareMedia(context, selectedItem)
                onDismissSheet()
            },
            onRename = {
                renameTarget = selectedItem
                onDismissSheet()
            },
            onDelete = {
                val target = selectedItem
                onDismissSheet()
                scope.launch {
                    when (val res = viewModel.requestDelete(target)) {
                        DeleteResult.Success -> viewModel.showToast(deleteDoneMsg)
                        is DeleteResult.NeedsConsent -> {
                            pendingDelete = target to res.requiresRetryAfterConsent
                            deleteConsentLauncher.launch(IntentSenderRequest.Builder(res.intentSender).build())
                        }
                        DeleteResult.Failed -> deleteTarget = target
                    }
                }
            },
            onDismiss = onDismissSheet
        )
    }

    infoTarget?.let { item ->
        MediaInfoDialog(item = item, onDismiss = { infoTarget = null })
    }

    renameTarget?.let { item ->
        RenameMediaDialog(
            initialName = item.displayName,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                scope.launch {
                    when (val res = viewModel.requestRename(item, newName)) {
                        RenameResult.Success -> viewModel.showToast(renameDoneMsg)
                        is RenameResult.NeedsConsent -> {
                            pendingRename = item to res.targetName
                            renameConsentLauncher.launch(IntentSenderRequest.Builder(res.intentSender).build())
                        }
                        RenameResult.Failed -> viewModel.showToast(renameFailMsg)
                    }
                }
            }
        )
    }

    deleteTarget?.let { item ->
        DeleteConfirmDialog(
            displayName = item.displayName,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                deleteTarget = null
                scope.launch {
                    when (val res = viewModel.requestDelete(item)) {
                        DeleteResult.Success -> viewModel.showToast(deleteDoneMsg)
                        is DeleteResult.NeedsConsent -> {
                            pendingDelete = item to res.requiresRetryAfterConsent
                            deleteConsentLauncher.launch(IntentSenderRequest.Builder(res.intentSender).build())
                        }
                        DeleteResult.Failed -> viewModel.showToast(deleteFailMsg)
                    }
                }
            }
        )
    }
}
