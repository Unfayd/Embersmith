package dev.embersmith.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.embersmith.app.R
import dev.embersmith.app.data.model.ModelBrand
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.settings.ProviderState
import dev.embersmith.app.ui.chat.BrandIcon
import dev.embersmith.app.ui.theme.EmbersmithText
import dev.embersmith.app.ui.theme.Radius
import dev.embersmith.app.ui.theme.Space
import dev.embersmith.app.ui.theme.embersmith

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddKeySheet(
    initialProvider: ProviderId?,
    providers: List<ProviderState>,
    status: KeySheetStatus,
    onClearError: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (ProviderId, String, String?) -> Unit,
    onRemove: (ProviderId) -> Unit,
) {
    val palette = embersmith
    val uriHandler = LocalUriHandler.current

    var provider by remember {
        mutableStateOf(
            initialProvider
                ?: providers.firstOrNull { !it.configured }?.provider
                ?: ProviderId.Gemini,
        )
    }
    var key by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    val isConfigured = providers.firstOrNull { it.provider == provider }?.configured == true
    val canSave = key.trim().length >= 8 && (!provider.needsAccountId || accountId.isNotBlank())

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
                text = stringResource(R.string.key_sheet_title),
                style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                color = palette.textPrimary,
            )
            Spacer(Modifier.height(Space.xl))

            Text(
                text = stringResource(R.string.key_sheet_provider),
                style = EmbersmithText.meta,
                color = palette.textMuted,
            )
            Spacer(Modifier.height(Space.sm))
            providers.forEach { state ->
                ProviderOptionRow(
                    provider = state.provider,
                    selected = state.provider == provider,
                    configured = state.configured,
                    freeTier = state.freeTier == true,
                    onSelect = {
                        provider = state.provider
                        key = ""
                        accountId = ""
                        visible = false
                        onClearError()
                    },
                )
            }

            Spacer(Modifier.height(Space.lg))

            if (provider.needsAccountId) {
                KeyField(
                    value = accountId,
                    onValueChange = {
                        accountId = it
                        onClearError()
                    },
                    label = stringResource(R.string.key_sheet_account_id),
                    placeholder = stringResource(R.string.key_sheet_account_hint),
                    keyboardType = KeyboardType.Ascii,
                )
                Spacer(Modifier.height(Space.md))
            }

            KeyField(
                value = key,
                onValueChange = {
                    key = it
                    onClearError()
                },
                label = provider.keyLabel,
                placeholder = provider.keyHint,
                keyboardType = KeyboardType.Password,
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                trailing = {
                    TextButton(onClick = { visible = !visible }) {
                        Text(
                            text = stringResource(
                                if (visible) R.string.key_sheet_hide else R.string.key_sheet_show,
                            ),
                            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                            color = palette.textSecondary,
                        )
                    }
                },
            )

            Spacer(Modifier.height(Space.sm))
            TextButton(
                onClick = { uriHandler.openUri(provider.consoleUrl) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Space.sm),
            ) {
                Text(
                    text = stringResource(R.string.key_sheet_get_key),
                    style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                    color = palette.accentInk,
                )
            }

            Spacer(Modifier.height(Space.lg))

            if (status.error != null) {
                Row(
                    modifier = Modifier.padding(bottom = Space.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(palette.negative),
                    )
                    Spacer(Modifier.width(Space.sm))
                    Text(
                        text = status.error,
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                    )
                }
            }

            Button(
                onClick = { onSave(provider, key, accountId.ifBlank { null }) },
                enabled = canSave && !status.saving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                shape = RoundedCornerShape(Radius.control),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent,
                    disabledContainerColor = palette.raised,
                    disabledContentColor = palette.textMuted,
                ),
            ) {
                Text(
                    text = stringResource(
                        if (status.saving) R.string.key_sheet_saving else R.string.key_sheet_save,
                    ),
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                )
            }

            if (isConfigured) {
                Spacer(Modifier.height(Space.sm))
                TextButton(
                    onClick = { onRemove(provider) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.key_sheet_remove),
                        style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                        color = palette.negative,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderOptionRow(
    provider: ProviderId,
    selected: Boolean,
    configured: Boolean,
    freeTier: Boolean,
    onSelect: () -> Unit,
) {
    val palette = embersmith
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable(onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = palette.accent,
                unselectedColor = palette.textMuted,
            ),
        )
        Spacer(Modifier.width(Space.sm))
        BrandIcon(
            brand = ModelBrand.forProvider(provider),
            size = 16.dp,
            modifier = Modifier.padding(end = Space.sm),
        )
        Text(
            text = provider.label + if (freeTier) " · free" else "",
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = palette.textPrimary,
        )
        if (configured) {
            Spacer(Modifier.width(Space.sm))
            Text(
                text = stringResource(R.string.settings_provider_connected),
                style = EmbersmithText.metaSmall,
                color = palette.textMuted,
            )
        }
    }
}

@Composable
private fun KeyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    keyboardType: KeyboardType,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: @Composable (() -> Unit)? = null,
) {
    val palette = embersmith
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = {
            Text(
                text = label,
                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
            )
        },
        placeholder = {
            Text(
                text = placeholder,
                style = EmbersmithText.code,
                color = palette.textMuted,
            )
        },
        textStyle = EmbersmithText.code.copy(color = palette.textPrimary),
        singleLine = true,
        visualTransformation = visualTransformation,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            autoCorrectEnabled = false,
        ),
        trailingIcon = trailing,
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
