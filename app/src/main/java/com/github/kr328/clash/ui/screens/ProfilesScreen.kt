package com.github.kr328.clash.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.kr328.clash.R
import com.github.kr328.clash.service.data.ClashProfileEntity
import com.github.kr328.clash.viewmodel.ProfilesViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilesScreen(paddingValues: androidx.compose.foundation.layout.PaddingValues) {
    val viewModel: ProfilesViewModel = viewModel()
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showEditUrlDialog by remember { mutableStateOf(false) }
    var showViewUrlDialog by remember { mutableStateOf(false) }
    var showViewConfigDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<ClashProfileEntity?>(null) }
    var newProfileName by remember { mutableStateOf("") }
    var newProfileUrl by remember { mutableStateOf("") }
    val scrollBehavior = MiuixScrollBehavior()

    LaunchedEffect(Unit) {
        viewModel.startObserving()
    }

    Scaffold(
        modifier = Modifier.padding(bottom = paddingValues.calculateBottomPadding()),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = stringResource(id = R.string.clash_profiles),
                largeTitle = stringResource(id = R.string.clash_profiles),
                scrollBehavior = scrollBehavior
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true }
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(id = R.string.clash_new_profile),
                    fontSize = 14.sp
                )
            }
        }
    ) { innerPadding ->
        if (!viewModel.isServiceConnected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Service connecting...",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 20.dp)
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    bottom = 100.dp
                ),
                content = {
                    items(viewModel.profiles) { profile ->
                        ProfileCard(
                            profile = profile,
                            onClick = { viewModel.selectProfile(profile) },
                            onDelete = { viewModel.removeProfile(profile) },
                            onEdit = {
                                editingProfile = profile
                                newProfileName = profile.name
                                showEditDialog = true
                            },
                            onViewUrl = {
                                editingProfile = profile
                                newProfileUrl = ClashProfileEntity.getUrl(profile.token)
                                showEditUrlDialog = true
                            },
                            onViewConfig = {
                                editingProfile = profile
                                showViewConfigDialog = true
                            },
                            onRefresh = { viewModel.refreshProfile(context, profile) }
                        )
                    }
                }
            )
        }
    }

    if (showAddDialog) {
        AddProfileDialog(
            viewModel = viewModel,
            onDismiss = {
                showAddDialog = false
                viewModel.resetImportStatus()
            }
        )
    }

    if (showEditDialog && editingProfile != null) {
        EditProfileDialog(
            profile = editingProfile!!,
            initialName = newProfileName,
            onNameChange = { newProfileName = it },
            onConfirm = {
                viewModel.updateProfileName(editingProfile!!.id, newProfileName)
                showEditDialog = false
                editingProfile = null
            },
            onDismiss = {
                showEditDialog = false
                editingProfile = null
            }
        )
    }

    if (showEditUrlDialog && editingProfile != null) {
        EditUrlDialog(
            profile = editingProfile!!,
            initialUrl = newProfileUrl,
            onUrlChange = { newProfileUrl = it },
            onConfirm = {
                viewModel.updateProfileToken(editingProfile!!.id, ClashProfileEntity.urlToken(newProfileUrl))
                showEditUrlDialog = false
                editingProfile = null
            },
            onDismiss = {
                showEditUrlDialog = false
                editingProfile = null
            }
        )
    }

    if (showViewConfigDialog && editingProfile != null) {
        ViewConfigDialog(
            profile = editingProfile!!,
            onDismiss = {
                showViewConfigDialog = false
                editingProfile = null
            }
        )
    }

    LaunchedEffect(viewModel.importStatus) {
        when (viewModel.importStatus) {
            ProfilesViewModel.ImportStatus.Success -> {
                showAddDialog = false
                viewModel.resetImportStatus()
            }
            ProfilesViewModel.ImportStatus.Error -> {
                Toast.makeText(context, viewModel.importMessage, Toast.LENGTH_LONG).show()
                viewModel.resetImportStatus()
            }
            else -> {}
        }
    }
}

fun formatTime(timestamp: Long): String {
    if (timestamp == 0L) return ""
    val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    return sdf.format(Date(timestamp))
}

fun formatExpireTime(timestamp: Long): String {
    return try {
        val date = java.util.Date(timestamp * 1000)
        val format = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
        "到期: ${format.format(date)}"
    } catch (_: Exception) {
        ""
    }
}

fun formatTraffic(used: Long, total: Long): String {
    return try {
        val usedStr = if (used >= 1024 * 1024 * 1024) {
            "%.2f GB".format(used.toDouble() / (1024 * 1024 * 1024))
        } else if (used >= 1024 * 1024) {
            "%.2f MB".format(used.toDouble() / (1024 * 1024))
        } else if (used >= 1024) {
            "%.2f KB".format(used.toDouble() / 1024)
        } else {
            "$used B"
        }
        val totalStr = if (total >= 1024 * 1024 * 1024) {
            "%.2f GB".format(total.toDouble() / (1024 * 1024 * 1024))
        } else if (total >= 1024 * 1024) {
            "%.2f MB".format(total.toDouble() / (1024 * 1024))
        } else if (total >= 1024) {
            "%.2f KB".format(total.toDouble() / 1024)
        } else {
            "$total B"
        }
        "$usedStr / $totalStr"
    } catch (_: Exception) {
        ""
    }
}

@Composable
fun ProfileCard(
    profile: ClashProfileEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    onViewUrl: () -> Unit,
    onViewConfig: () -> Unit,
    onRefresh: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val isUrl = ClashProfileEntity.isUrlToken(profile.token)

    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = if (isUrl) Icons.Default.Cloud else Icons.Default.Description,
                    contentDescription = null,
                    tint = if (profile.active)
                        MaterialTheme.colorScheme.secondary
                    else
                        MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.weight(1f))
                IconButton(
                    onClick = { expanded = true },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.clash_profile_edit)) },
                            onClick = {
                                expanded = false
                                onEdit()
                            },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) }
                        )
                        if (isUrl) {
                            DropdownMenuItem(
                                text = { Text(stringResource(id = R.string.clash_profile_edit_url)) },
                                onClick = {
                                    expanded = false
                                    onViewUrl()
                                },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.clash_profile_view_config)) },
                            onClick = {
                                expanded = false
                                onViewConfig()
                            },
                            leadingIcon = { Icon(Icons.Default.Description, contentDescription = null) }
                        )
                        if (isUrl) {
                            DropdownMenuItem(
                                text = { Text(stringResource(id = R.string.clash_profile_refresh)) },
                                onClick = {
                                    expanded = false
                                    onRefresh()
                                },
                                leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.clash_profile_remove)) },
                            onClick = {
                                expanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = profile.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(4.dp))
            val lastUpdate = formatTime(profile.lastUpdate)
            if (lastUpdate.isNotEmpty()) {
                Text(
                    text = lastUpdate,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = stringResource(id = R.string.clash_import_from_file),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (profile.expireTime > 0 || profile.totalTraffic > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                Column {
                    if (profile.expireTime > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = formatExpireTime(profile.expireTime),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (profile.totalTraffic > 0) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.BarChart,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = formatTraffic(profile.usedTraffic, profile.totalTraffic),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (profile.active) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.FileDownload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(id = R.string.selected),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileDialog(
    profile: ClashProfileEntity,
    initialName: String,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(id = R.string.clash_profile_edit)) },
        text = {
            Column {
                OutlinedTextField(
                    value = initialName,
                    onValueChange = onNameChange,
                    label = { Text(stringResource(id = R.string.clash_profile_name)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = initialName.isNotBlank()
            ) {
                Text(text = stringResource(id = android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(id = android.R.string.cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditUrlDialog(
    profile: ClashProfileEntity,
    initialUrl: String,
    onUrlChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(id = R.string.clash_profile_edit_url)) },
        text = {
            Column {
                OutlinedTextField(
                    value = initialUrl,
                    onValueChange = onUrlChange,
                    label = { Text(stringResource(id = R.string.clash_profile_url)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = initialUrl.isNotBlank()
            ) {
                Text(text = stringResource(id = android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(id = android.R.string.cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewConfigDialog(
    profile: ClashProfileEntity,
    onDismiss: () -> Unit
) {
    var isEditing by remember { mutableStateOf(false) }
    var editedContent by remember { mutableStateOf("") }
    val context = LocalContext.current
    
    val configContent = remember {
        try {
            val content = File(profile.file).readText()
            editedContent = content
            content
        } catch (_: Exception) {
            "Unable to read config file"
        }
    }
    
    val saveConfig = {
        try {
            File(profile.file).writeText(editedContent)
            android.widget.Toast.makeText(context, "Config saved", android.widget.Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            android.widget.Toast.makeText(context, "Failed to save config", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(id = if (isEditing) R.string.clash_profile_edit_config else R.string.clash_profile_view_config)) },
        text = {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.fillMaxWidth().height(300.dp)
            ) {
                if (isEditing) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = editedContent,
                        onValueChange = { editedContent = it },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        textStyle = androidx.compose.material3.MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                    )
                } else {
                    androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.weight(1f)) {
                        item {
                            Text(
                                text = configContent,
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (isEditing) {
                TextButton(
                    onClick = {
                        saveConfig()
                        isEditing = false
                        onDismiss()
                    }
                ) {
                    Text(text = stringResource(id = android.R.string.ok))
                }
            } else {
                TextButton(onClick = { isEditing = true }) {
                    Text(text = stringResource(id = R.string.clash_profile_edit))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                isEditing = false
                onDismiss()
            }) {
                Text(text = stringResource(id = android.R.string.cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddProfileDialog(
    viewModel: ProfilesViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("url") } // "url" or "file"
    var fileUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var fileName by remember { mutableStateOf("") }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            fileUri = it
            val cursor = context.contentResolver.query(it, null, null, null, null)
            cursor?.use {
                val nameIndex = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0 && it.moveToFirst()) {
                    fileName = it.getString(nameIndex)
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(id = R.string.clash_new_profile)) },
        text = {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    RadioButton(
                        selected = selectedType == "url",
                        onClick = { selectedType = "url" }
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(id = R.string.clash_new_profile_url_title))
                    Spacer(modifier = Modifier.width(16.dp))
                    RadioButton(
                        selected = selectedType == "file",
                        onClick = { selectedType = "file" }
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(id = R.string.clash_new_profile_file_title))
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(id = R.string.clash_profile_name)) },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                if (selectedType == "url") {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(stringResource(id = R.string.clash_profile_url)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = fileName,
                            onValueChange = {},
                            label = { Text(stringResource(id = R.string.clash_profile_file)) },
                            readOnly = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(onClick = { filePickerLauncher.launch(arrayOf("*/*")) }) {
                            Text(stringResource(id = R.string.clash_import_from_file))
                        }
                    }
                }

                if (viewModel.importStatus == ProfilesViewModel.ImportStatus.Importing) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(id = R.string.clash_profile_updating),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (selectedType == "url") {
                        viewModel.importFromUrl(context, name, url)
                    } else {
                        fileUri?.let { viewModel.importFromFile(context, name, it) }
                    }
                },
                enabled = viewModel.importStatus != ProfilesViewModel.ImportStatus.Importing
            ) {
                Text(text = stringResource(id = android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = viewModel.importStatus != ProfilesViewModel.ImportStatus.Importing
            ) {
                Text(text = stringResource(id = android.R.string.cancel))
            }
        }
    )
}