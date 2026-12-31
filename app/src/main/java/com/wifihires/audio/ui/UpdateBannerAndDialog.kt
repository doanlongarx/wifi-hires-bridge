package com.wifihires.audio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wifihires.audio.core.UpdateInfo
import com.wifihires.audio.core.UpdateUiState

private val UpdateAccentOrange = Color(0xFFFF7A2F)
private val UpdateDarkCard = Color(0xFF141416)
private val UpdateChipBg = Color(0xFF232327)
private val UpdateTextWhite = Color(0xFFF5F5F7)
private val UpdateTextMuted = Color(0xFF9C9CA4)

private fun Modifier.updateTvClick(onClick: () -> Unit): Modifier = this
    .onPreviewKeyEvent { ev ->
        if (ev.type == KeyEventType.KeyUp &&
            (ev.key == Key.DirectionCenter || ev.key == Key.Enter ||
                ev.key == Key.NumPadEnter || ev.key == Key.Spacebar)
        ) {
            onClick()
            true
        } else {
            false
        }
    }
    .clickable(onClick = onClick)

@Composable
fun UpdateAvailableBanner(
    state: UpdateUiState,
    onOpenDialog: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val info = state.available ?: return
    if (state.dismissedVersion == info.version && !state.downloading) return

    var updateFocused by remember { mutableStateOf(false) }
    var closeFocused by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF24160E))
            .border(1.dp, UpdateAccentOrange.copy(alpha = 0.72f), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(UpdateAccentOrange.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.SystemUpdate,
                contentDescription = null,
                tint = UpdateAccentOrange,
                modifier = Modifier.size(18.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Có bản mới v${info.version}",
                color = UpdateTextWhite,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (state.downloading) {
                    "Đang tải cập nhật... ${state.downloadProgress}%"
                } else {
                    "Hiện tại v${state.currentVersion} · Nhấn để cập nhật ngay"
                },
                color = Color(0xFFFFC19A),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(UpdateAccentOrange)
                .then(
                    if (updateFocused) Modifier.border(2.dp, Color.White, RoundedCornerShape(999.dp))
                    else Modifier
                )
                .onFocusChanged { updateFocused = it.isFocused }
                .updateTvClick(onOpenDialog)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (state.downloading) "${state.downloadProgress}%" else "Cập nhật",
                color = Color(0xFF0A0A0C),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(UpdateChipBg)
                .then(
                    if (closeFocused) Modifier.border(2.dp, Color.White, CircleShape)
                    else Modifier
                )
                .onFocusChanged { closeFocused = it.isFocused }
                .updateTvClick(onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Ẩn thông báo",
                tint = UpdateTextMuted,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
fun UpdateDialog(
    state: UpdateUiState,
    onCheckNow: () -> Unit,
    onDownload: (UpdateInfo) -> Unit,
    onInstall: () -> Unit,
    onOpenBrowser: (UpdateInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val info = state.available
    Dialog(
        onDismissRequest = { if (!state.downloading) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .border(1.dp, Color(0xFF2E2E34), RoundedCornerShape(26.dp)),
            shape = RoundedCornerShape(26.dp),
            color = UpdateDarkCard
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(UpdateAccentOrange.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SystemUpdate,
                            contentDescription = null,
                            tint = UpdateAccentOrange,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (info != null) "Cập nhật Wi-Fi Hi-Res v${info.version}" else "Kiểm tra cập nhật",
                            color = UpdateTextWhite,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val sizeMb = if (info != null && info.apkSizeBytes > 0L) {
                            " · %.1f MB".format(info.apkSizeBytes / (1024.0 * 1024.0))
                        } else ""
                        Text(
                            text = if (info != null) {
                                "v${state.currentVersion} → v${info.version}$sizeMb"
                            } else {
                                "Phiên bản hiện tại: v${state.currentVersion}"
                            },
                            color = if (info != null) UpdateAccentOrange else UpdateTextMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                if (info != null) {
                    val notes = info.notes.ifBlank { "Bản nâng cấp cải thiện độ ổn định và chất lượng truyền âm thanh Wi-Fi Hi-Res." }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF1C1C20))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = notes,
                            color = Color(0xFFDADAE0),
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            maxLines = 10,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (state.downloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { state.downloadProgress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = UpdateAccentOrange,
                            trackColor = UpdateChipBg
                        )
                        Text(
                            text = "Đang tải APK trực tiếp từ GitHub... ${state.downloadProgress}%",
                            color = UpdateTextMuted,
                            fontSize = 12.sp
                        )
                    }
                } else if (state.checking) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = UpdateAccentOrange
                        )
                        Text("Đang kiểm tra bản mới trên GitHub...", color = UpdateTextMuted, fontSize = 12.5.sp)
                    }
                }

                state.errorMessage?.let { err ->
                    Text(err, color = Color(0xFFFF6E6E), fontSize = 12.sp)
                }
                state.statusMessage?.takeIf { !state.downloading && !state.checking }?.let { msg ->
                    Text(msg, color = Color(0xFF9EE6B8), fontSize = 12.sp)
                }

                Spacer(Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    UpdateActionButton(
                        label = if (state.downloading) "Đang tải..." else "Để sau",
                        primary = false,
                        enabled = !state.downloading,
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )

                    when {
                        info != null && state.downloadedFile != null -> {
                            UpdateActionButton(
                                label = "Cài đặt ngay",
                                primary = true,
                                onClick = onInstall,
                                modifier = Modifier.weight(1.4f)
                            )
                        }
                        info != null -> {
                            UpdateActionButton(
                                label = if (state.downloading) "${state.downloadProgress}%" else "Tải & Cài đặt",
                                primary = true,
                                enabled = !state.downloading,
                                onClick = { onDownload(info) },
                                modifier = Modifier.weight(1.4f)
                            )
                        }
                        else -> {
                            UpdateActionButton(
                                label = "Kiểm tra lại",
                                primary = true,
                                enabled = !state.checking,
                                onClick = onCheckNow,
                                modifier = Modifier.weight(1.4f)
                            )
                        }
                    }
                }

                if (info != null && !state.downloading) {
                    var linkFocused by remember { mutableStateOf(false) }
                    Text(
                        text = "Mở trang phát hành GitHub",
                        color = if (linkFocused) UpdateAccentOrange else UpdateTextMuted,
                        fontSize = 11.5.sp,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .onFocusChanged { linkFocused = it.isFocused }
                            .updateTvClick { onOpenBrowser(info) }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateActionButton(
    label: String,
    primary: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val bg = when {
        !enabled -> UpdateChipBg.copy(alpha = 0.5f)
        primary -> UpdateAccentOrange
        else -> UpdateChipBg
    }
    val fg = when {
        !enabled -> UpdateTextMuted
        primary -> Color(0xFF0A0A0C)
        else -> UpdateTextWhite
    }
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .then(
                if (focused) Modifier.border(2.dp, Color.White, RoundedCornerShape(14.dp))
                else Modifier
            )
            .onFocusChanged { focused = it.isFocused }
            .then(if (enabled) Modifier.updateTvClick(onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun AppVersionUpdateCard(
    state: UpdateUiState,
    onCheckNow: () -> Unit,
    onOpenDialog: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val hasNew = state.available != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(if (hasNew) Color(0xFF24160E) else UpdateDarkCard)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = when {
                    focused -> Color.White
                    hasNew -> UpdateAccentOrange.copy(alpha = 0.7f)
                    else -> Color(0xFF232328)
                },
                shape = RoundedCornerShape(22.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .updateTvClick { if (hasNew) onOpenDialog() else onCheckNow() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(if (hasNew) UpdateAccentOrange.copy(alpha = 0.22f) else UpdateChipBg),
            contentAlignment = Alignment.Center
        ) {
            if (state.checking) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = UpdateAccentOrange
                )
            } else {
                Icon(
                    imageVector = if (hasNew) Icons.Filled.Download else Icons.Filled.Refresh,
                    contentDescription = null,
                    tint = if (hasNew) UpdateAccentOrange else UpdateTextWhite,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (hasNew) "Có bản mới v${state.available?.version}" else "Cập nhật ứng dụng · v${state.currentVersion}",
                color = UpdateTextWhite,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = state.statusMessage
                    ?: state.errorMessage
                    ?: "Tự động kiểm tra từ GitHub Releases (doanlongarx/wifi-hires-bridge)",
                color = if (state.errorMessage != null) Color(0xFFFF8A8A) else UpdateTextMuted,
                fontSize = 11.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (hasNew) UpdateAccentOrange else UpdateChipBg,
            border = if (hasNew) null else BorderStroke(1.dp, Color(0xFF33333A))
        ) {
            Text(
                text = if (hasNew) "Cập nhật" else "Kiểm tra",
                color = if (hasNew) Color(0xFF0A0A0C) else UpdateTextWhite,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}
