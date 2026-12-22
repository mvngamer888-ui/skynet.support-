package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.IspPackage
import com.example.data.model.TeamWorkspace
import com.example.ui.theme.SkynetEmerald
import com.example.util.ExternalIntents

@Composable
fun PackagesScreen(
    workspace: TeamWorkspace,
    packages: List<IspPackage>,
    isAdmin: Boolean,
    onSavePackage: (
        packageId: String?,
        name: String,
        speedMbps: Long,
        priceBdt: Long,
        description: String,
        active: Boolean
    ) -> Unit,
    onDeletePackage: (packageId: String) -> Unit,
    onUpdateInstallationFee: (Long) -> Unit
) {
    val context = LocalContext.current
    var editingPackage by remember { mutableStateOf<IspPackage?>(null) }
    var showCreatePackage by remember { mutableStateOf(false) }
    var showEditInstallFee by remember { mutableStateOf(false) }

    Scaffold(
        floatingActionButton = {
            if (isAdmin) {
                FloatingActionButton(
                    onClick = { showCreatePackage = true },
                    modifier = Modifier.testTag("add_package_fab"),
                    containerColor = MaterialTheme.colorScheme.primary
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "নতুন প্যাকেজ যোগ করুন")
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Installation Fee Banner (2000 BDT)
            item {
                Card(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Router,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "নতুন ফাইবার সংযোগ ফি",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "${workspace.installationFee} টাকা (এককালীন চার্জ)",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (isAdmin) {
                            IconButton(
                                onClick = { showEditInstallFee = true },
                                modifier = Modifier.testTag("edit_installation_fee_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "সংযোগ ফি পরিবর্তন",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            // Share Full Catalog CTA
            item {
                OutlinedButton(
                    onClick = {
                        val text = ExternalIntents.buildPackageCatalogText(workspace, packages)
                        ExternalIntents.shareText(context, "Skynet প্যাকেজ তালিকা শেয়ার করুন", text)
                    },
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("share_packages_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("WhatsApp ও Facebook-এ প্যাকেজ তালিকা শেয়ার করুন")
                }
            }

            // Package List
            items(packages, key = { it.id }) { pkg ->
                Card(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            color = if (pkg.active) SkynetEmerald.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.size(60.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Speed,
                                    contentDescription = null,
                                    tint = if (pkg.active) SkynetEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${pkg.speedMbps}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (pkg.active) SkynetEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Mbps",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (pkg.active) SkynetEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pkg.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${pkg.priceBdt} টাকা / মাস",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (pkg.description.isNotBlank()) {
                                Text(
                                    text = pkg.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (isAdmin) {
                            Row {
                                IconButton(onClick = { editingPackage = pkg }) {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = "প্যাকেজ এডিট করুন",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(onClick = { onDeletePackage(pkg.id) }) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "প্যাকেজ মুছুন",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    if (showCreatePackage || editingPackage != null) {
        PackageEditorDialog(
            existing = editingPackage,
            onDismiss = {
                showCreatePackage = false
                editingPackage = null
            },
            onSave = { name, speed, price, desc, active ->
                onSavePackage(editingPackage?.id, name, speed, price, desc, active)
                showCreatePackage = false
                editingPackage = null
            }
        )
    }

    if (showEditInstallFee) {
        var feeText by remember(workspace.installationFee) {
            mutableStateOf(workspace.installationFee.toString())
        }
        AlertDialog(
            onDismissRequest = { showEditInstallFee = false },
            title = { Text("নতুন সংযোগ ফি আপডেট করুন") },
            text = {
                OutlinedTextField(
                    value = feeText,
                    onValueChange = { feeText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("সংযোগ ফি (টাকা)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val fee = feeText.toLongOrNull() ?: 2000L
                    onUpdateInstallationFee(fee)
                    showEditInstallFee = false
                }) {
                    Text("সংরক্ষণ")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditInstallFee = false }) {
                    Text("বাতিল")
                }
            }
        )
    }
}

@Composable
private fun PackageEditorDialog(
    existing: IspPackage?,
    onDismiss: () -> Unit,
    onSave: (name: String, speedMbps: Long, priceBdt: Long, desc: String, active: Boolean) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var speed by remember { mutableStateOf(existing?.speedMbps?.toString() ?: "") }
    var price by remember { mutableStateOf(existing?.priceBdt?.toString() ?: "") }
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var active by remember { mutableStateOf(existing?.active ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "নতুন প্যাকেজ যোগ করুন" else "প্যাকেজ পরিবর্তন করুন") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("প্যাকেজের নাম *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = speed,
                        onValueChange = { speed = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Mbps *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = price,
                        onValueChange = { price = it.filter { ch -> ch.isDigit() } },
                        label = { Text("মাসিক টাকা *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("বিবরণ") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("গ্রাহকদের জন্য সক্রিয়")
                    Switch(checked = active, onCheckedChange = { active = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val s = speed.toLongOrNull() ?: 20L
                    val p = price.toLongOrNull() ?: 500L
                    if (name.isNotBlank()) {
                        onSave(name, s, p, description, active)
                    }
                },
                enabled = name.isNotBlank() && speed.isNotBlank() && price.isNotBlank()
            ) {
                Text("সংরক্ষণ")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("বাতিল")
            }
        }
    )
}
