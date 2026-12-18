package dev.embersmith.app.ui.chat

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.embersmith.app.R
import dev.embersmith.app.data.model.ChatMessage
import dev.embersmith.app.data.model.MessageState
import dev.embersmith.app.data.model.ToolRun
import dev.embersmith.app.data.model.ToolRunState
import dev.embersmith.app.data.net.ProviderErrorKind
import dev.embersmith.app.data.workspace.UnifiedDiff
import dev.embersmith.app.ui.theme.EmbersmithPalette
import dev.embersmith.app.ui.theme.EmbersmithText
import dev.embersmith.app.ui.theme.Radius
import dev.embersmith.app.ui.theme.Size
import dev.embersmith.app.ui.theme.Space
import dev.embersmith.app.ui.theme.embersmith
import kotlinx.coroutines.delay

internal const val CARET = "caret"

private val timeFormatter: java.time.format.DateTimeFormatter =
    java.time.format.DateTimeFormatter.ofPattern("HH:mm")

internal fun formatTime(epochMillis: Long): String =
    java.time.Instant.ofEpochMilli(epochMillis)
        .atZone(java.time.ZoneId.systemDefault())
        .format(timeFormatter)

/** Callbacks for the actions available on a single message bubble. */
data class MessageCallbacks(
    val onRetry: () -> Unit,
    val onRegenerate: () -> Unit,
    val onUseFallback: () -> Unit,
    val onSwitchModel: () -> Unit,
    val onEdit: (String) -> Unit,
    val onDecideHunk: (String, String, Int, Boolean) -> Unit,
    val onApproveAll: (String, dev.embersmith.app.data.workspace.FileDiff) -> Unit,
    val onApplyDiff: (String, dev.embersmith.app.data.workspace.FileDiff) -> Unit,
    val onUndoDiff: (String, String) -> Unit,
)

@Composable
fun AssistantMessage(
    message: ChatMessage,
    isLast: Boolean,
    state: ChatUiState,
    callbacks: MessageCallbacks,
) {
    val palette = embersmith
    val blocks = remember(message.text) { parseBlocks(message.text) }
    val streaming = message.state == MessageState.Streaming
    val metadata = buildString {
        append(
            listOfNotNull(
                message.modelLabel?.takeIf { it.isNotBlank() },
                formatTime(message.createdAt),
            ).joinToString(" · "),
        )
        val tokensIn = message.tokensIn
        val tokensOut = message.tokensOut
        if (tokensIn != null || tokensOut != null) {
            append(" · ${tokensIn ?: 0}→${tokensOut ?: 0} tok")
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Text(
            text = metadata,
            style = EmbersmithText.metaSmall,
            color = palette.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(Space.sm))

        if (message.toolRuns.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                message.toolRuns.forEach { run -> ToolRunRow(run) }
            }
            Spacer(Modifier.height(Space.md))
        }

        if (message.text.isEmpty() && streaming) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StreamingCaret()
                Spacer(Modifier.width(Space.sm))
                Text(
                    text = stringResource(R.string.chat_working),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                )
            }
        } else {
            blocks.forEachIndexed { index, block ->
                when (block) {
                    is Block.Text -> MarkdownText(
                        text = block.text,
                        showCaret = streaming && index == blocks.lastIndex,
                    )

                    is Block.Code -> {
                        val diffs = remember(block) {
                            if (block.language.equals("diff", ignoreCase = true)) {
                                UnifiedDiff.parse(block.code)
                            } else {
                                emptyList()
                            }
                        }
                        if (diffs.isNotEmpty()) {
                            DiffBlock(
                                messageId = message.id,
                                diffs = diffs,
                                state = state,
                                callbacks = callbacks,
                            )
                        } else {
                            CodeBlock(block)
                        }
                    }
                }
                if (index != blocks.lastIndex) Spacer(Modifier.height(Space.md))
            }
            if (streaming && blocks.lastOrNull() is Block.Code) {
                Spacer(Modifier.height(Space.sm))
                StreamingCaret()
            }
        }

        if (message.state == MessageState.Failed) {
            ErrorFooter(message, isLast, state, callbacks)
        }

        if (!streaming && message.text.isNotBlank()) {
            CompleteFooter(message, isLast, callbacks)
        }
    }
}

@Composable
private fun ToolRunRow(run: ToolRun) {
    val palette = embersmith
    val tint = when (run.state) {
        ToolRunState.Running -> palette.accent
        ToolRunState.Complete -> palette.positive
        ToolRunState.Failed -> palette.negative
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.control))
            .background(palette.raised.copy(alpha = 0.55f))
            .padding(horizontal = Space.md, vertical = Space.sm),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier
                .padding(top = 6.dp)
                .size(Size.dot)
                .clip(CircleShape)
                .background(tint),
        )
        Spacer(Modifier.width(Space.sm))
        Column(Modifier.weight(1f)) {
            Text(
                text = run.title,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
            )
            if (run.detail.isNotBlank()) {
                Text(
                    text = run.detail,
                    style = EmbersmithText.metaSmall,
                    color = palette.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = when (run.state) {
                ToolRunState.Running -> "Running"
                ToolRunState.Complete -> "Done"
                ToolRunState.Failed -> "Failed"
            },
            style = EmbersmithText.metaSmall,
            color = tint,
        )
    }
}

@Composable
private fun ErrorFooter(
    message: ChatMessage,
    isLast: Boolean,
    state: ChatUiState,
    callbacks: MessageCallbacks,
) {
    val palette = embersmith
    val retryAt: Long? = message.retryAfterAt
    var now by remember(retryAt) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(retryAt) {
        if (retryAt != null) {
            while (true) {
                now = System.currentTimeMillis()
                if (now >= retryAt) break
                delay(250)
            }
        }
    }
    val remaining = if (retryAt != null) ((retryAt - now + 999) / 1000).coerceAtLeast(0) else 0

    Column(Modifier.padding(top = Space.md)) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .padding(top = 6.dp)
                    .size(Size.dot)
                    .clip(CircleShape)
                    .background(palette.negative),
            )
            Spacer(Modifier.width(Space.sm))
            Column(Modifier.weight(1f)) {
                Text(
                    text = message.error ?: stringResource(R.string.chat_error_generic),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                )
                message.errorKind?.let { kind ->
                    Text(
                        text = errorHint(kind),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textMuted,
                        modifier = Modifier.padding(top = Space.xxs),
                    )
                }
            }
        }
        if (isLast) {
            Row(
                modifier = Modifier.padding(top = Space.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                TextButton(
                    onClick = callbacks.onRetry,
                    enabled = remaining == 0L,
                    contentPadding = PaddingValues(horizontal = Space.sm, vertical = Space.xs),
                ) {
                    Text(
                        text = if (remaining in 1..51) {
                            "Retry in ${remaining}s"
                        } else {
                            stringResource(R.string.chat_error_retry)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (remaining == 0L) palette.accentInk else palette.textMuted,
                    )
                }
                val fallback = state.fallbackModel
                if (fallback != null) {
                    TextButton(
                        onClick = callbacks.onUseFallback,
                        contentPadding = PaddingValues(horizontal = Space.sm, vertical = Space.xs),
                    ) {
                        Text(
                            text = "Use ${fallback.label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accentInk,
                        )
                    }
                }
                if (message.errorKind != ProviderErrorKind.Network) {
                    TextButton(
                        onClick = callbacks.onSwitchModel,
                        contentPadding = PaddingValues(horizontal = Space.sm, vertical = Space.xs),
                    ) {
                        Text(
                            text = stringResource(R.string.chat_error_switch_model),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textSecondary,
                        )
                    }
                }
            }
        }
    }
}

private fun errorHint(kind: ProviderErrorKind): String = when (kind) {
    ProviderErrorKind.Auth -> "Update this provider's key in Settings, or switch model."
    ProviderErrorKind.NotFound -> "Pick another model; the offered fallback is the next one."
    ProviderErrorKind.RateLimit -> "Wait out the countdown, or switch model."
    ProviderErrorKind.Quota -> "This key has no quota or credits left; switch model or provider."
    ProviderErrorKind.TooLong -> "Start a new session or detach files, then try again."
    ProviderErrorKind.Server -> "The provider is having trouble; retry in a moment or switch model."
    ProviderErrorKind.Network -> "Check your connection and retry."
    ProviderErrorKind.BadResponse -> "Try again or switch model."
}

@Composable
private fun CompleteFooter(message: ChatMessage, isLast: Boolean, callbacks: MessageCallbacks) {
    val palette = embersmith
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    Row(
        modifier = Modifier.padding(top = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        TextButton(
            onClick = {
                clipboard.setText(AnnotatedString(message.text))
                copied = true
            },
            contentPadding = PaddingValues(horizontal = Space.sm, vertical = Space.xs),
        ) {
            Text(
                text = stringResource(if (copied) R.string.chat_copied_reply else R.string.chat_copy_reply),
                style = MaterialTheme.typography.labelMedium,
                color = if (copied) palette.positive else palette.textSecondary,
            )
        }
        if (isLast) {
            TextButton(
                onClick = callbacks.onRegenerate,
                contentPadding = PaddingValues(horizontal = Space.sm, vertical = Space.xs),
            ) {
                Text(
                    text = stringResource(R.string.chat_regenerate),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textSecondary,
                )
            }
        }
    }
}

/** The signature detail: a block cursor in ember, alive only while text is arriving. */
@Composable
fun StreamingCaret() {
    val palette = embersmith
    val transition = rememberInfiniteTransition(label = "caret")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "caretAlpha",
    )

    Box(
        Modifier
            .size(width = 2.dp, height = 16.dp)
            .background(palette.accent.copy(alpha = alpha)),
    )
}

@Composable
private fun CodeBlock(block: Block.Code) {
    val palette = embersmith
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    val highlighted = remember(block.code, block.language, palette) {
        highlightedCode(block.code, block.language, palette)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.card))
            .background(palette.deepest)
            .border(1.dp, palette.hairline, RoundedCornerShape(Radius.card)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Space.lg, end = Space.xs, top = Space.sm, bottom = Space.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = block.language ?: "code",
                style = EmbersmithText.metaSmall,
                color = palette.textMuted,
            )
            IconButton(
                onClick = {
                    clipboard.setText(AnnotatedString(block.code))
                    copied = true
                },
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                    contentDescription = stringResource(
                        if (copied) R.string.code_copied else R.string.code_copy,
                    ),
                    tint = if (copied) palette.positive else palette.textMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        HorizontalDivider(color = palette.hairline)
        SelectionContainer {
            Text(
                text = highlighted,
                style = EmbersmithText.code,
                color = palette.textPrimary,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(Space.lg),
            )
        }
    }
}

internal fun highlightedCode(code: String, language: String?, palette: EmbersmithPalette): AnnotatedString =
    buildAnnotatedString {
        tokenize(code, language).forEach { token ->
            val color = when (token.type) {
                TokenType.Plain -> palette.textPrimary
                TokenType.Keyword -> palette.syntaxKeyword
                TokenType.String -> palette.syntaxString
                TokenType.Comment -> palette.syntaxComment
                TokenType.Number -> palette.syntaxNumber
                TokenType.Annotation -> palette.syntaxAnnotation
            }
            withStyle(SpanStyle(color = color)) { append(token.text) }
        }
    }
