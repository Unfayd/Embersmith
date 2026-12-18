package dev.embersmith.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.embersmith.app.data.skills.Skill
import dev.embersmith.app.ui.theme.EmbersmithText
import dev.embersmith.app.ui.theme.Radius
import dev.embersmith.app.ui.theme.Space
import dev.embersmith.app.ui.theme.embersmith

@OptIn(ExperimentalMaterial3Api::class)
/**
 * Install and remove SKILL.md packs. A repository may hold one skill or many; every
 * SKILL.md found becomes its own entry, named from its frontmatter.
 */
@Composable
fun SkillSheet(
    skills: List<Skill>,
    status: SkillSheetStatus,
    onClearStatus: () -> Unit,
    onInstall: (String) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = embersmith
    var url by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        contentColor = palette.textPrimary,
        shape = RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet),
        scrimColor = Color.Black.copy(alpha = 0.5f),
        dragHandle = {
            Box(
                Modifier
                    .padding(vertical = Space.md)
                    .size(width = 32.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(palette.hairline),
            )
        },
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
                text = "Add skills",
                style = MaterialTheme.typography.titleLarge,
                color = palette.textPrimary,
            )
            Spacer(Modifier.height(Space.sm))
            Text(
                text = "Paste a public GitHub repository link. Embersmith downloads it, finds " +
                    "every SKILL.md and installs each skill. Skills are instructions only; " +
                    "scripts in a repository are never run.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
            )
            Spacer(Modifier.height(Space.lg))

            OutlinedTextField(
                value = url,
                onValueChange = {
                    url = it
                    onClearStatus()
                },
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(
                        text = "Repository link",
                        style = MaterialTheme.typography.labelMedium,
                    )
                },
                placeholder = {
                    Text(
                        text = "https://github.com/owner/repo",
                        style = EmbersmithText.code,
                        color = palette.textMuted,
                    )
                },
                textStyle = EmbersmithText.code.copy(color = palette.textPrimary),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    autoCorrectEnabled = false,
                ),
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
            Spacer(Modifier.height(Space.md))

            status.error?.let { error ->
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.negative,
                    modifier = Modifier.padding(bottom = Space.sm),
                )
            }
            status.message?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.positive,
                    modifier = Modifier.padding(bottom = Space.sm),
                )
            }

            Button(
                onClick = { onInstall(url) },
                enabled = !status.installing && url.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(Radius.control),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent,
                    disabledContainerColor = palette.raised,
                    disabledContentColor = palette.textMuted,
                ),
            ) {
                if (status.installing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = palette.onAccent,
                    )
                    Spacer(Modifier.width(Space.sm))
                    Text("Installing…", style = MaterialTheme.typography.labelLarge)
                } else {
                    Text("Install", style = MaterialTheme.typography.labelLarge)
                }
            }

            if (skills.isNotEmpty()) {
                Spacer(Modifier.height(Space.xl))
                Text(text = "Installed", style = EmbersmithText.meta, color = palette.textMuted)
                Spacer(Modifier.height(Space.sm))
                skills.forEach { skill ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = Space.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "@" + skill.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = palette.textPrimary,
                            )
                            if (skill.source.isNotBlank()) {
                                Text(
                                    text = skill.source,
                                    style = EmbersmithText.metaSmall,
                                    color = palette.textMuted,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
                            }
                        }
                        TextButton(onClick = { onRemove(skill.id) }) {
                            Text(
                                text = "Remove",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.negative,
                            )
                        }
                    }
                }
            }
        }
    }
}
