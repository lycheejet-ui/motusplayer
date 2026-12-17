package com.motusplayer.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.motusplayer.ui.R

/**
 * 媒体库详情页。
 *
 * 现阶段唯一可配置项是「已隐藏文件夹」的查看与恢复，保留原对话框交互。
 * 隐藏仅影响本应用的扫描与展示，不改动设备文件——文案中明确这一点。
 */
@Composable
internal fun LibraryDetail(viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var showHiddenDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item {
            SettingsCard {
                SettingsActionRow(
                    label = stringResource(R.string.settings_hidden_folders),
                    value = if (settings.hiddenFolders.isEmpty()) {
                        stringResource(R.string.settings_hidden_folders_none)
                    } else {
                        stringResource(R.string.settings_hidden_folders_count, settings.hiddenFolders.size)
                    },
                    enabled = settings.hiddenFolders.isNotEmpty(),
                    onClick = { showHiddenDialog = true }
                )
            }
        }
        item {
            Text(
                text = stringResource(R.string.settings_library_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }

    if (showHiddenDialog) {
        AlertDialog(
            onDismissRequest = { showHiddenDialog = false },
            title = { Text(stringResource(R.string.settings_hidden_folders)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    settings.hiddenFolders.sorted().forEach { path ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = path.trimStart('/').ifBlank { "/" },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { viewModel.unhideFolder(path) }) {
                                Text(stringResource(R.string.settings_hidden_folders_restore))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHiddenDialog = false }) {
                    Text(stringResource(R.string.common_ok))
                }
            }
        )
    }
}
