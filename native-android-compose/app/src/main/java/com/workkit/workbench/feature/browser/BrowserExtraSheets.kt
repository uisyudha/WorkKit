package com.workkit.workbench.feature.browser

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors
import com.workkit.workbench.domain.model.DohConfig

/**
 * Material 3 bottom sheet shown when a user long-presses a link or media element in GeckoView.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkContextMenuSheet(
    item: ContextMenuItemState,
    onOpenInNewTab: (String) -> Unit,
    onOpenInPrivateTab: (String) -> Unit,
    onDownloadUrl: (String, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val targetUrl = item.primaryUrl ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = item.title ?: item.altText ?: if (item.linkUri != null) "Tautan" else "Media",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = targetUrl,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

            ContextMenuActionRow(
                icon = Icons.Outlined.OpenInNew,
                label = "Buka di Tab Baru",
                onClick = {
                    onDismiss()
                    onOpenInNewTab(targetUrl)
                },
            )
            ContextMenuActionRow(
                icon = Icons.Outlined.VisibilityOff,
                label = "Buka di Tab Privasi",
                onClick = {
                    onDismiss()
                    onOpenInPrivateTab(targetUrl)
                },
            )
            ContextMenuActionRow(
                icon = Icons.Outlined.ContentCopy,
                label = "Salin Tautan",
                onClick = {
                    clipboard.setText(AnnotatedString(targetUrl))
                    Toast.makeText(context, "Tautan disalin", Toast.LENGTH_SHORT).show()
                    onDismiss()
                },
            )
            ContextMenuActionRow(
                icon = Icons.Outlined.Download,
                label = "Unduh Tautan / Media",
                onClick = {
                    onDismiss()
                    onDownloadUrl(targetUrl, item.title ?: item.altText)
                },
            )
            ContextMenuActionRow(
                icon = Icons.Outlined.Share,
                label = "Bagikan Tautan",
                onClick = {
                    onDismiss()
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, targetUrl)
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(shareIntent, "Bagikan tautan"))
                    }
                },
            )
        }
    }
}

@Composable
private fun ContextMenuActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Diagnostics dialog covering active tab info, DoH test, AdBlock/DOM Shield status,
 * Cloudflare Turnstile safe mode, per-site allowlist, and cookie/cache cleanup.
 */
@Composable
fun BrowserDiagnosticsDialog(
    summary: BrowserDiagnosticsSummary,
    dohConfig: DohConfig,
    dohTesting: Boolean,
    dohTestOutcome: DohTestOutcome?,
    onRunDohTest: () -> Unit,
    onToggleSiteException: (String) -> Unit,
    onClearCookies: () -> Unit,
    onClearCaches: () -> Unit,
    onClearAllSiteData: () -> Unit,
    onDismiss: () -> Unit,
) {
    val semantic = WorkBenchColors

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Dns,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text("Diagnostik & Cookie")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Active Site & TLS
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Status Halaman Aktif",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        DiagRow("Domain", summary.host ?: "-")
                        DiagRow("Koneksi", if (summary.isHttps) "HTTPS (Aman)" else "HTTP / Lokal")
                        DiagRow("Mode Tab", if (summary.isPrivate) "Privasi" else if (summary.desktopMode) "Desktop" else "Mobile")
                        DiagRow(
                            "Turnstile Safe Mode",
                            if (summary.isTurnstileSafeMode) "Aktif (Shield dijeda otomatis)" else "Siaga",
                            valueColor = if (summary.isTurnstileSafeMode) semantic.warning else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                // AdBlock & DOM Shield Stats
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (summary.adShieldEnabled && !summary.isSiteWhitelisted) Icons.Outlined.VerifiedUser else Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = if (summary.adShieldEnabled && !summary.isSiteWhitelisted) semantic.success else semantic.warning,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "AdShield & DOM Extension",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        DiagRow(
                            "Cosmetic DOM Shield",
                            if (summary.domShieldInstalled) "Terpasang" else "Siap saat runtime aktif",
                            valueColor = if (summary.domShieldInstalled) semantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        DiagRow("Aturan Filter", "${summary.filterRuleCount} domain")
                        DiagRow("Diblokir (Tab Ini)", "${summary.blockedAds} iklan · ${summary.blockedPopups} popup · ${summary.blockedRedirects} redirect")
                    }
                }

                if (summary.host != null) {
                    OutlinedButton(
                        onClick = { onToggleSiteException(summary.host) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (summary.isSiteWhitelisted) {
                                "Aktifkan Shield di ${summary.host}"
                            } else {
                                "Kecualikan ${summary.host}"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // DoH Live Diagnostics
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "DNS-over-HTTPS (DoH)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        DiagRow("Provider", if (dohConfig.enabled) dohConfig.provider.label else "Nonaktif")
                        if (dohTestOutcome != null) {
                            Text(
                                text = if (dohTestOutcome.ok) {
                                    val ips = dohTestOutcome.resolvedIps.joinToString(", ").ifBlank { dohTestOutcome.domain }
                                    "Uji berhasil (${dohTestOutcome.latencyMs} ms): $ips"
                                } else {
                                    "Uji gagal: ${dohTestOutcome.error ?: "tidak dapat terhubung"}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (dohTestOutcome.ok) semantic.success else MaterialTheme.colorScheme.error,
                            )
                        }
                        Button(
                            enabled = !dohTesting,
                            onClick = onRunDohTest,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (dohTesting) "Menguji DoH..." else "Jalankan Uji DoH")
                        }
                    }
                }

                // Cookie & Storage Manager
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Cookie & Penyimpanan Situs",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onClearCookies,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Cookie", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onClearCaches,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Cache", maxLines = 1)
                            }
                        }
                        TextButton(
                            onClick = onClearAllSiteData,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Hapus Semua Data Situs",
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Tutup") }
        },
    )
}

@Composable
private fun DiagRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = valueColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Floating in-app Material 3 mini-player / queue bar for active YouTube or detected media tabs.
 */
@Composable
fun YouTubeMiniPlayerBar(
    state: MiniPlayerState,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onOpenTab: (String) -> Unit,
    onEnterPip: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val item = state.currentItem ?: return
    if (!state.isVisible) return

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable { onOpenTab(item.url) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.OpenInBrowser,
                    contentDescription = "Buka sumber media",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onOpenTab(item.url) },
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${item.kind.uppercase()} · ${state.activeIndex + 1}/${state.queue.size} · ${if (state.isPlaying) "Siap diputar" else "Dijeda"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (state.queue.size > 1) {
                IconButton(onClick = onPrev, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.SkipPrevious,
                        contentDescription = "Sebelumnya",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = if (state.isPlaying) "Jeda" else "Putar",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            if (state.queue.size > 1) {
                IconButton(onClick = onNext, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.SkipNext,
                        contentDescription = "Berikutnya",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            IconButton(onClick = onEnterPip, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Outlined.PictureInPictureAlt,
                    contentDescription = "Picture-in-Picture",
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Tutup mini player",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
