package dev.embersmith.app.ui.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.embersmith.app.ui.theme.Motion
import dev.embersmith.app.ui.theme.Radius
import dev.embersmith.app.ui.theme.Space
import dev.embersmith.app.ui.theme.embersmith
import kotlinx.coroutines.delay

/**
 * Copy with a little life: the icon swaps to a check with a scale pop, the tint warms to
 * the positive colour, and a haptic confirms the tap. The label is optional so the same
 * control works in a code header and in a text footer.
 */
@Composable
fun CopyAction(
    text: String,
    modifier: Modifier = Modifier,
    tint: Color = embersmith.textSecondary,
    label: String? = null,
    copiedLabel: String = "Copied",
    contentPadding: PaddingValues = PaddingValues(horizontal = Space.sm, vertical = Space.xs),
) {
    val palette = embersmith
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    val color by animateColorAsState(
        targetValue = if (copied) palette.positive else tint,
        animationSpec = tween(durationMillis = Motion.Quick, easing = Motion.Easing),
        label = "copyTint",
    )

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(Radius.keycap))
            .clickable {
                clipboard.setText(AnnotatedString(text))
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                copied = true
            }
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(
            targetState = copied,
            transitionSpec = {
                (scaleIn(initialScale = 0.6f) + fadeIn()) togetherWith
                    (scaleOut(targetScale = 0.6f) + fadeOut())
            },
            label = "copyIcon",
        ) { isCopied ->
            Icon(
                imageVector = if (isCopied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                contentDescription = if (isCopied) copiedLabel else "Copy",
                tint = color,
                modifier = Modifier.size(16.dp),
            )
        }
        if (label != null) {
            Spacer(Modifier.width(Space.xs))
            AnimatedContent(targetState = copied, label = "copyLabel") { isCopied ->
                Text(
                    text = if (isCopied) copiedLabel else label,
                    style = MaterialTheme.typography.labelMedium,
                    color = color,
                )
            }
        }
    }
}
