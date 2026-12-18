package dev.embersmith.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.embersmith.app.data.chat.SessionSummary
import dev.embersmith.app.ui.theme.EmbersmithText
import dev.embersmith.app.ui.theme.Radius
import dev.embersmith.app.ui.theme.Size
import dev.embersmith.app.ui.theme.Space
import dev.embersmith.app.ui.theme.embersmith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun SessionDrawer(
    state: ChatUiState,
    onNewSession: () -> Unit,
    onOpenSession: (String) -> Unit,
    onRename: (SessionSummary) -> Unit,
    onDelete: (SessionSummary) -> Unit,
    onExport: (String) -> Unit,
) {
    val palette = embersmith
    var query by remember { mutableStateOf("") }
    val sessions = remember(state.sessions, query) {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) {
            state.sessions
        } else {
            state.sessions.filter {
                it.title.lowercase().contains(needle) || it.preview.lowercase().contains(needle)
            }
        }
    }

    Column(
        Modifier
            .fillMaxHeight()
            .width(316.dp)
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Space.xl, end = Space.sm, top = Space.lg, bottom = Space.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Sessions",
                style = MaterialTheme.typography.titleLarge,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onNewSession, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Outlined.AddComment,
                    contentDescription = "New session",
                    tint = palette.accentInk,
                    modifier = Modifier.size(Size.icon),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.lg)
                .padding(bottom = Space.md)
                .clip(RoundedCornerShape(Radius.control))
                .background(palette.surface)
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
                                text = "Search sessions",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textMuted,
                            )
                        }
                        inner()
                    }
                },
            )
        }

        if (sessions.isEmpty()) {
            Text(
                text = if (state.sessions.isEmpty()) {
                    "No saved sessions yet. Your first ask starts one."
                } else {
                    "No sessions match that search."
                },
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted,
                modifier = Modifier.padding(horizontal = Space.xl, vertical = Space.lg),
            )
        } else {
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                items(sessions, key = { it.id }) { session ->
                    SessionRow(
                        session = session,
                        active = session.id == state.sessionId,
                        onClick = { onOpenSession(session.id) },
                        onRename = { onRename(session) },
                        onDelete = { onDelete(session) },
                        onExport = { onExport(session.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionRow(
    session: SessionSummary,
    active: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
) {
    val palette = embersmith
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.sm, vertical = Space.xxs)
            .clip(RoundedCornerShape(Radius.control))
            .background(if (active) palette.raised else palette.background)
            .clickable(onClick = onClick)
            .padding(start = Space.md, end = Space.xxs, top = Space.sm, bottom = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (active) {
                    Box(
                        Modifier
                            .size(Size.dot)
                            .clip(CircleShape)
                            .background(palette.accent),
                    )
                    Spacer(Modifier.width(Space.sm))
                }
                Text(
                    text = session.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textPrimary,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(Space.xxs))
            Text(
                text = "${session.messageCount} messages · ${formatSessionTime(session.updatedAt)}",
                style = EmbersmithText.metaSmall,
                color = palette.textMuted,
            )
            if (session.preview.isNotBlank()) {
                Text(
                    text = session.preview,
                    style = EmbersmithText.metaSmall,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = "Session actions",
                    tint = palette.textMuted,
                    modifier = Modifier.size(Size.icon),
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = palette.surface,
            ) {
                DropdownMenuItem(
                    text = { Text("Rename", color = palette.textPrimary) },
                    onClick = {
                        menuOpen = false
                        onRename()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Export as Markdown", color = palette.textPrimary) },
                    onClick = {
                        menuOpen = false
                        onExport()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Delete", color = palette.negative) },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}

@Composable
fun RenameSessionDialog(
    initialTitle: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val palette = embersmith
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        title = { Text("Rename session", style = MaterialTheme.typography.titleLarge) },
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
                        value = title,
                        onValueChange = { title = it.take(80) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.textPrimary),
                        cursorBrush = SolidColor(palette.accent),
                        decorationBox = { inner ->
                            Box {
                                if (title.isEmpty()) {
                                    Text(
                                        text = "Leave empty to use the first ask",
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
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(title) }) {
                Text("Save", color = palette.accentInk)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.textSecondary)
            }
        },
    )
}

@Composable
fun DeleteSessionDialog(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val palette = embersmith
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        title = { Text("Delete session?", style = MaterialTheme.typography.titleLarge) },
        text = {
            Text(
                text = "\"$title\" will be removed from this device. This cannot be undone.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete", color = palette.negative)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.textSecondary)
            }
        },
    )
}

private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")

internal fun formatSessionTime(epochMillis: Long): String {
    val zone = ZoneId.systemDefault()
    val time = Instant.ofEpochMilli(epochMillis).atZone(zone)
    return if (time.toLocalDate() == LocalDate.now(zone)) {
        time.format(TIME_FORMAT)
    } else {
        time.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))
    }
}
