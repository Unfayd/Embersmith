package dev.embersmith.app.ui.chat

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.embersmith.app.data.workspace.DiffHunk
import dev.embersmith.app.data.workspace.FileDiff
import dev.embersmith.app.ui.theme.EmbersmithText
import dev.embersmith.app.ui.theme.JetBrainsMono
import dev.embersmith.app.ui.theme.Radius
import dev.embersmith.app.ui.theme.Space
import dev.embersmith.app.ui.theme.embersmith

/** One fenced `diff` block: a reviewable card per touched file with per-hunk decisions. */
@Composable
fun DiffBlock(
    messageId: String,
    diffs: List<FileDiff>,
    state: ChatUiState,
    callbacks: MessageCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.md)) {
        diffs.forEach { file ->
            DiffCard(
                messageId = messageId,
                file = file,
                state = state,
                callbacks = callbacks,
            )
        }
    }
}

@Composable
private fun DiffCard(
    messageId: String,
    file: FileDiff,
    state: ChatUiState,
    callbacks: MessageCallbacks,
) {
    val palette = embersmith
    val path = file.path
    val applied = path?.let { state.appliedFor(messageId, it) }
    val key = path?.let { ChatViewModel.appliedKey(messageId, it) }
    val busy = key != null && key in state.diffBusy
    val canWrite = path != null && state.workspace.open

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.card))
            .background(palette.surface)
            .border(1.dp, palette.hairline, RoundedCornerShape(Radius.card)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.lg, vertical = Space.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = path ?: "Diff",
                    style = EmbersmithText.code,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val label = when {
                    file.isNew -> "New file"
                    file.isDelete -> "Delete file"
                    else -> "Modified"
                }
                Text(
                    text = "$label · +${file.additions} −${file.removals}",
                    style = EmbersmithText.metaSmall,
                    color = palette.textMuted,
                )
            }
            if (!file.isDelete && file.hunks.isNotEmpty() && path != null) {
                TextButton(
                    onClick = { callbacks.onApproveAll(messageId, file) },
                    contentPadding = PaddingValues(horizontal = Space.sm, vertical = Space.xs),
                ) {
                    Text(
                        text = "Approve all",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accentInk,
                    )
                }
            }
        }

        file.hunks.forEachIndexed { index, hunk ->
            val decision = path?.let { state.decisionFor(messageId, it, index) }
            HunkBlock(
                index = index,
                hunk = hunk,
                decision = decision,
                onDecide = { accepted ->
                    if (path != null) callbacks.onDecideHunk(messageId, path, index, accepted)
                },
            )
        }

        if (applied != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.lg, vertical = Space.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.sm),
            ) {
                Text(
                    text = "Applied",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.positive,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { if (path != null) callbacks.onUndoDiff(messageId, path) },
                    contentPadding = PaddingValues(horizontal = Space.sm, vertical = Space.xs),
                ) {
                    Text(
                        text = "Undo",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accentInk,
                    )
                }
            }
        } else if (path != null && file.applicable) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Space.lg, end = Space.xs, bottom = Space.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!state.workspace.open) {
                    Text(
                        text = "Open a workspace folder to apply",
                        style = EmbersmithText.metaSmall,
                        color = palette.textMuted,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                TextButton(
                    onClick = { callbacks.onApplyDiff(messageId, file) },
                    enabled = canWrite && !busy,
                    contentPadding = PaddingValues(horizontal = Space.md, vertical = Space.xs),
                ) {
                    Text(
                        text = when {
                            busy -> "Applying…"
                            file.isDelete -> "Delete file"
                            else -> "Apply"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (canWrite && !busy) palette.accentInk else palette.textMuted,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        } else if (path != null) {
            Text(
                text = "No hunks to apply",
                style = EmbersmithText.metaSmall,
                color = palette.textMuted,
                modifier = Modifier.padding(start = Space.lg, bottom = Space.md),
            )
        }
    }
}

@Composable
private fun HunkBlock(
    index: Int,
    hunk: DiffHunk,
    decision: Boolean?,
    onDecide: (Boolean) -> Unit,
) {
    val palette = embersmith
    val border = when (decision) {
        true -> palette.positive.copy(alpha = 0.6f)
        false -> palette.negative.copy(alpha = 0.6f)
        null -> palette.hairline
    }
    val body = remember(hunk, palette) {
        buildAnnotatedString {
            hunk.lines.forEachIndexed { lineIndex, line ->
                val tint = when {
                    line.isAddition -> palette.positive
                    line.isRemoval -> palette.negative
                    else -> palette.textSecondary
                }
                val marker = when {
                    line.isAddition -> "+"
                    line.isRemoval -> "-"
                    else -> " "
                }
                withStyle(SpanStyle(background = tint.copy(alpha = 0.14f))) {
                    withStyle(SpanStyle(color = tint)) {
                        append("$marker")
                    }
                    append(line.text)
                }
                if (lineIndex != hunk.lines.lastIndex) append("\n")
            }
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.md)
            .padding(bottom = Space.sm)
            .clip(RoundedCornerShape(Radius.control))
            .border(1.dp, border, RoundedCornerShape(Radius.control)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.raised.copy(alpha = 0.5f))
                .padding(start = Space.md, end = Space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Hunk ${index + 1}",
                style = EmbersmithText.metaSmall,
                color = if (decision == true) palette.positive else if (decision == false) palette.negative else palette.textMuted,
                modifier = Modifier.weight(1f),
            )
            DecisionButton(
                label = "Approve",
                active = decision == true,
                activeColor = palette.positive,
                onClick = { onDecide(true) },
            )
            DecisionButton(
                label = "Reject",
                active = decision == false,
                activeColor = palette.negative,
                onClick = { onDecide(false) },
            )
        }
        SelectionContainer {
            Text(
                text = body,
                style = EmbersmithText.code.copy(fontFamily = JetBrainsMono),
                color = palette.textPrimary,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = Space.md, vertical = Space.sm),
            )
        }
    }
}

@Composable
private fun DecisionButton(
    label: String,
    active: Boolean,
    activeColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    val palette = embersmith
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(Radius.keycap))
            .background(if (active) activeColor.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = Space.sm, vertical = Space.xs),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) activeColor else palette.textMuted,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
