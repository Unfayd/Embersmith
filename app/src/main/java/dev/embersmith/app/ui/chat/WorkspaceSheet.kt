package dev.embersmith.app.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.embersmith.app.data.workspace.SafWorkspaceRepository
import dev.embersmith.app.data.workspace.WorkspaceFile
import dev.embersmith.app.data.workspace.WorkspaceTypes
import dev.embersmith.app.ui.theme.EmbersmithText
import dev.embersmith.app.ui.theme.Radius
import dev.embersmith.app.ui.theme.Size
import dev.embersmith.app.ui.theme.Space
import dev.embersmith.app.ui.theme.embersmith

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceSheet(
    state: ChatUiState,
    onChooseFolder: () -> Unit,
    onChangeFolder: () -> Unit,
    onOpenAppStorage: () -> Unit,
    onOpenDirectory: (String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onCreateFile: (String) -> Unit,
    onClose: () -> Unit,
    onRefresh: () -> Unit,
    onToggleAttachment: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = embersmith
    val workspace = state.workspace
    var query by remember { mutableStateOf("") }
    var newFolderOpen by remember { mutableStateOf(false) }
    var newFileOpen by remember { mutableStateOf(false) }
    val visible = remember(workspace.files, query, workspace.directory) {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) {
            // File-manager view: only this directory's immediate children.
            workspace.files
                .filter { !it.path.contains('/') }
                .sortedWith(compareBy({ !it.directory }, { it.path.lowercase() }))
        } else {
            workspace.files
                .filter { !it.directory && it.path.lowercase().contains(needle) }
                .sortedBy { it.path.lowercase() }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        contentColor = palette.textPrimary,
        shape = RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet),
        scrimColor = Color.Black.copy(alpha = 0.5f),
        dragHandle = { SheetHandle() },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.xl)
                .padding(bottom = Space.xxl),
        ) {
            if (!workspace.open) {
                Text(
                    text = "Working directory",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.textPrimary,
                )
                Spacer(Modifier.height(Space.sm))
                Text(
                    text = "Use Android's picker for a device folder, or Embersmith storage for a private " +
                        "workspace that needs no storage permission. Inside either one you can " +
                        "browse folders, create new ones, and make any folder the working directory.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                )
                workspace.error?.let { error ->
                    Spacer(Modifier.height(Space.sm))
                    Text(text = error, style = MaterialTheme.typography.bodySmall, color = palette.negative)
                }
                Spacer(Modifier.height(Space.lg))
                Button(
                    onClick = onChooseFolder,
                    enabled = !workspace.loading,
                    shape = RoundedCornerShape(Radius.control),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent,
                    ),
                    contentPadding = PaddingValues(horizontal = Space.xl, vertical = Space.md),
                ) {
                    Text(
                        text = if (workspace.loading) "Opening…" else "Choose device folder",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Spacer(Modifier.height(Space.sm))
                TextButton(onClick = onOpenAppStorage, enabled = !workspace.loading) {
                    Text("Use Embersmith storage", color = palette.accentInk)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = workspace.name ?: "Workspace",
                            style = MaterialTheme.typography.titleLarge,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = buildString {
                                append(if (workspace.appStorage) "Embersmith storage" else "Device folder")
                                if (workspace.directory.isNotBlank()) append(" / ${workspace.directory}")
                                append(" · ${state.attachedFiles.size} attached")
                            },
                            style = EmbersmithText.metaSmall,
                            color = palette.textMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onChangeFolder,
                        enabled = !workspace.loading,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderOpen,
                            contentDescription = "Change folder",
                            tint = if (workspace.loading) palette.textMuted else palette.textSecondary,
                            modifier = Modifier.size(Size.icon),
                        )
                    }
                    IconButton(onClick = { newFolderOpen = true }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.CreateNewFolder,
                            contentDescription = "New folder",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(Size.icon),
                        )
                    }
                    IconButton(onClick = { newFileOpen = true }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.NoteAdd,
                            contentDescription = "New file",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(Size.icon),
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        enabled = !workspace.loading,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh files",
                            tint = if (workspace.loading) palette.textMuted else palette.textSecondary,
                            modifier = Modifier.size(Size.icon),
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close panel",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(Size.icon),
                        )
                    }
                }
                WorkspaceBreadcrumbs(
                    root = workspace.name ?: "Workspace",
                    directory = workspace.directory,
                    onOpen = onOpenDirectory,
                    modifier = Modifier.padding(top = Space.xs),
                )
                workspace.error?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.negative,
                        modifier = Modifier.padding(top = Space.xs),
                    )
                }
                Spacer(Modifier.height(Space.md))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radius.control))
                        .background(palette.raised)
                        .border(1.dp, palette.hairline, RoundedCornerShape(Radius.control))
                        .padding(horizontal = Space.md, vertical = Space.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(Space.sm))
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.textPrimary),
                        cursorBrush = SolidColor(palette.accent),
                        decorationBox = { inner ->
                            Box {
                                if (query.isEmpty()) {
                                    Text(
                                        text = "Search this working directory",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textMuted,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }
                Spacer(Modifier.height(Space.sm))
                if (visible.isEmpty()) {
                    Text(
                        text = if (workspace.loading) {
                            "Reading the folder…"
                        } else if (query.isNotBlank()) {
                            "No files match that search."
                        } else {
                            "This folder is empty. Create a folder or ask the model to create a file."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textMuted,
                        modifier = Modifier.padding(vertical = Space.lg),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp),
                    ) {
                        items(visible, key = { it.path }) { file ->
                            WorkspaceFileRow(
                                modifier = Modifier.animateItem(),
                                file = file,
                                attached = file.path in state.attachedSet,
                                showFullPath = query.isNotBlank(),
                                vision = state.model?.vision == true,
                                onOpen = { onOpenDirectory(file.path) },
                                onToggle = { onToggleAttachment(file.path) },
                            )
                        }
                    }
                }
                Text(
                    text = "Tap a folder or a path above to change the working directory. File tools and " +
                        "diffs use paths relative to it.",
                    style = EmbersmithText.metaSmall,
                    color = palette.textMuted,
                    modifier = Modifier.padding(top = Space.sm),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = onClose,
                        contentPadding = PaddingValues(horizontal = Space.sm, vertical = Space.xs),
                    ) {
                        Text(
                            text = "Stop using this folder",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textMuted,
                        )
                    }
                }
                HorizontalDivider(color = palette.hairline, modifier = Modifier.padding(bottom = Space.md))
            }

            BuildCommandRow()
        }
    }

    if (newFolderOpen) {
        NewFolderDialog(
            onDismiss = { newFolderOpen = false },
            onConfirm = { name ->
                onCreateFolder(name)
                newFolderOpen = false
            },
        )
    }

    if (newFileOpen) {
        NewFileDialog(
            onDismiss = { newFileOpen = false },
            onConfirm = { path ->
                onCreateFile(path)
                newFileOpen = false
            },
        )
    }
}

@Composable
private fun WorkspaceFileRow(
    modifier: Modifier = Modifier,
    file: WorkspaceFile,
    attached: Boolean,
    showFullPath: Boolean,
    vision: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
) {
    val palette = embersmith
    val imageBlocked = file.image && !vision

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.keycap))
            .clickable(
                onClickLabel = when {
                    file.directory -> "Open as working directory"
                    imageBlocked -> null
                    attached -> "Detach file"
                    else -> "Attach file"
                },
                onClick = if (file.directory) onOpen else onToggle,
            )
            .padding(horizontal = Space.xs, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (file.directory) {
            Icon(
                imageVector = Icons.Outlined.Folder,
                contentDescription = null,
                tint = palette.accentInk,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(Space.sm))
            Text(
                text = file.path,
                style = EmbersmithText.meta,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(16.dp),
            )
        } else {
            Checkbox(
                checked = attached,
                onCheckedChange = { if (!imageBlocked) onToggle() },
                enabled = !imageBlocked,
                modifier = Modifier.size(32.dp),
                colors = CheckboxDefaults.colors(
                    checkedColor = palette.accent,
                    uncheckedColor = palette.textMuted,
                    checkmarkColor = palette.onAccent,
                ),
            )
            Spacer(Modifier.width(Space.xs))
            if (file.image) {
                Icon(
                    imageVector = Icons.Outlined.Image,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(Space.xs))
            }
            Text(
                text = if (showFullPath) file.path else file.path.substringAfterLast('/'),
                style = EmbersmithText.meta,
                color = if (attached) palette.textPrimary else palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (imageBlocked) {
                Text(text = "Needs vision", style = EmbersmithText.metaSmall, color = palette.textMuted)
            }
        }
    }
}

@Composable
private fun WorkspaceBreadcrumbs(
    root: String,
    directory: String,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = embersmith
    val segments = remember(directory) { directory.split('/').filter { it.isNotBlank() } }
    val scroll = rememberScrollState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scroll),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BreadcrumbSegment(
            label = root,
            current = segments.isEmpty(),
            onClick = { onOpen("/") },
        )
        segments.forEachIndexed { index, segment ->
            Text(
                text = "/",
                style = EmbersmithText.metaSmall,
                color = palette.textMuted,
                modifier = Modifier.padding(horizontal = Space.xxs),
            )
            BreadcrumbSegment(
                label = segment,
                current = index == segments.lastIndex,
                onClick = { onOpen("/" + segments.take(index + 1).joinToString("/")) },
            )
        }
    }
}

@Composable
private fun BreadcrumbSegment(
    label: String,
    current: Boolean,
    onClick: () -> Unit,
) {
    val palette = embersmith
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = if (current) palette.textPrimary else palette.accentInk,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(Radius.keycap))
            .clickable(enabled = !current, onClick = onClick)
            .padding(horizontal = Space.xs, vertical = Space.xxs),
    )
}

@Composable
private fun NewFolderDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val palette = embersmith
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        title = { Text("New folder", style = MaterialTheme.typography.titleLarge) },
        text = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radius.control))
                    .background(palette.raised)
                    .border(1.dp, palette.hairline, RoundedCornerShape(Radius.control))
                    .padding(horizontal = Space.md, vertical = Space.sm),
            ) {
                BasicTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.textPrimary),
                    cursorBrush = SolidColor(palette.accent),
                    decorationBox = { inner ->
                        Box {
                            if (name.isEmpty()) {
                                Text("Folder name", style = MaterialTheme.typography.bodyMedium, color = palette.textMuted)
                            }
                            inner()
                        }
                    },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) {
                Text("Create", color = palette.accentInk)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = palette.textSecondary) }
        },
    )
}

@Composable
private fun NewFileDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val palette = embersmith
    var name by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(WorkspaceTypes.COMMON_TYPES.first()) }
    var customMode by remember { mutableStateOf(false) }
    var customExtension by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    val extension = if (customMode) customExtension.trim().removePrefix(".") else selected.extension
    val path = WorkspaceTypes.pathWithExtension(name, extension)
    val safePath = path.isNotBlank() && SafWorkspaceRepository.safeRelativePath(path)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        title = { Text("New file", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radius.control))
                        .background(palette.raised)
                        .border(1.dp, palette.hairline, RoundedCornerShape(Radius.control))
                        .padding(horizontal = Space.md, vertical = Space.sm),
                ) {
                    BasicTextField(
                        value = name,
                        onValueChange = { name = it.take(120) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.textPrimary),
                        cursorBrush = SolidColor(palette.accent),
                        decorationBox = { inner ->
                            Box {
                                if (name.isEmpty()) {
                                    Text(
                                        "File name, like notes or src/util.py",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textMuted,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }
                Spacer(Modifier.height(Space.md))
                Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Radius.control))
                            .background(palette.raised)
                            .border(1.dp, palette.hairline, RoundedCornerShape(Radius.control))
                            .clickable { menuOpen = true }
                            .padding(horizontal = Space.md, vertical = Space.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (customMode) {
                                "Custom extension"
                            } else {
                                selected.displayName
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Outlined.ExpandMore,
                            contentDescription = "Choose file type",
                            tint = palette.textMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = palette.surface,
                    ) {
                        WorkspaceTypes.COMMON_TYPES.forEach { type ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = type.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textPrimary,
                                    )
                                },
                                onClick = {
                                    selected = type
                                    customMode = false
                                    menuOpen = false
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Custom extension…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.accentInk,
                                )
                            },
                            onClick = {
                                customMode = true
                                menuOpen = false
                            },
                        )
                    }
                }
                AnimatedVisibility(visible = customMode) {
                    Column {
                        Spacer(Modifier.height(Space.sm))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(Radius.control))
                                .background(palette.raised)
                                .border(1.dp, palette.hairline, RoundedCornerShape(Radius.control))
                                .padding(horizontal = Space.md, vertical = Space.sm),
                        ) {
                            BasicTextField(
                                value = customExtension,
                                onValueChange = { value ->
                                    customExtension = value.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(16)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.textPrimary),
                                cursorBrush = SolidColor(palette.accent),
                                decorationBox = { inner ->
                                    Box {
                                        if (customExtension.isEmpty()) {
                                            Text(
                                                "Extension, like py or html",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = palette.textMuted,
                                            )
                                        }
                                        inner()
                                    }
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(Space.sm))
                Text(
                    text = when {
                        path.isBlank() -> "Pick a name and a type."
                        !safePath -> "Use a relative path inside the working directory (no '..')."
                        else -> "Creates $path"
                    },
                    style = EmbersmithText.metaSmall,
                    color = if (path.isNotBlank() && !safePath) palette.negative else palette.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(path) },
                enabled = safePath && name.isNotBlank() && extension.isNotBlank(),
            ) {
                Text("Create", color = palette.accentInk)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = palette.textSecondary) }
        },
    )
}

@Composable
private fun BuildCommandRow() {
    val palette = embersmith
    val command = "./gradlew assembleDebug"

    Column(Modifier.fillMaxWidth()) {
        Text(text = "Build command", style = EmbersmithText.metaSmall, color = palette.textMuted)
        Spacer(Modifier.height(Space.xs))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.control))
                .background(palette.raised)
                .border(1.dp, palette.hairline, RoundedCornerShape(Radius.control))
                .padding(start = Space.md, end = Space.xs, top = Space.xxs, bottom = Space.xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = command,
                style = EmbersmithText.code,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f),
            )
            CopyAction(
                text = command,
                tint = palette.accentInk,
                label = "Copy",
                copiedLabel = "Copied",
                contentPadding = PaddingValues(horizontal = Space.sm, vertical = Space.xs),
            )
        }
    }
}
