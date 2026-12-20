package dev.embersmith.app.ui.chat

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.embersmith.app.data.model.ModelBrand
import dev.embersmith.app.data.model.ModelCatalog
import dev.embersmith.app.data.model.ModelRef
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.ui.theme.EmbersmithText
import dev.embersmith.app.ui.theme.Motion
import dev.embersmith.app.ui.theme.Radius
import dev.embersmith.app.ui.theme.Size
import dev.embersmith.app.ui.theme.Space
import dev.embersmith.app.ui.theme.embersmith

/**
 * The model rail, expanded: every provider grouped with its cost note, searchable, and
 * the current list (curated merged with the last refresh) plus a per-provider refresh.
 *
 * "Show Every Model" expands everything at once; each provider also has its own row, so a
 * long OpenRouter catalog never buries the other four providers.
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
    var query by remember { mutableStateOf("") }
    var showEvery by remember { mutableStateOf(false) }
    var expandedProviders by remember { mutableStateOf(emptySet<ProviderId>()) }
    val needle = query.trim().lowercase()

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
                .heightIn(max = 660.dp)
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

            Spacer(Modifier.height(Space.md))
            ModelSearchField(
                value = query,
                onValueChange = { query = it },
            )
            Spacer(Modifier.height(Space.sm))
            ShowEveryRow(
                expanded = showEvery,
                total = state.models.values.sumOf { it.size },
                onClick = { showEvery = !showEvery },
            )

            var anyMatch = false
            ProviderId.entries.forEach { provider ->
                val configured = provider in state.configuredProviders
                val refreshing = provider in state.refreshingProviders
                val freeTier = provider in state.freeTierProviders
                val providerMatches = needle.isEmpty() ||
                    provider.label.lowercase().contains(needle) ||
                    provider.name.lowercase().contains(needle)
                val models = (state.models[provider] ?: ModelCatalog.byProvider[provider].orEmpty())
                    .filter { model ->
                        needle.isEmpty() || providerMatches ||
                            model.label.lowercase().contains(needle) ||
                            model.id.lowercase().contains(needle)
                    }
                if (needle.isNotEmpty() && models.isEmpty()) return@forEach
                anyMatch = true
                val expanded = showEvery || needle.isNotEmpty() || provider in expandedProviders

                // A stable key per provider: without it, removing one group from the loop
                // shifts every later group and can desync the applier's node indices.
                key(provider) {
                Column {
                    HorizontalDivider(
                        color = palette.hairline,
                        modifier = Modifier.padding(vertical = Space.md),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = Space.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BrandIcon(
                            brand = ModelBrand.forProvider(provider),
                            size = 20.dp,
                            modifier = Modifier.padding(end = Space.sm),
                        )
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = provider.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (configured) palette.textPrimary else palette.textMuted,
                                )
                                if (freeTier) {
                                    Spacer(Modifier.width(Space.sm))
                                    Badge(text = "FREE", color = palette.positive)
                                }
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
                                text = if (freeTier) {
                                    "Free tier: only :free models are listed."
                                } else {
                                    provider.quotaNote
                                },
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

                    val folded = models.take(COLLAPSED_MODELS)
                    val rest = models.drop(COLLAPSED_MODELS)
                    folded.forEach { model ->
                        ModelOptionRow(
                            model = model,
                            provider = provider,
                            selected = state.model?.provider == model.provider && state.model?.id == model.id,
                            enabled = configured,
                            onPick = onPick,
                        )
                    }
                    // A plain conditional, not AnimatedVisibility: searching flips this for
                    // every provider on each keystroke, and mass animated removals inside a
                    // scrolling sheet triggered a LayoutNode index crash in Compose 1.7.
                    if (expanded) {
                        rest.forEach { model ->
                            ModelOptionRow(
                                model = model,
                                provider = provider,
                                selected = state.model?.provider == model.provider &&
                                    state.model?.id == model.id,
                                enabled = configured,
                                onPick = onPick,
                            )
                        }
                    }
                    if (!expanded && rest.isNotEmpty()) {
                        TextButton(
                            onClick = { expandedProviders = expandedProviders + provider },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                horizontal = Space.sm,
                                vertical = Space.xs,
                            ),
                        ) {
                            Text(
                                text = "Show all ${models.size} models",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accentInk,
                            )
                        }
                    }
                }
                }
            }

            if (needle.isNotEmpty() && !anyMatch) {
                Text(
                    text = "No models match \"$query\".",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                    modifier = Modifier.padding(vertical = Space.lg),
                )
            }
        }
    }
}

@Composable
private fun ModelOptionRow(
    model: ModelRef,
    provider: ProviderId,
    selected: Boolean,
    enabled: Boolean,
    onPick: (ModelRef) -> Unit,
) {
    val palette = embersmith
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Space.xxs)
            .clip(RoundedCornerShape(Radius.control))
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = { onPick(model) },
            )
            .padding(vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
            colors = RadioButtonDefaults.colors(
                selectedColor = palette.accent,
                unselectedColor = palette.textMuted,
                disabledSelectedColor = palette.textMuted,
                disabledUnselectedColor = palette.hairline,
            ),
        )
        Spacer(Modifier.width(Space.sm))
        BrandIcon(
            brand = ModelBrand.forModel(provider, model.id),
            size = 16.dp,
            modifier = Modifier.padding(end = Space.sm),
        )
        Text(
            text = model.label,
            style = EmbersmithText.code,
            color = if (enabled) palette.textPrimary else palette.textMuted,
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
            Badge(text = "Active", color = palette.accentInk)
        }
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    val palette = embersmith
    Box(
        Modifier
            .clip(RoundedCornerShape(Radius.keycap))
            .background(palette.accent.copy(alpha = 0.16f))
            .padding(horizontal = Space.sm, vertical = Space.xxs),
    ) {
        Text(text = text, style = EmbersmithText.metaSmall, color = color)
    }
}

@Composable
private fun ModelSearchField(value: String, onValueChange: (String) -> Unit) {
    val palette = embersmith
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
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.textPrimary),
            cursorBrush = SolidColor(palette.accent),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            text = "Search models",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textMuted,
                        )
                    }
                    inner()
                }
            },
        )
        if (value.isNotEmpty()) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "Clear search",
                tint = palette.textMuted,
                modifier = Modifier
                    .size(16.dp)
                    .clickable { onValueChange("") },
            )
        }
    }
}

@Composable
private fun ShowEveryRow(expanded: Boolean, total: Int, onClick: () -> Unit) {
    val palette = embersmith
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = Motion.Quick,
            easing = Motion.Easing,
        ),
        label = "showEveryChevron",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.control))
            .clickable(onClick = onClick)
            .padding(horizontal = Space.xs, vertical = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Show Every Model",
            style = MaterialTheme.typography.labelLarge,
            color = palette.accentInk,
        )
        Spacer(Modifier.width(Space.sm))
        Text(
            text = "$total available",
            style = EmbersmithText.metaSmall,
            color = palette.textMuted,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Outlined.ExpandMore,
            contentDescription = null,
            tint = palette.textMuted,
            modifier = Modifier
                .size(Size.icon)
                .rotate(rotation),
        )
    }
}

private const val COLLAPSED_MODELS = 6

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
