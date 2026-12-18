package dev.embersmith.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.embersmith.app.data.model.ModelCatalog
import dev.embersmith.app.data.model.ModelRef
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.ui.theme.EmbersmithText
import dev.embersmith.app.ui.theme.Radius
import dev.embersmith.app.ui.theme.Size
import dev.embersmith.app.ui.theme.Space
import dev.embersmith.app.ui.theme.embersmith

/**
 * The model rail, expanded: every provider grouped with its cost note, the current list
 * (curated merged with the last refresh) and a per-provider refresh from the saved key.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSwitcherSheet(
    state: ChatUiState,
    onPick: (ModelRef) -> Unit,
    onRefresh: (ProviderId) -> Unit,
    onRefreshAll: () -> Unit,
    onDismissError: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = embersmith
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
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.xl)
                .padding(bottom = Space.xxl),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Choose model",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                if (state.configuredProviders.isNotEmpty()) {
                    val refreshing = state.refreshingProviders.isNotEmpty()
                    TextButton(
                        onClick = onRefreshAll,
                        enabled = !refreshing,
                    ) {
                        Text(
                            text = if (refreshing) "Refreshing…" else "Refresh all",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (refreshing) palette.textMuted else palette.accentInk,
                        )
                    }
                }
            }

            state.modelError?.let { error ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Space.sm)
                        .clip(RoundedCornerShape(Radius.control))
                        .background(palette.negative.copy(alpha = 0.12f))
                        .padding(start = Space.md, end = Space.xs, top = Space.xs, bottom = Space.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismissError) {
                        Text("Dismiss", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                    }
                }
            }

            ProviderId.entries.forEachIndexed { index, provider ->
                if (index > 0) {
                    HorizontalDivider(
                        color = palette.hairline,
                        modifier = Modifier.padding(vertical = Space.md),
                    )
                }
                val configured = provider in state.configuredProviders
                val refreshing = provider in state.refreshingProviders
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Space.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = provider.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (configured) palette.textPrimary else palette.textMuted,
                            )
                            if (!configured) {
                                Spacer(Modifier.width(Space.sm))
                                Text(
                                    text = "No key",
                                    style = EmbersmithText.metaSmall,
                                    color = palette.textMuted,
                                )
                            }
                        }
                        Text(
                            text = provider.quotaNote,
                            style = EmbersmithText.metaSmall,
                            color = palette.textMuted,
                        )
                    }
                    if (refreshing) {
                        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = palette.accent,
                            )
                        }
                    } else {
                        IconButton(
                            onClick = { onRefresh(provider) },
                            enabled = configured,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Refresh ${provider.label} models",
                                tint = if (configured) palette.textSecondary else palette.hairline,
                                modifier = Modifier.size(Size.icon),
                            )
                        }
                    }
                }
                if (!configured) {
                    Text(
                        text = "Add a key in Settings to use these models.",
                        style = EmbersmithText.metaSmall,
                        color = palette.textMuted,
                        modifier = Modifier.padding(top = Space.xs, bottom = Space.xs),
                    )
                }
                val models = state.models[provider] ?: ModelCatalog.byProvider[provider].orEmpty()
                models.forEach { model ->
                    val selected = state.model?.provider == model.provider && state.model?.id == model.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = Space.xxs)
                            .clip(RoundedCornerShape(Radius.control))
                            .selectable(
                                selected = selected,
                                enabled = configured,
                                role = Role.RadioButton,
                                onClick = { onPick(model) },
                            )
                            .padding(vertical = Space.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = null,
                            enabled = configured,
                            colors = RadioButtonDefaults.colors(
                                selectedColor = palette.accent,
                                unselectedColor = palette.textMuted,
                                disabledSelectedColor = palette.textMuted,
                                disabledUnselectedColor = palette.hairline,
                            ),
                        )
                        Spacer(Modifier.width(Space.sm))
                        Text(
                            text = model.label,
                            style = EmbersmithText.code,
                            color = if (configured) palette.textPrimary else palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (model.vision) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(Radius.keycap))
                                    .border(1.dp, palette.hairline, RoundedCornerShape(Radius.keycap))
                                    .padding(horizontal = Space.sm, vertical = Space.xxs),
                            ) {
                                Text(text = "Vision", style = EmbersmithText.metaSmall, color = palette.textSecondary)
                            }
                            Spacer(Modifier.width(Space.sm))
                        }
                        if (selected) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(Radius.keycap))
                                    .background(palette.accent.copy(alpha = 0.16f))
                                    .padding(horizontal = Space.sm, vertical = Space.xxs),
                            ) {
                                Text(
                                    text = "Active",
                                    style = EmbersmithText.metaSmall,
                                    color = palette.accentInk,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SheetHandle() {
    Box(
        Modifier
            .padding(vertical = Space.md)
            .size(width = 32.dp, height = 4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(embersmith.hairline),
    )
}
