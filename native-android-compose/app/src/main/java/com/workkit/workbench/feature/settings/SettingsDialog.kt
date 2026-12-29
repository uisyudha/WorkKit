package com.workkit.workbench.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.workkit.workbench.domain.model.DohConfig
import com.workkit.workbench.domain.model.DohProviderId
import com.workkit.workbench.domain.model.SearchEngineId
import com.workkit.workbench.domain.model.UserPreferences

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsDialog(
    preferences: UserPreferences,
    onDismiss: () -> Unit,
    onToggleDarkTheme: () -> Unit,
    onToggleAdShield: (Boolean) -> Unit,
    onTogglePrivacyMode: (Boolean) -> Unit,
    onSelectSearchEngine: (SearchEngineId) -> Unit,
    onUpdateDohConfig: (DohConfig) -> Unit,
    onToggleWifiOnly: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
) {
    var customDohUrl by remember(preferences.dohConfig.customUrl) {
        mutableStateOf(preferences.dohConfig.customUrl)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pengaturan WorkBench") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingSwitchRow(
                    title = "Mode Gelap",
                    checked = preferences.darkTheme,
                    onCheckedChange = { onToggleDarkTheme() },
                )
                SettingSwitchRow(
                    title = "AdShield (Blokir Iklan)",
                    checked = preferences.adShieldEnabled,
                    onCheckedChange = onToggleAdShield,
                )
                SettingSwitchRow(
                    title = "Mode Privasi (Auto DuckDuckGo)",
                    checked = preferences.privacyMode,
                    onCheckedChange = onTogglePrivacyMode,
                )
                SettingSwitchRow(
                    title = "Unduh Hanya via Wi-Fi",
                    checked = preferences.wifiOnlyDownloads,
                    onCheckedChange = onToggleWifiOnly,
                )

                Text("Mesin Pencari Default", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SearchEngineId.entries.forEach { engine ->
                        FilterChip(
                            selected = preferences.searchEngine == engine,
                            onClick = { onSelectSearchEngine(engine) },
                            label = { Text(engine.label) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text("Private DoH (Scope Browser)", style = MaterialTheme.typography.titleMedium)
                SettingSwitchRow(
                    title = "Aktifkan DNS over HTTPS",
                    checked = preferences.dohConfig.enabled,
                    onCheckedChange = { enabled ->
                        onUpdateDohConfig(preferences.dohConfig.copy(enabled = enabled))
                    },
                )
                SettingSwitchRow(
                    title = "Strict Mode (Cegah Fallback Sistem)",
                    checked = preferences.dohConfig.strictMode,
                    onCheckedChange = { strict ->
                        onUpdateDohConfig(preferences.dohConfig.copy(strictMode = strict))
                    },
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    DohProviderId.entries.forEach { provider ->
                        FilterChip(
                            selected = preferences.dohConfig.provider == provider,
                            onClick = {
                                onUpdateDohConfig(preferences.dohConfig.copy(provider = provider))
                            },
                            label = { Text(provider.label) },
                        )
                    }
                }
                if (preferences.dohConfig.provider == DohProviderId.CUSTOM) {
                    OutlinedTextField(
                        value = customDohUrl,
                        onValueChange = {
                            customDohUrl = it
                            onUpdateDohConfig(preferences.dohConfig.copy(customUrl = it))
                        },
                        label = { Text("URL DoH HTTPS") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                TextButton(onClick = onClearHistory) {
                    Text("Hapus Riwayat Browser")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        },
    )
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
