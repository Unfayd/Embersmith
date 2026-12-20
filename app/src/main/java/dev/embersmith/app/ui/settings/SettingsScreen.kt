package dev.embersmith.app.ui.settings

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.embersmith.app.EmbersmithApp
import dev.embersmith.app.BuildConfig
import dev.embersmith.app.R
import dev.embersmith.app.data.agent.EmberAgent
import dev.embersmith.app.data.model.ModelBrand
import dev.embersmith.app.data.model.ModelRef
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.settings.ProviderState
import dev.embersmith.app.data.skills.Skill
import dev.embersmith.app.ui.chat.ChatUiState
import dev.embersmith.app.ui.chat.BrandIcon
import dev.embersmith.app.ui.chat.ModelSwitcherSheet
import dev.embersmith.app.ui.theme.EmbersmithText
import dev.embersmith.app.ui.theme.Radius
import dev.embersmith.app.ui.theme.Size
import dev.embersmith.app.ui.theme.Space
import dev.embersmith.app.ui.theme.embersmith

@Composable
fun SettingsRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as EmbersmithApp).container
    val viewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.factory(container.settings, container.agents, container.skills),
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val agents by viewModel.agents.collectAsStateWithLifecycle()
    val skills by viewModel.skills.collectAsStateWithLifecycle()
    val sheetStatus by viewModel.sheetStatus.collectAsStateWithLifecycle()
    val skillStatus by viewModel.skillStatus.collectAsStateWithLifecycle()

    var sheetOpen by remember { mutableStateOf(false) }
    var sheetProvider by remember { mutableStateOf<ProviderId?>(null) }
    var skillSheetOpen by remember { mutableStateOf(false) }

    SettingsScreen(
        state = state,
        onBack = onBack,
        onAddKey = { provider ->
            viewModel.clearSheetError()
            sheetProvider = provider
            sheetOpen = true
        },
        onPickModel = viewModel::setDefaultModel,
        onRefreshModels = viewModel::refreshModels,
        onRefreshAllModels = viewModel::refreshAllModels,
        onDismissModelError = viewModel::dismissModelError,
        agents = agents,
        onSaveAgent = viewModel::saveAgent,
        onDeleteAgent = viewModel::deleteAgent,
        skills = skills,
        onAddSkills = {
            viewModel.clearSkillStatus()
            skillSheetOpen = true
        },
        onRemoveSkill = viewModel::removeSkill,
    )

    if (sheetOpen) {
        AddKeySheet(
            initialProvider = sheetProvider,
            providers = state.providers,
            status = sheetStatus,
            onClearError = viewModel::clearSheetError,
            onDismiss = { sheetOpen = false },
            onSave = { provider, key, accountId ->
                viewModel.saveKey(provider, key, accountId) { sheetOpen = false }
            },
            onRemove = { provider ->
                viewModel.removeKey(provider) { sheetOpen = false }
            },
        )
    }

    if (skillSheetOpen) {
        SkillSheet(
            skills = skills,
            status = skillStatus,
            onClearStatus = viewModel::clearSkillStatus,
            onInstall = viewModel::installSkill,
            onRemove = viewModel::removeSkill,
            onDismiss = { skillSheetOpen = false },
        )
    }
}

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onBack: () -> Unit,
    onAddKey: (ProviderId?) -> Unit,
    onPickModel: (ModelRef) -> Unit,
    onRefreshModels: (ProviderId) -> Unit,
    onRefreshAllModels: () -> Unit,
    onDismissModelError: () -> Unit,
    agents: List<EmberAgent>,
    onSaveAgent: (EmberAgent) -> Unit,
    onDeleteAgent: (String) -> Unit,
    skills: List<Skill>,
    onAddSkills: () -> Unit,
    onRemoveSkill: (String) -> Unit,
) {
    val palette = embersmith
    var modelSheetOpen by remember { mutableStateOf(false) }
    var agentDraft by remember { mutableStateOf<AgentDraft?>(null) }

    Scaffold(
        containerColor = palette.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(palette.background)
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(Size.topBar)
                        .padding(start = Space.sm, end = Space.xl),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                            tint = palette.textSecondary,
                            modifier = Modifier.size(Size.icon),
                        )
                    }
                    Spacer(Modifier.width(Space.sm))
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.textPrimary,
                    )
                }
                HorizontalDivider(color = palette.hairline)
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            SectionHeader(stringResource(R.string.settings_section_providers))
            state.providers.forEach { provider ->
                ProviderRow(
                    state = provider,
                    onClick = { onAddKey(provider.provider) },
                )
                HorizontalDivider(
                    color = palette.hairline,
                    modifier = Modifier.padding(start = Space.xl),
                )
            }

            Text(
                text = stringResource(R.string.settings_keys_note),
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted,
                modifier = Modifier
                    .padding(horizontal = Space.xl)
                    .padding(top = Space.md),
            )

            SectionHeader(stringResource(R.string.settings_section_model))
            ModelRow(
                model = state.defaultModel,
                onClick = { if (state.defaultModel != null) modelSheetOpen = true },
            )
            HorizontalDivider(
                color = palette.hairline,
                modifier = Modifier.padding(start = Space.xl),
            )

            SectionHeader("EmberAgents")
            Text(
                text = "Named specialists the chat model can delegate bounded missions to. " +
                    "Each one has its own model and mission prompt.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted,
                modifier = Modifier.padding(horizontal = Space.xl).padding(bottom = Space.sm),
            )
            agents.forEach { agent ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Size.row)
                        .clickable { agentDraft = AgentDraft(agent) }
                        .padding(horizontal = Space.xl, vertical = Space.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = agent.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = "${agent.model.label} · ${agent.model.provider.label}",
                            style = EmbersmithText.metaSmall,
                            color = palette.textMuted,
                        )
                        Text(
                            text = agent.mission,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary,
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = "Edit ${agent.name}",
                        tint = palette.textMuted,
                        modifier = Modifier.size(Size.icon),
                    )
                }
                HorizontalDivider(color = palette.hairline, modifier = Modifier.padding(start = Space.xl))
            }
            if (agents.isEmpty()) {
                Text(
                    text = "No agents yet. Try the coder, debugger or designer preset.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                    modifier = Modifier.padding(horizontal = Space.xl, vertical = Space.sm),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clickable { agentDraft = AgentDraft(model = state.defaultModel) }
                    .padding(horizontal = Space.xl),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    tint = palette.accentInk,
                    modifier = Modifier.size(Size.icon),
                )
                Spacer(Modifier.width(Space.sm))
                Text(text = "Add agent", style = MaterialTheme.typography.labelLarge, color = palette.accentInk)
            }

            SectionHeader("Skills")
            Text(
                text = "Skills are instruction packs in the SKILL.md format. Install one from a " +
                    "GitHub repository, then mention it with @ in the chat composer.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted,
                modifier = Modifier.padding(horizontal = Space.xl).padding(bottom = Space.sm),
            )
            skills.forEach { skill ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Size.row)
                        .clickable { onRemoveSkill(skill.id) }
                        .padding(horizontal = Space.xl, vertical = Space.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "@" + skill.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = skill.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary,
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "Remove",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.negative,
                    )
                }
                HorizontalDivider(color = palette.hairline, modifier = Modifier.padding(start = Space.xl))
            }
            if (skills.isEmpty()) {
                Text(
                    text = "No skills installed yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                    modifier = Modifier.padding(horizontal = Space.xl, vertical = Space.sm),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clickable(onClick = onAddSkills)
                    .padding(horizontal = Space.xl),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    tint = palette.accentInk,
                    modifier = Modifier.size(Size.icon),
                )
                Spacer(Modifier.width(Space.sm))
                Text(text = "Add skills", style = MaterialTheme.typography.labelLarge, color = palette.accentInk)
            }

            SectionHeader(stringResource(R.string.settings_section_about))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = Space.xl),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                    style = EmbersmithText.meta,
                    color = palette.textMuted,
                )
            }
            Spacer(Modifier.height(Space.xxxl))
        }
    }

    val model = state.defaultModel
    if (modelSheetOpen && model != null) {
        ModelSwitcherSheet(
            state = ChatUiState(
                model = model,
                models = state.models,
                configuredProviders = state.configuredProviders,
                refreshingProviders = state.refreshing,
                modelError = state.modelError,
            ),
            onPick = {
                onPickModel(it)
                modelSheetOpen = false
            },
            onRefresh = onRefreshModels,
            onRefreshAll = onRefreshAllModels,
            onDismissError = onDismissModelError,
            onDismiss = { modelSheetOpen = false },
        )
    }

    agentDraft?.let { draft ->
        AgentSheet(
            initial = draft,
            settings = state,
            editing = agents.any { it.id == draft.id },
            onSave = { agent ->
                onSaveAgent(agent)
                agentDraft = null
            },
            onDelete = { id ->
                onDeleteAgent(id)
                agentDraft = null
            },
            onRefreshModels = onRefreshModels,
            onRefreshAllModels = onRefreshAllModels,
            onDismissModelError = onDismissModelError,
            onDismiss = { agentDraft = null },
        )
    }
}

@Composable
private fun SectionHeader(label: String) {
    Text(
        text = label,
        style = EmbersmithText.meta,
        color = embersmith.textMuted,
        modifier = Modifier
            .padding(start = Space.xl, top = Space.xxl, end = Space.xl)
            .padding(bottom = Space.sm),
    )
}

@Composable
private fun StatusDot(color: Color, pulse: Boolean = true) {
    val alpha = if (pulse) {
        val transition = rememberInfiniteTransition(label = "statusDot")
        val value by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "statusDotAlpha",
        )
        value
    } else {
        1f
    }
    Box(
        Modifier
            .size(Size.dot)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha)),
    )
}

@Composable
private fun ProviderRow(state: ProviderState, onClick: () -> Unit) {
    val palette = embersmith
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(Size.row)
            .clickable(onClick = onClick)
            .padding(horizontal = Space.xl),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = state.provider.label + if (state.freeTier == true) " · free" else "",
                style = MaterialTheme.typography.bodyLarge,
                color = palette.textPrimary,
            )
            Text(
                text = if (state.configured) {
                    state.model.label
                } else {
                    stringResource(R.string.settings_provider_no_key)
                },
                style = EmbersmithText.meta,
                color = palette.textMuted,
            )
        }
        if (state.configured) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(color = palette.positive)
                Spacer(Modifier.width(Space.sm))
                Text(
                    text = stringResource(R.string.settings_provider_connected),
                    style = EmbersmithText.meta,
                    color = palette.textMuted,
                )
            }
        } else {
            Text(
                text = stringResource(R.string.settings_provider_add),
                style = MaterialTheme.typography.labelMedium,
                color = palette.accentInk,
            )
        }
    }
}

@Composable
private fun ModelRow(model: ModelRef?, onClick: () -> Unit) {
    val palette = embersmith
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(Size.row)
            .clickable(enabled = model != null, onClick = onClick)
            .padding(horizontal = Space.xl),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrandIcon(
            brand = model?.let { ModelBrand.forModel(it.provider, it.id) },
            size = 18.dp,
            modifier = Modifier.padding(end = Space.sm),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = model?.label ?: stringResource(R.string.settings_model_none),
                style = if (model != null) EmbersmithText.code else MaterialTheme.typography.bodyLarge,
                color = if (model != null) palette.textPrimary else palette.textMuted,
            )
            Text(
                text = model?.provider?.label ?: stringResource(R.string.settings_model_hint),
                style = EmbersmithText.meta,
                color = palette.textMuted,
            )
        }
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = palette.textMuted,
            modifier = Modifier.size(Size.icon),
        )
    }
}


