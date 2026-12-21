package com.github.kr328.clash.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.kr328.clash.R
import com.github.kr328.clash.service.data.ClashProfileEntity
import com.github.kr328.clash.ui.components.GlassActionButton
import com.github.kr328.clash.ui.components.GlassIconButtonNoBackdrop
import com.github.kr328.clash.ui.components.GlassPage
import com.github.kr328.clash.viewmodel.ProfilesViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.RadioButton as MiuixRadioButton
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProfilesScreen(
    backdrop: LayerBackdrop,
    bottomInset: Dp,
) {
    val viewModel: ProfilesViewModel = viewModel()
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()

    var showAddDialog by remember { mutableStateOf(false) }
    var showEditNameDialog by remember { mutableStateOf(false) }
    var showEditUrlDialog by remember { mutableStateOf(false) }
    var showViewConfigDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ClashProfileEntity?>(null) }
    var editingProfile by remember { mutableStateOf<ClashProfileEntity?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.startObserving()
    }

    LaunchedEffect(viewModel.noticeMessage) {
        viewModel.noticeMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearNotice()
        }
    }
    LaunchedEffect(viewModel.errorMessage) {
        viewModel.errorMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.clearError()
        }
    }
    LaunchedEffect(viewModel.importStatus) {
        if (viewModel.importStatus == ProfilesViewModel.ImportStatus.Success) {
            showAddDialog = false
            viewModel.resetImportStatus()
        }
    }

    GlassPage(
        title = stringResource(id = R.string.clash_profiles),
        largeTitle = stringResource(id = R.string.clash_profiles),
        subtitle = stringResource(R.string.profiles_count, viewModel.profiles.size),
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        floatingActionButtonBottomPadding = bottomInset,
        floatingActionButton = {
            GlassActionButton(
                text = stringResource(id = R.string.clash_new_profile),
                onClick = { showAddDialog = true },
                backdrop = backdrop,
                modifier = Modifier
                    .fillMaxWidth(),
                icon = Icons.Default.Add,
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier.fillMaxSize(),
        ) {
            when {
                !viewModel.isServiceConnected -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = innerPadding.calculateTopPadding())
                        .padding(horizontal = 32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                    Text(
                        text = stringResource(R.string.profiles_connecting),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                }
                viewModel.profiles.isEmpty() && !viewModel.isLoading -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = innerPadding.calculateTopPadding())
                        .padding(horizontal = 32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.6f),
                        modifier = Modifier.size(64.dp),
                    )
                    Text(
                        text = stringResource(R.string.profiles_empty_title),
                        color = MiuixTheme.colorScheme.onBackground,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    Text(
                        text = stringResource(R.string.profiles_empty_hint),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 160.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        top = innerPadding.calculateTopPadding() + 8.dp,
                        end = 16.dp,
                        bottom = bottomInset + 116.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(viewModel.profiles, key = { it.id }) { profile ->
                        ProfileCard(
                            profile = profile,
                            isRefreshing = viewModel.refreshingProfileId == profile.id,
                            onClick = { viewModel.selectProfile(profile) },
                            onDelete = { deleteTarget = profile },
                            onEditName = {
                                editingProfile = profile
                                showEditNameDialog = true
                            },
                            onEditUrl = {
                                editingProfile = profile
                                showEditUrlDialog = true
                            },
                            onViewConfig = {
                                editingProfile = profile
                                showViewConfigDialog = true
                            },
                            onRefresh = { viewModel.refreshProfile(context, profile) },
                        )
                    }
                }
            }
        }
    }

    OverlayDialog(
        show = showAddDialog,
        onDismissRequest = {
            if (viewModel.importStatus != ProfilesViewModel.ImportStatus.Importing) {
                showAddDialog = false
                viewModel.resetImportStatus()
            }
        },
    ) {
        AddProfileForm(
            viewModel = viewModel,
            onDismiss = {
                showAddDialog = false
                viewModel.resetImportStatus()
            },
        )
    }

    editingProfile?.let { profile ->
        EditNameDialog(
            show = showEditNameDialog,
            profile = profile,
            onDismiss = { showEditNameDialog = false },
            onConfirm = { newName ->
                viewModel.updateProfileName(profile.id, newName)
                showEditNameDialog = false
            },
        )
        EditUrlDialog(
            show = showEditUrlDialog,
            profile = profile,
            onDismiss = { showEditUrlDialog = false },
            onConfirm = { newUrl ->
                viewModel.updateProfileUrl(context, profile, newUrl)
                showEditUrlDialog = false
            },
        )
        if (showViewConfigDialog) {
            ViewConfigDialog(
                profile = profile,
                viewModel = viewModel,
                show = showViewConfigDialog,
                onDismiss = { showViewConfigDialog = false },
            )
        }
    }

    deleteTarget?.let { profile ->
        OverlayDialog(
            show = deleteTarget != null,
            title = stringResource(R.string.clash_profile_remove),
            summary = stringResource(R.string.profile_remove_confirm, profile.name),
            onDismissRequest = { deleteTarget = null },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = stringResource(R.string.cancel),
                    onClick = { deleteTarget = null },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.remove),
                    onClick = {
                        viewModel.removeProfile(profile)
                        deleteTarget = null
                    },
                    modifier = Modifier.weight(1f),
                )
            }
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
        val date = Date(timestamp * 1000)
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        format.format(date)
    } catch (_: Exception) {
        ""
    }
}

fun formatTraffic(used: Long, total: Long): String {
    return "${formatBytes(used)} / ${formatBytes(total)}"
}

@Composable
private fun ProfileCard(
    profile: ClashProfileEntity,
    isRefreshing: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onEditName: () -> Unit,
    onEditUrl: () -> Unit,
    onViewConfig: () -> Unit,
    onRefresh: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val isUrl = ClashProfileEntity.isUrlToken(profile.token)
    val accent = if (profile.active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
    val container = if (profile.active) MiuixTheme.colorScheme.primaryContainer else MiuixTheme.colorScheme.surfaceContainer
    val foreground = if (profile.active) MiuixTheme.colorScheme.onPrimaryContainer else MiuixTheme.colorScheme.onSurfaceContainer

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = container, contentColor = foreground),
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = if (isUrl) Icons.Default.Cloud else Icons.Default.Description,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Box {
                    GlassIconButtonNoBackdrop(
                        onClick = { expanded = true },
                        icon = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.more_actions),
                    )
                    DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.clash_profile_edit)) },
                            onClick = {
                                expanded = false
                                onEditName()
                            },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                        )
                        if (isUrl) {
                            DropdownMenuItem(
                                text = { Text(stringResource(id = R.string.clash_profile_edit_url)) },
                                onClick = {
                                    expanded = false
                                    onEditUrl()
                                },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.clash_profile_view_config)) },
                            onClick = {
                                expanded = false
                                onViewConfig()
                            },
                            leadingIcon = { Icon(Icons.Default.Description, contentDescription = null) },
                        )
                        if (isUrl) {
                            DropdownMenuItem(
                                text = { Text(stringResource(id = R.string.clash_profile_refresh)) },
                                onClick = {
                                    expanded = false
                                    onRefresh()
                                },
                                leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(id = R.string.clash_profile_remove)) },
                            onClick = {
                                expanded = false
                                onDelete()
                            },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = profile.name,
                color = foreground,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (profile.lastUpdate > 0) formatTime(profile.lastUpdate) else stringResource(R.string.profile_never_updated),
                color = foreground.copy(alpha = 0.6f),
                fontSize = 12.sp,
                maxLines = 1,
            )

            if (profile.expireTime > 0 || profile.totalTraffic > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                if (profile.expireTime > 0) {
                    Text(
                        text = stringResource(R.string.profile_expires, formatExpireTime(profile.expireTime)),
                        color = foreground.copy(alpha = 0.72f),
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
                if (profile.totalTraffic > 0) {
                    Text(
                        text = formatTraffic(profile.usedTraffic, profile.totalTraffic),
                        color = foreground.copy(alpha = 0.72f),
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }

            if (profile.active) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.selected),
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun AddProfileForm(
    viewModel: ProfilesViewModel,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("url") }
    var fileUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("") }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            fileUri = it
            context.contentResolver.query(it, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0 && cursor.moveToFirst()) {
                    fileName = cursor.getString(nameIndex) ?: it.lastPathSegment ?: "config.yaml"
                }
            }
        }
    }

    val importing = viewModel.importStatus == ProfilesViewModel.ImportStatus.Importing
    val canSubmit = name.isNotBlank() && !importing && (
        if (selectedType == "url") url.isNotBlank() else fileUri != null
    )

    Text(
        text = stringResource(R.string.clash_new_profile),
        color = MiuixTheme.colorScheme.onSurface,
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(modifier = Modifier.height(12.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MiuixRadioButton(
            selected = selectedType == "url",
            onClick = { selectedType = "url" },
        )
        Text(
            text = stringResource(R.string.clash_new_profile_url_title),
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 6.dp, end = 16.dp),
        )
        MiuixRadioButton(
            selected = selectedType == "file",
            onClick = { selectedType = "file" },
        )
        Text(
            text = stringResource(R.string.clash_new_profile_file_title),
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 6.dp),
        )
    }

    Spacer(modifier = Modifier.height(8.dp))
    OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text(stringResource(id = R.string.clash_profile_name)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        enabled = !importing,
    )
    Spacer(modifier = Modifier.height(8.dp))
    if (selectedType == "url") {
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text(stringResource(id = R.string.clash_profile_url)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            enabled = !importing,
        )
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = fileName,
                onValueChange = {},
                label = { Text(stringResource(id = R.string.clash_profile_file)) },
                readOnly = true,
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(
                text = stringResource(id = R.string.import_file),
                onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                enabled = !importing,
            )
        }
    }

    if (viewModel.importStatus == ProfilesViewModel.ImportStatus.Error) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = viewModel.importMessage,
            color = MiuixTheme.colorScheme.error,
            fontSize = 13.sp,
        )
    }
    if (importing) {
        Spacer(modifier = Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(
                text = stringResource(id = R.string.clash_profile_updating),
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(
            text = stringResource(id = R.string.cancel),
            onClick = onDismiss,
            enabled = !importing,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            text = stringResource(id = R.string.import_action),
            onClick = {
                if (selectedType == "url") {
                    viewModel.importFromUrl(context, name, url)
                } else {
                    fileUri?.let { viewModel.importFromFile(context, name, it) }
                }
            },
            enabled = canSubmit,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun EditNameDialog(
    show: Boolean,
    profile: ClashProfileEntity,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(profile.id, show) { mutableStateOf(profile.name) }
    OverlayDialog(
        show = show,
        title = stringResource(R.string.clash_profile_edit),
        onDismissRequest = onDismiss,
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(id = R.string.clash_profile_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(
                text = stringResource(R.string.cancel),
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = stringResource(R.string.save),
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank(),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun EditUrlDialog(
    show: Boolean,
    profile: ClashProfileEntity,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var url by remember(profile.id, show) { mutableStateOf(ClashProfileEntity.getUrl(profile.token)) }
    OverlayDialog(
        show = show,
        title = stringResource(R.string.clash_profile_edit_url),
        onDismissRequest = onDismiss,
    ) {
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text(stringResource(id = R.string.clash_profile_url)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(
                text = stringResource(R.string.cancel),
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = stringResource(R.string.save),
                onClick = { onConfirm(url) },
                enabled = url.isNotBlank(),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ViewConfigDialog(
    profile: ClashProfileEntity,
    viewModel: ProfilesViewModel,
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var isEditing by remember { mutableStateOf(false) }
    var content by remember { mutableStateOf("") }
    var loadError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(show, profile.id) {
        if (show) {
            isEditing = false
            viewModel.readProfileConfig(profile)
                .onSuccess { content = it; loadError = null }
                .onFailure { loadError = it.message ?: "Unable to read config file" }
        }
    }

    OverlayDialog(
        show = show,
        title = stringResource(id = if (isEditing) R.string.clash_profile_edit_config else R.string.clash_profile_view_config),
        summary = profile.name,
        onDismissRequest = onDismiss,
    ) {
        val textColor = MiuixTheme.colorScheme.onSurface
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                .padding(12.dp),
        ) {
            if (loadError != null) {
                Text(
                    text = loadError ?: "",
                    color = MiuixTheme.colorScheme.error,
                    fontSize = 14.sp,
                )
            } else if (isEditing) {
                BasicTextField(
                    value = content,
                    onValueChange = { content = it },
                    modifier = Modifier.fillMaxSize(),
                    textStyle = MiuixTheme.textStyles.body2.copy(
                        color = textColor,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                    ),
                )
            } else {
                BasicTextField(
                    value = content,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    textStyle = MiuixTheme.textStyles.body2.copy(
                        color = textColor,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                    ),
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(
                text = stringResource(R.string.cancel),
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            if (loadError == null) {
                if (isEditing) {
                    TextButton(
                        text = stringResource(R.string.save),
                        onClick = {
                            viewModel.saveProfileConfig(context, profile, content) { success, message ->
                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                if (success) {
                                    isEditing = false
                                    onDismiss()
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    TextButton(
                        text = stringResource(R.string.clash_profile_edit),
                        onClick = { isEditing = true },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
