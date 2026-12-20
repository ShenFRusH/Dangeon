package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.ui.theme.AntiqueBrass
import com.example.ui.theme.AshLinen
import com.example.ui.theme.BrassBright
import com.example.ui.theme.CharcoalIron
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.HammeredStone
import com.example.ui.theme.MutedAsh
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ParchmentInk
import com.example.ui.theme.RustedOutline
import com.example.ui.theme.TorchEmber
import com.example.update.AppUpdateManager
import com.example.update.GitHubRelease
import com.example.update.UpdateErrorKind
import com.example.update.UpdateUiState

@Composable
fun UpdateDialog(
    repoSlug: String,
    state: UpdateUiState,
    onCheck: (String) -> Unit,
    onDownload: (GitHubRelease) -> Unit,
    onCancelDownload: () -> Unit,
    onReturnedFromPermission: () -> Unit,
    onInstallNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var repoInput by rememberSaveable(repoSlug) { mutableStateOf(repoSlug) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onReturnedFromPermission()
    }

    AlertDialog(
        onDismissRequest = {
            if (state !is UpdateUiState.Downloading) onDismiss()
        },
        containerColor = HammeredStone,
        titleContentColor = ParchmentInk,
        textContentColor = AshLinen,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = null,
                    tint = BrassBright,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = stringResource(R.string.update_title),
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.update_current_version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.labelMedium,
                    color = AntiqueBrass
                )

                val editable = state is UpdateUiState.Idle ||
                    state is UpdateUiState.UpToDate ||
                    state is UpdateUiState.Error ||
                    state is UpdateUiState.UpdateAvailable

                OutlinedTextField(
                    value = repoInput,
                    onValueChange = { repoInput = it },
                    enabled = editable,
                    singleLine = true,
                    label = { Text(stringResource(R.string.update_repo_label)) },
                    placeholder = { Text(stringResource(R.string.update_repo_placeholder)) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BrassBright,
                        unfocusedBorderColor = RustedOutline,
                        focusedTextColor = ParchmentInk,
                        unfocusedTextColor = ParchmentInk,
                        focusedLabelColor = BrassBright,
                        unfocusedLabelColor = AshLinen,
                        cursorColor = BrassBright,
                        focusedContainerColor = CharcoalIron.copy(alpha = 0.65f),
                        unfocusedContainerColor = CharcoalIron.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("update_repo_input")
                )

                Text(
                    text = stringResource(R.string.update_repo_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedAsh
                )

                when (state) {
                    UpdateUiState.Idle -> Unit

                    UpdateUiState.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            CircularProgressIndicator(
                                color = BrassBright,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.update_checking),
                                style = MaterialTheme.typography.bodyMedium,
                                color = ParchmentInk
                            )
                        }
                    }

                    is UpdateUiState.UpToDate -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = BrassBright,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.update_up_to_date, state.version),
                                style = MaterialTheme.typography.bodyMedium,
                                color = ParchmentInk
                            )
                        }
                    }

                    is UpdateUiState.UpdateAvailable -> {
                        ReleaseNotesCard(release = state.release)
                    }

                    is UpdateUiState.Downloading -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.update_downloading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = ParchmentInk
                            )
                            val frac = state.progress
                            if (frac >= 0f) {
                                LinearProgressIndicator(
                                    progress = { frac },
                                    color = BrassBright,
                                    trackColor = ObsidianVoid,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                )
                                val pct = (frac * 100f).toInt().coerceIn(0, 100)
                                Text(
                                    text = "$pct% · ${AppUpdateManager.formatBytes(state.bytesRead)} / ${AppUpdateManager.formatBytes(state.totalBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AntiqueBrass
                                )
                            } else {
                                LinearProgressIndicator(
                                    color = BrassBright,
                                    trackColor = ObsidianVoid,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                )
                                Text(
                                    text = AppUpdateManager.formatBytes(state.bytesRead),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AntiqueBrass
                                )
                            }
                        }
                    }

                    is UpdateUiState.NeedsInstallPermission -> {
                        StatusBox(
                            icon = Icons.Filled.Security,
                            tint = TorchEmber,
                            title = stringResource(R.string.update_permission_title),
                            body = stringResource(R.string.update_permission_body)
                        )
                    }

                    is UpdateUiState.ReadyToInstall -> {
                        StatusBox(
                            icon = Icons.Filled.InstallMobile,
                            tint = BrassBright,
                            title = stringResource(R.string.update_ready_title),
                            body = stringResource(R.string.update_ready_body)
                        )
                    }

                    is UpdateUiState.Error -> {
                        val msgRes = when (state.kind) {
                            UpdateErrorKind.InvalidRepo -> R.string.update_err_invalid_repo
                            UpdateErrorKind.RepoNotFound -> R.string.update_err_repo_not_found
                            UpdateErrorKind.NoReleases -> R.string.update_err_no_releases
                            UpdateErrorKind.NoApkAsset -> R.string.update_err_no_apk
                            UpdateErrorKind.RateLimit -> R.string.update_err_rate_limit
                            UpdateErrorKind.Network -> R.string.update_err_network
                            UpdateErrorKind.Download -> R.string.update_err_download
                            UpdateErrorKind.Installer -> R.string.update_err_installer
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = CrimsonBright,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(msgRes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = CrimsonBright
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                is UpdateUiState.UpdateAvailable -> {
                    IronPrimaryButton(
                        text = stringResource(R.string.update_download_button),
                        onClick = { onDownload(state.release) },
                        icon = Icons.Filled.Download,
                        tag = "update_download_button"
                    )
                }
                is UpdateUiState.NeedsInstallPermission -> {
                    IronPrimaryButton(
                        text = stringResource(R.string.update_open_settings_button),
                        onClick = {
                            permissionLauncher.launch(AppUpdateManager.buildInstallPermissionIntent(context))
                        },
                        icon = Icons.Filled.Security,
                        tag = "update_open_settings_button"
                    )
                }
                is UpdateUiState.ReadyToInstall -> {
                    IronPrimaryButton(
                        text = stringResource(R.string.update_install_button),
                        onClick = onInstallNow,
                        icon = Icons.Filled.InstallMobile,
                        tag = "update_install_button"
                    )
                }
                is UpdateUiState.Downloading -> Unit
                UpdateUiState.Checking -> Unit
                is UpdateUiState.Error -> {
                    val lastRelease = state.lastRelease
                    if (state.kind == UpdateErrorKind.Download && lastRelease != null) {
                        IronPrimaryButton(
                            text = stringResource(R.string.update_retry_button),
                            onClick = { onDownload(lastRelease) },
                            icon = Icons.Filled.Refresh,
                            tag = "update_retry_button"
                        )
                    } else if (state.kind == UpdateErrorKind.Installer && lastRelease != null) {
                        IronPrimaryButton(
                            text = stringResource(R.string.update_install_button),
                            onClick = onInstallNow,
                            icon = Icons.Filled.InstallMobile,
                            tag = "update_install_button"
                        )
                    } else {
                        IronPrimaryButton(
                            text = stringResource(R.string.update_check_button),
                            onClick = { onCheck(repoInput) },
                            icon = Icons.Filled.Refresh,
                            tag = "update_check_button"
                        )
                    }
                }
                else -> {
                    IronPrimaryButton(
                        text = stringResource(R.string.update_check_button),
                        onClick = { onCheck(repoInput) },
                        icon = Icons.Filled.Refresh,
                        tag = "update_check_button"
                    )
                }
            }
        },
        dismissButton = {
            if (state is UpdateUiState.Downloading) {
                TextButton(
                    onClick = onCancelDownload,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("update_cancel_button")
                ) {
                    Text(stringResource(R.string.update_cancel_button), color = CrimsonBright)
                }
            } else {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("update_close_button")
                ) {
                    val labelRes = if (state is UpdateUiState.UpdateAvailable) {
                        R.string.update_later_button
                    } else {
                        R.string.update_close_button
                    }
                    Text(stringResource(labelRes), color = AshLinen)
                }
            }
        }
    )
}

@Composable
private fun ReleaseNotesCard(release: GitHubRelease) {
    Surface(
        color = CharcoalIron.copy(alpha = 0.85f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, BrassBright.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val versionLabel = "v${release.effectiveVersion}"
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.update_found_title, versionLabel),
                    style = MaterialTheme.typography.titleMedium,
                    color = BrassBright,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (release.isPrerelease) {
                    Surface(
                        color = TorchEmber.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, TorchEmber.copy(alpha = 0.65f))
                    ) {
                        Text(
                            text = stringResource(R.string.update_prerelease_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = TorchEmber,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            if (release.apkSizeBytes > 0L) {
                Text(
                    text = "${release.apkName ?: "APK"} · ${AppUpdateManager.formatBytes(release.apkSizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AntiqueBrass
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = release.notes.ifBlank { stringResource(R.string.update_no_notes) },
                style = MaterialTheme.typography.bodySmall,
                color = ParchmentInk
            )
        }
    }
}

@Composable
private fun StatusBox(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    title: String,
    body: String
) {
    Surface(
        color = CharcoalIron.copy(alpha = 0.85f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = tint,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = ParchmentInk
            )
        }
    }
}
