package com.workkit.workbench.plugin.netvnc

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
fun GroupEditorDialog(
    initial: DeviceGroup?,
    onDismiss: () -> Unit,
    onConfirm: (name: String, subnetHint: String, colorHex: Long) -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var subnetHint by remember(initial) { mutableStateOf(initial?.subnetHint.orEmpty()) }
    var selectedColor by remember(initial) {
        mutableLongStateOf(initial?.colorHex ?: GroupColorPresets.DEFAULT_COLOR_HEX)
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initial == null) "Tambah Grup Gedung" else "Edit Grup Gedung",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                NetVncCompactTextField(
                    value = name,
                    onValueChange = {
                        name = it.take(32)
                        errorMsg = null
                    },
                    label = "Nama Gedung / Lokasi",
                    placeholder = "Gedung A - Kantor",
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("group_editor_name_input"),
                )
                NetVncCompactTextField(
                    value = subnetHint,
                    onValueChange = { subnetHint = it.take(32) },
                    label = "Subnet / VLAN (opsional)",
                    placeholder = "10.10.1.0/24",
                    isMonospace = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("group_editor_subnet_input"),
                )
                Text(
                    text = "Warna Penanda",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GroupColorPresets.PALETTE.forEach { hex ->
                        val isSelected = selectedColor == hex
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { selectedColor = hex },
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(
                                        width = if (isSelected) 2.dp else 0.dp,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            Color.Transparent
                                        },
                                        shape = CircleShape,
                                    ),
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Warna terpilih",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                if (!errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val norm = DeviceGroupingHelper.normalizeGroupName(name)
                    if (norm.isEmpty()) {
                        errorMsg = "Nama grup tidak boleh kosong."
                    } else {
                        onConfirm(norm, subnetHint.trim(), selectedColor)
                    }
                },
                modifier = Modifier.testTag("group_editor_save_button"),
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        },
    )
}

@Composable
fun AssignGroupDialog(
    device: NetworkDevice,
    groups: List<DeviceGroup>,
    onDismiss: () -> Unit,
    onAssignExisting: (DeviceGroup?) -> Unit,
    onCreateAndAssign: (String) -> Unit,
) {
    var selectedGroupId by remember(device.id, device.groupId, device.groupName) {
        val matched = groups.firstOrNull { it.id == device.groupId }
            ?: groups.firstOrNull {
                DeviceGroupingHelper.normalizeGroupName(it.name)
                    .equals(DeviceGroupingHelper.normalizeGroupName(device.groupName), ignoreCase = true)
            }
        mutableStateOf(matched?.id)
    }
    var newGroupName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Atur Grup Perangkat",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = device.deviceName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = selectedGroupId == null && newGroupName.isBlank(),
                        onClick = {
                            selectedGroupId = null
                            newGroupName = ""
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.FolderOff,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = {
                            Text(
                                text = DeviceGroupingHelper.UNGROUPED_LABEL,
                                maxLines = 1,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                    groups.forEach { grp ->
                        val isSelected = selectedGroupId == grp.id && newGroupName.isBlank()
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedGroupId = grp.id
                                newGroupName = ""
                            },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(grp.colorHex)),
                                )
                            },
                            label = {
                                Text(
                                    text = grp.name,
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                        )
                    }
                }
                NetVncCompactTextField(
                    value = newGroupName,
                    onValueChange = { newGroupName = it.take(32) },
                    label = "Atau buat grup baru",
                    placeholder = "Gedung C - Cabang",
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("assign_group_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normNew = DeviceGroupingHelper.normalizeGroupName(newGroupName)
                    if (normNew.isNotEmpty()) {
                        onCreateAndAssign(normNew)
                    } else {
                        val grp = groups.firstOrNull { it.id == selectedGroupId }
                        onAssignExisting(grp)
                    }
                },
                modifier = Modifier.testTag("assign_group_save_button"),
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        },
    )
}

@Composable
fun ManageGroupsDialog(
    groups: List<DeviceGroup>,
    devices: List<NetworkDevice>,
    onDismiss: () -> Unit,
    onRequestCreate: () -> Unit,
    onRequestEdit: (DeviceGroup) -> Unit,
    onRequestDelete: (DeviceGroup) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Kelola Grup Gedung",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onRequestCreate,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manage_groups_add_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Tambah Grup Gedung")
                }

                if (groups.isEmpty()) {
                    Text(
                        text = "Belum ada grup gedung. Buat grup baru agar perangkat bisa dikelompokkan berdasarkan lokasi atau subnet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "Menghapus grup hanya memindahkan perangkat ke \"${DeviceGroupingHelper.UNGROUPED_LABEL}\".",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    groups.forEach { grp ->
                        val count = devices.count { d ->
                            d.groupId == grp.id ||
                                (d.groupId.isNullOrBlank() &&
                                    DeviceGroupingHelper.normalizeGroupName(d.groupName)
                                        .lowercase(Locale.ROOT) ==
                                    DeviceGroupingHelper.normalizeGroupName(grp.name)
                                        .lowercase(Locale.ROOT))
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(grp.colorHex)),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = grp.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sub = buildString {
                                        if (grp.subnetHint.isNotBlank()) {
                                            append("${grp.subnetHint} · ")
                                        }
                                        append("$count perangkat")
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { onRequestEdit(grp) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = "Edit grup ${grp.name}",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(onClick = { onRequestDelete(grp) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Hapus grup ${grp.name}",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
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
fun DeleteGroupConfirmDialog(
    groupName: String,
    deviceCount: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Hapus Grup \"$groupName\"?",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            )
        },
        text = {
            Text(
                text = "$deviceCount perangkat di grup ini akan dipindahkan ke \"${DeviceGroupingHelper.UNGROUPED_LABEL}\" dan tidak akan dihapus.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.testTag("delete_group_confirm_button"),
            ) {
                Text("Hapus Grup")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        },
    )
}
