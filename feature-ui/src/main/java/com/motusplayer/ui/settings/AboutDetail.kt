package com.motusplayer.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.motusplayer.ui.R

/**
 * 备份与关于详情页：配置导入导出、版本号、离线声明。
 *
 * 导入采用粘贴 JSON 的方式，不引入文件选择器，保持零额外权限。
 */
@Composable
internal fun AboutDetail(viewModel: SettingsViewModel, versionName: String) {
    val clipboard = LocalClipboardManager.current
    var importText by remember { mutableStateOf("") }
    var showImport by remember { mutableStateOf(false) }
    var resultHint by remember { mutableStateOf<String?>(null) }

    val exportDone = stringResource(R.string.settings_export_done)
    val importDone = stringResource(R.string.settings_import_done)
    val importFailed = stringResource(R.string.settings_import_failed)

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item {
            SettingsCard {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(viewModel.exportJson()))
                        resultHint = exportDone
                    }) { Text(stringResource(R.string.settings_export)) }

                    TextButton(onClick = { showImport = !showImport }) {
                        Text(stringResource(R.string.settings_import))
                    }
                }
                Text(
                    text = stringResource(
                        if (showImport) R.string.settings_about_import_desc
                        else R.string.settings_about_export_desc
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (showImport) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        label = { Text("JSON") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = {
                            viewModel.importJson(importText) { ok ->
                                resultHint = if (ok) importDone else importFailed
                            }
                            showImport = false
                        }) { Text(stringResource(R.string.common_ok)) }
                    }
                }

                resultHint?.let { hint ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        item {
            SettingsCard {
                Text(
                    text = stringResource(R.string.settings_version, versionName),
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.settings_offline_badge),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
