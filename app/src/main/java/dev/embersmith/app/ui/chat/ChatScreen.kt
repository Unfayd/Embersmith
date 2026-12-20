package dev.embersmith.app.ui.chat

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.embersmith.app.EmbersmithApp
import dev.embersmith.app.R
import dev.embersmith.app.data.chat.SessionSummary
import dev.embersmith.app.data.model.ChatMessage
import dev.embersmith.app.data.agent.EmberAgent
import dev.embersmith.app.data.model.ModelRef
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.model.Role
import dev.embersmith.app.data.workspace.FileDiff
import dev.embersmith.app.ui.theme.EmbersmithText
import dev.embersmith.app.ui.theme.Radius
import dev.embersmith.app.ui.theme.Size
import dev.embersmith.app.ui.theme.Space
import dev.embersmith.app.data.skills.Skill
import dev.embersmith.app.data.skills.SkillMentions
import dev.embersmith.app.ui.theme.embersmith
import kotlinx.coroutines.launch

data class ChatCallbacks(
    val onInput: (String) -> Unit,
    val onInsertMention: (String) -> Unit,
    val onSend: () -> Unit,
    val onStop: () -> Unit,
    val onRetry: () -> Unit,
    val onRegenerate: () -> Unit,
    val onUseFallback: () -> Unit,
    val onStarter: (String) -> Unit,
    val onEditAsk: (String) -> Unit,
    val onNewSession: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenSession: (String) -> Unit,
    val onRenameSession: (String, String) -> Unit,
    val onDeleteSession: (String) -> Unit,
    val onExportSession: (String) -> Unit,
    val onPickModel: (ModelRef) -> Unit,
    val onRefreshModels: (ProviderId) -> Unit,
    val onRefreshAllModels: () -> Unit,
    val onDismissModelError: () -> Unit,
    val onChooseFolder: () -> Unit,
    val onOpenAppStorage: () -> Unit,
    val onOpenDirectory: (String) -> Unit,
    val onCreateFolder: (String) -> Unit,
    val onCreateFile: (String) -> Unit,
    val onCloseWorkspace: () -> Unit,
    val onRefreshWorkspace: () -> Unit,
    val onToggleAttachment: (String) -> Unit,
    val onDismissDiffError: () -> Unit,
    val onDecideHunk: (String, String, Int, Boolean) -> Unit,
    val onApproveAll: (String, FileDiff) -> Unit,
    val onApplyDiff: (String, FileDiff) -> Unit,
    val onUndoDiff: (String, String) -> Unit,
)

@Composable
fun ChatRoute(onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as EmbersmithApp).container
    val viewModel: ChatViewModel = viewModel(
        factory = ChatViewModel.factory(
            settings = container.settings,
            engine = container.chatEngine,
            sessions = container.sessionStore,
            workspace = container.workspace,
            skills = container.skills,
            agents = container.agents,
        ),
    )
    val state by viewModel.state.collectAsStateWithLifecycle()

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            viewModel.openWorkspace(uri.toString())
        }
    }

    // Export hands the Markdown to whichever app the user picks, then clears the one-shot text.
    LaunchedEffect(state.exportText) {
        val text = state.exportText ?: return@LaunchedEffect
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, state.title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching { context.startActivity(Intent.createChooser(share, "Export session")) }
        viewModel.clearExport()
    }

    ChatScreen(
        state = state,
        callbacks = ChatCallbacks(
            onInput = viewModel::onInputChange,
            onInsertMention = viewModel::insertMention,
            onSend = viewModel::send,
            onStop = viewModel::stop,
            onRetry = viewModel::retry,
            onRegenerate = viewModel::regenerate,
            onUseFallback = viewModel::useFallbackModel,
            onStarter = viewModel::useStarter,
            onEditAsk = viewModel::useStarter,
            onNewSession = viewModel::newSession,
            onOpenSettings = onOpenSettings,
            onOpenSession = viewModel::openSession,
            onRenameSession = viewModel::renameSession,
            onDeleteSession = viewModel::deleteSession,
            onExportSession = viewModel::exportSession,
            onPickModel = viewModel::switchModel,
            onRefreshModels = viewModel::refreshModels,
            onRefreshAllModels = viewModel::refreshAllModels,
            onDismissModelError = viewModel::dismissModelError,
            onChooseFolder = {
                val initial = state.workspace.treeUri
                    ?.takeIf { !state.workspace.appStorage && it.startsWith("content://") }
                    ?.let(Uri::parse)
                folderPicker.launch(initial)
            },
            onOpenAppStorage = { viewModel.openAppWorkspace("shared") },
            onOpenDirectory = viewModel::setWorkspaceDirectory,
            onCreateFolder = viewModel::createWorkspaceFolder,
            onCreateFile = viewModel::createFile,
            onCloseWorkspace = viewModel::closeWorkspace,
            onRefreshWorkspace = viewModel::refreshWorkspace,
            onToggleAttachment = viewModel::toggleAttachment,
            onDismissDiffError = viewModel::dismissDiffError,
            onDecideHunk = viewModel::decideHunk,
            onApproveAll = viewModel::approveAllHunks,
            onApplyDiff = viewModel::applyDiff,
            onUndoDiff = viewModel::undoDiff,
        ),
    )
}

@Composable
fun ChatScreen(
    state: ChatUiState,
    callbacks: ChatCallbacks,
) {
    val palette = embersmith
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showModels by remember { mutableStateOf(false) }
    var showWorkspace by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<SessionSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<SessionSummary?>(null) }

    val messageCallbacks = MessageCallbacks(
        onRetry = callbacks.onRetry,
        onRegenerate = callbacks.onRegenerate,
        onUseFallback = callbacks.onUseFallback,
        onSwitchModel = { showModels = true },
        onEdit = callbacks.onEditAsk,
        onDecideHunk = callbacks.onDecideHunk,
        onApproveAll = callbacks.onApproveAll,
        onApplyDiff = callbacks.onApplyDiff,
        onUndoDiff = callbacks.onUndoDiff,
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(316.dp),
                drawerShape = RoundedCornerShape(topEnd = Radius.sheet, bottomEnd = Radius.sheet),
                drawerContainerColor = Color.Transparent,
                drawerContentColor = palette.textPrimary,
                windowInsets = WindowInsets(0, 0, 0, 0),
            ) {
                SessionDrawer(
                    state = state,
                    onNewSession = {
                        callbacks.onNewSession()
                        scope.launch { drawerState.close() }
                    },
                    onOpenSession = { id ->
                        callbacks.onOpenSession(id)
                        scope.launch { drawerState.close() }
                    },
                    onRename = { renameTarget = it },
                    onDelete = { deleteTarget = it },
                    onExport = callbacks.onExportSession,
                )
            }
        },
    ) {
        Scaffold(
            containerColor = palette.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                ChatTopBar(
                    state = state,
                    onMenu = { scope.launch { drawerState.open() } },
                    onNewSession = callbacks.onNewSession,
                    onModelClick = { showModels = true },
                    onOpenSettings = callbacks.onOpenSettings,
                )
            },
            bottomBar = {
                Column(Modifier.background(palette.background)) {
                    state.diffError?.let { error ->
                        ErrorBanner(message = error, onDismiss = callbacks.onDismissDiffError)
                    }
                    ChatComposer(
                        state = state,
                        callbacks = callbacks,
                        onOpenWorkspace = { showWorkspace = true },
                    )
                }
            },
        ) { padding ->
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                when {
                    state.restoring -> Box(Modifier.fillMaxSize())
                    state.model == null -> NoModelState(callbacks.onOpenSettings)
                    state.messages.isEmpty() -> StartState(callbacks.onStarter)
                    else -> MessageList(
                        state = state,
                        messageCallbacks = messageCallbacks,
                        onEditAsk = callbacks.onEditAsk,
                    )
                }
            }
        }
    }

    if (showModels) {
        ModelSwitcherSheet(
            state = state,
            onPick = { model ->
                callbacks.onPickModel(model)
                showModels = false
            },
            onRefresh = callbacks.onRefreshModels,
            onRefreshAll = callbacks.onRefreshAllModels,
            onDismissError = callbacks.onDismissModelError,
            onDismiss = { showModels = false },
        )
    }

    if (showWorkspace) {
        WorkspaceSheet(
            state = state,
            onChooseFolder = {
                showWorkspace = false
                callbacks.onChooseFolder()
            },
            onChangeFolder = callbacks.onChooseFolder,
            onOpenAppStorage = {
                showWorkspace = false
                callbacks.onOpenAppStorage()
            },
            onOpenDirectory = callbacks.onOpenDirectory,
            onCreateFolder = callbacks.onCreateFolder,
            onCreateFile = callbacks.onCreateFile,
            onClose = callbacks.onCloseWorkspace,
            onRefresh = callbacks.onRefreshWorkspace,
            onToggleAttachment = callbacks.onToggleAttachment,
            onDismiss = { showWorkspace = false },
        )
    }

    renameTarget?.let { target ->
        RenameSessionDialog(
            initialTitle = target.title,
            onDismiss = { renameTarget = null },
            onConfirm = { title ->
                callbacks.onRenameSession(target.id, title)
                renameTarget = null
            },
        )
    }

    deleteTarget?.let { target ->
        DeleteSessionDialog(
            title = target.title,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                callbacks.onDeleteSession(target.id)
                deleteTarget = null
            },
        )
    }
}

@Composable
private fun ChatTopBar(
    state: ChatUiState,
    onMenu: () -> Unit,
    onNewSession: () -> Unit,
    onModelClick: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = embersmith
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
                .padding(start = Space.xs, end = Space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onMenu, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Menu,
                    contentDescription = "Open sessions",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(Size.icon),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = state.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Radius.keycap))
                        .clickable(onClick = onModelClick)
                        .semantics { contentDescription = "Switch model" }
                        .padding(vertical = Space.xxs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val dotAlpha by rememberInfiniteTransition(label = "modelDot").animateFloat(
                        initialValue = 1f,
                        targetValue = 0.35f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 900, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                        label = "modelDotAlpha",
                    )
                    Box(
                        Modifier
                            .size(Size.dot)
                            .clip(CircleShape)
                            .background(
                                (if (state.model != null) palette.positive else palette.textMuted)
                                    .copy(alpha = if (state.model != null) dotAlpha else 0.6f),
                            ),
                    )
                    Spacer(Modifier.width(Space.sm))
                    Text(
                        text = state.model?.let { "${it.provider.label} · ${it.label}" }
                            ?: stringResource(R.string.settings_provider_no_key),
                        style = EmbersmithText.meta,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            IconButton(onClick = onNewSession, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Outlined.AddComment,
                    contentDescription = stringResource(R.string.chat_new_session),
                    tint = palette.textSecondary,
                    modifier = Modifier.size(Size.icon),
                )
            }
            IconButton(onClick = onOpenSettings, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = stringResource(R.string.chat_open_settings),
                    tint = palette.textSecondary,
                    modifier = Modifier.size(Size.icon),
                )
            }
        }
        HorizontalDivider(color = palette.hairline)
    }
}

@Composable
private fun MessageList(
    state: ChatUiState,
    messageCallbacks: MessageCallbacks,
    onEditAsk: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    val lastLength = state.messages.lastOrNull()?.text?.length ?: 0
    val lastUserId = state.messages.lastOrNull { it.role == Role.User }?.id

    LaunchedEffect(state.messages.size, lastLength) {
        if (state.messages.isNotEmpty()) {
            // The tail item sits after the last message, so this keeps the newest text
            // in view even when a single reply is taller than the screen.
            listState.scrollToItem(state.messages.size)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = Space.xl, vertical = Space.lg),
        verticalArrangement = Arrangement.spacedBy(Space.xl),
    ) {
        itemsIndexed(state.messages, key = { _, message -> message.id }) { index, message ->
            Box(Modifier.animateItem()) {
            when (message.role) {
                Role.User -> UserMessage(
                    message = message,
                    canEdit = message.id == lastUserId && !state.streaming && !state.restoring,
                    onEdit = { onEditAsk(message.text) },
                )

                Role.Assistant -> AssistantMessage(
                    message = message,
                    isLast = index == state.messages.lastIndex,
                    state = state,
                    callbacks = messageCallbacks,
                )
            }
            }
        }
        item(key = "tail") {
            Spacer(Modifier.height(1.dp))
        }
    }
}

@Composable
private fun UserMessage(
    message: ChatMessage,
    canEdit: Boolean,
    onEdit: () -> Unit,
) {
    val palette = embersmith
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
    ) {
        Box(
            Modifier
                .widthIn(max = 320.dp)
                .clip(RoundedCornerShape(Radius.card))
                .background(palette.raised)
                .padding(horizontal = Space.lg, vertical = Space.md),
        ) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.textPrimary,
            )
        }
        if (canEdit) {
            TextButton(
                onClick = onEdit,
                contentPadding = PaddingValues(horizontal = Space.sm, vertical = Space.xxs),
            ) {
                Text(
                    text = stringResource(R.string.chat_edit_ask),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textMuted,
                )
            }
        }
    }
}

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    val palette = embersmith
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.negative.copy(alpha = 0.12f))
            .padding(start = Space.lg, end = Space.xs, top = Space.xs, bottom = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = palette.textPrimary,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "Dismiss",
                tint = palette.textSecondary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun NoModelState(onOpenSettings: () -> Unit) {
    val palette = embersmith
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Space.xxxl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.Key,
            contentDescription = null,
            tint = palette.textMuted,
            modifier = Modifier.size(Size.icon),
        )
        Spacer(Modifier.height(Space.xxl))
        Text(
            text = stringResource(R.string.chat_empty_title),
            style = MaterialTheme.typography.titleLarge,
            color = palette.textPrimary,
        )
        Spacer(Modifier.height(Space.sm))
        Text(
            text = stringResource(R.string.chat_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 300.dp),
        )
        Spacer(Modifier.height(Space.xxl))
        Button(
            onClick = onOpenSettings,
            shape = RoundedCornerShape(Radius.control),
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = palette.onAccent,
            ),
            contentPadding = PaddingValues(horizontal = Space.xl, vertical = Space.md),
        ) {
            Text(
                text = stringResource(R.string.chat_empty_action),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun StartState(onStarter: (String) -> Unit) {
    val palette = embersmith
    val starters = listOf(
        stringResource(R.string.chat_starter_1),
        stringResource(R.string.chat_starter_2),
        stringResource(R.string.chat_starter_3),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Space.xl),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.chat_start_title),
            style = MaterialTheme.typography.titleLarge,
            color = palette.textPrimary,
        )
        Spacer(Modifier.height(Space.sm))
        Text(
            text = stringResource(R.string.chat_start_body),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            modifier = Modifier.widthIn(max = 320.dp),
        )
        Spacer(Modifier.height(Space.xxl))
        starters.forEachIndexed { index, starter ->
            if (index > 0) HorizontalDivider(color = palette.hairline)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onStarter(starter) }
                    .padding(vertical = Space.md),
            ) {
                Text(
                    text = starter,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun MentionPanel(
    skills: List<Skill>,
    agents: List<EmberAgent>,
    onPick: (String) -> Unit,
) {
    val palette = embersmith
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.card))
            .background(palette.raised)
            .border(1.dp, palette.hairline, RoundedCornerShape(Radius.card))
            .heightIn(max = 260.dp)
            .verticalScroll(rememberScrollState())
            .padding(vertical = Space.xxs),
    ) {
        skills.forEach { skill ->
            MentionRow(
                label = "Skill",
                title = skill.name,
                subtitle = skill.description,
                onClick = { onPick(skill.name) },
            )
        }
        agents.forEach { agent ->
            MentionRow(
                label = "EmberAgent",
                title = agent.name,
                subtitle = agent.mission,
                onClick = { onPick(agent.name) },
            )
        }
    }
}

@Composable
private fun MentionRow(
    label: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val palette = embersmith
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Mention $title", onClick = onClick)
            .padding(horizontal = Space.md, vertical = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (label == "Skill") Icons.Outlined.Extension else Icons.Outlined.SmartToy,
            contentDescription = null,
            tint = palette.accentInk,
            modifier = Modifier.size(Size.icon),
        )
        Spacer(Modifier.width(Space.sm))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = EmbersmithText.meta,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = EmbersmithText.metaSmall,
                color = palette.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(Space.sm))
        Text(
            text = label,
            style = EmbersmithText.metaSmall,
            color = palette.textMuted,
        )
    }
}

@Composable
private fun ChatComposer(
    state: ChatUiState,
    callbacks: ChatCallbacks,
    onOpenWorkspace: () -> Unit,
) {
    val palette = embersmith
    val composerHint = stringResource(R.string.chat_composer_hint)
    Column(
        Modifier
            .fillMaxWidth()
            .background(palette.background)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = Space.lg, vertical = Space.sm),
    ) {
        AnimatedVisibility(
            visible = state.attachedFiles.isNotEmpty(),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = Space.sm),
                horizontalArrangement = Arrangement.spacedBy(Space.sm),
            ) {
                state.attachedFiles.forEach { path ->
                    AttachmentChip(path = path, onRemove = { callbacks.onToggleAttachment(path) })
                }
            }
        }
        val mention = SkillMentions.query(state.input)
        val needle = mention?.lowercase()
        val mentionSkills = if (needle == null) {
            emptyList()
        } else {
            state.skills
                .filter { needle.isEmpty() || it.name.lowercase().contains(needle) || it.id.contains(needle) }
                .take(5)
        }
        val mentionAgents = if (needle == null) {
            emptyList()
        } else {
            state.agents
                .filter { needle.isEmpty() || it.name.lowercase().contains(needle) }
                .take(5)
        }
        AnimatedVisibility(
            visible = mentionSkills.isNotEmpty() || mentionAgents.isNotEmpty(),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column {
                MentionPanel(
                    skills = mentionSkills,
                    agents = mentionAgents,
                    onPick = callbacks.onInsertMention,
                )
                Spacer(Modifier.height(Space.sm))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(
                modifier = Modifier
                    .padding(bottom = Space.xs)
                    .size(Size.control)
                    .clip(RoundedCornerShape(Radius.control))
                    .background(if (state.workspace.open) palette.raised else palette.surface)
                    .border(1.dp, palette.hairline, RoundedCornerShape(Radius.control))
                    .clickable(onClick = onOpenWorkspace)
                    .semantics {
                        contentDescription = if (state.workspace.open) {
                            "Workspace ${state.workspace.name.orEmpty()}"
                        } else {
                            "Open workspace"
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    tint = if (state.workspace.open) palette.accentInk else palette.textMuted,
                    modifier = Modifier.size(Size.icon),
                )
            }
            Spacer(Modifier.width(Space.sm))
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(Radius.panel))
                    .background(palette.surface)
                    .border(1.dp, palette.hairline, RoundedCornerShape(Radius.panel))
                    .padding(start = Space.lg, end = Space.xs, top = Space.xs, bottom = Space.xs),
                verticalAlignment = Alignment.Bottom,
            ) {
                BasicTextField(
                    value = state.input,
                    onValueChange = callbacks.onInput,
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = Space.md)
                        .semantics {
                            contentDescription = composerHint
                        },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.textPrimary),
                    cursorBrush = SolidColor(palette.accent),
                    maxLines = 6,
                    decorationBox = { inner ->
                        Box {
                            if (state.input.isEmpty()) {
                                Text(
                                    text = composerHint,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = palette.textMuted,
                                )
                            }
                            inner()
                        }
                    },
                )
                Spacer(Modifier.width(Space.sm))
                ComposerAction(state, callbacks.onSend, callbacks.onStop)
            }
        }
    }
}

@Composable
private fun AttachmentChip(path: String, onRemove: () -> Unit) {
    val palette = embersmith
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(Radius.keycap))
            .background(palette.raised)
            .border(1.dp, palette.hairline, RoundedCornerShape(Radius.keycap))
            .clickable(onClick = onRemove)
            .padding(start = Space.sm, end = Space.xs, top = Space.xxs, bottom = Space.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = path.substringAfterLast('/'),
            style = EmbersmithText.metaSmall,
            color = palette.textSecondary,
            maxLines = 1,
        )
        Spacer(Modifier.width(Space.xs))
        Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = "Remove $path",
            tint = palette.textMuted,
            modifier = Modifier.size(12.dp),
        )
    }
}

@Composable
private fun ComposerAction(state: ChatUiState, onSend: () -> Unit, onStop: () -> Unit) {
    val palette = embersmith
    val streaming = state.streaming
    val enabled = if (streaming) true else state.canSend

    Box(
        modifier = Modifier
            .padding(bottom = Space.xs)
            .size(Size.control)
            .clip(RoundedCornerShape(Radius.control))
            .background(
                when {
                    streaming -> palette.raised
                    enabled -> palette.accent
                    else -> palette.raised
                },
            )
            .clickable(enabled = enabled) { if (streaming) onStop() else onSend() },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = streaming,
            transitionSpec = {
                (fadeIn() + scaleIn(initialScale = 0.5f)) togetherWith
                    (fadeOut() + scaleOut(targetScale = 0.5f))
            },
            label = "composerAction",
        ) { isStreaming ->
            Icon(
                imageVector = if (isStreaming) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                contentDescription = stringResource(
                    if (isStreaming) R.string.chat_composer_stop else R.string.chat_composer_send,
                ),
                tint = when {
                    isStreaming -> palette.textPrimary
                    enabled -> palette.onAccent
                    else -> palette.textMuted
                },
                modifier = Modifier.size(if (isStreaming) 14.dp else Size.icon),
            )
        }
    }
}
