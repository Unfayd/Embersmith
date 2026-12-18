package dev.embersmith.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.embersmith.app.data.agent.EmberAgent
import dev.embersmith.app.data.model.ModelRef
import dev.embersmith.app.ui.chat.ChatUiState
import dev.embersmith.app.ui.chat.ModelSwitcherSheet
import dev.embersmith.app.ui.chat.SheetHandle
import dev.embersmith.app.ui.theme.EmbersmithText
import dev.embersmith.app.ui.theme.Radius
import dev.embersmith.app.ui.theme.Space
import dev.embersmith.app.ui.theme.embersmith
import java.util.UUID

data class AgentDraft(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val mission: String = "",
    val model: ModelRef? = null,
) {
    constructor(agent: EmberAgent) : this(agent.id, agent.name, agent.mission, agent.model)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentSheet(
    initial: AgentDraft,
    settings: SettingsUiState,
    editing: Boolean,
    onSave: (EmberAgent) -> Unit,
    onDelete: (String) -> Unit,
    onRefreshModels: (dev.embersmith.app.data.model.ProviderId) -> Unit,
    onRefreshAllModels: () -> Unit,
    onDismissModelError: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = embersmith
    var draft by remember(initial.id) { mutableStateOf(initial) }
    var showModels by remember { mutableStateOf(false) }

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
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = Space.xl)
                .padding(bottom = Space.xxl),
        ) {
            Text(
                text = if (editing) "Edit EmberAgent" else "New EmberAgent",
                style = MaterialTheme.typography.titleLarge,
                color = palette.textPrimary,
            )
            Spacer(Modifier.height(Space.sm))
            Text(
                text = "A named specialist with its own model and mission. The chat model can " +
                    "delegate a bounded task and receive its findings.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
            )
            Spacer(Modifier.height(Space.md))

            Row(Modifier.horizontalScroll(rememberScrollState())) {
                AgentPresets.forEach { preset ->
                    TextButton(
                        onClick = {
                            draft = draft.copy(
                                name = draft.name.ifBlank { preset.name },
                                mission = preset.mission,
                            )
                        },
                    ) {
                        Text(preset.name, color = palette.accentInk)
                    }
                }
            }
            Spacer(Modifier.height(Space.sm))

            AgentField(
                value = draft.name,
                onValueChange = { draft = draft.copy(name = it.take(40)) },
                label = "Agent name",
                placeholder = "coder",
            )
            Spacer(Modifier.height(Space.md))
            AgentField(
                value = draft.mission,
                onValueChange = { draft = draft.copy(mission = it.take(2_000)) },
                label = "Mission",
                placeholder = "Inspect code, find the root cause, and make the smallest safe fix.",
                singleLine = false,
            )
            Spacer(Modifier.height(Space.md))

            Text(text = "Model", style = EmbersmithText.meta, color = palette.textMuted)
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = Space.xs)
                    .clickable { showModels = true }
                    .padding(vertical = Space.sm),
            ) {
                Column {
                    Text(
                        text = draft.model?.label ?: "Choose a configured model",
                        style = EmbersmithText.code,
                        color = if (draft.model == null) palette.textMuted else palette.textPrimary,
                    )
                    draft.model?.let { model ->
                        Text(
                            text = model.provider.label + if (model.vision) " · Vision" else "",
                            style = EmbersmithText.metaSmall,
                            color = palette.textMuted,
                        )
                    }
                }
            }
            Spacer(Modifier.height(Space.lg))

            Button(
                onClick = {
                    val model = draft.model ?: return@Button
                    onSave(
                        EmberAgent(
                            id = draft.id,
                            name = draft.name.trim(),
                            mission = draft.mission.trim(),
                            model = model,
                        ),
                    )
                },
                enabled = draft.name.isNotBlank() && draft.mission.isNotBlank() && draft.model != null,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(Radius.control),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent,
                    disabledContainerColor = palette.raised,
                    disabledContentColor = palette.textMuted,
                ),
            ) {
                Text("Save agent", style = MaterialTheme.typography.labelLarge)
            }
            if (editing) {
                TextButton(onClick = { onDelete(initial.id) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Delete agent", color = palette.negative)
                }
            }
        }
    }

    if (showModels) {
        ModelSwitcherSheet(
            state = ChatUiState(
                model = draft.model ?: settings.defaultModel,
                models = settings.models,
                configuredProviders = settings.configuredProviders,
                refreshingProviders = settings.refreshing,
                modelError = settings.modelError,
            ),
            onPick = { model ->
                draft = draft.copy(model = model)
                showModels = false
            },
            onRefresh = onRefreshModels,
            onRefreshAll = onRefreshAllModels,
            onDismissError = onDismissModelError,
            onDismiss = { showModels = false },
        )
    }
}

@Composable
private fun AgentField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    singleLine: Boolean = true,
) {
    val palette = embersmith
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth().heightIn(min = if (singleLine) 56.dp else 112.dp),
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        placeholder = { Text(placeholder, color = palette.textMuted) },
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.textPrimary),
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 4,
        maxLines = if (singleLine) 1 else 7,
        shape = RoundedCornerShape(Radius.control),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent,
            unfocusedBorderColor = palette.hairline,
            focusedContainerColor = palette.raised,
            unfocusedContainerColor = palette.raised,
            cursorColor = palette.accent,
            focusedLabelColor = palette.textSecondary,
            unfocusedLabelColor = palette.textMuted,
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary,
        ),
    )
}

private data class AgentPreset(val name: String, val mission: String)

private val AgentPresets = listOf(
    AgentPreset(
        name = "coder",
        mission = "Implement the delegated coding task in the current working directory. " +
            "Inspect relevant files first, keep changes small, create files when asked, and " +
            "report exactly what changed.",
    ),
    AgentPreset(
        name = "debugger",
        mission = "Reproduce reasoning from the supplied error and relevant source, identify " +
            "the root cause, and return the smallest safe fix with evidence. Do not rewrite " +
            "unrelated code.",
    ),
    AgentPreset(
        name = "designer",
        mission = "Review the requested interface or asset and return a concrete visual " +
            "direction: layout, hierarchy, palette, typography and accessibility. When editing " +
            "Compose code, preserve the app's warm graphite and ember design system.",
    ),
)
