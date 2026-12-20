package dev.embersmith.app.ui.chat

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import dev.embersmith.app.data.model.ModelCatalog
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.ui.theme.EmbersmithTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Reproduction harness for the model-search crash: the sheet is composed for real,
 * the search field is driven through its semantics, and expansion is toggled. Any
 * composition/applier error fails the test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ModelSwitcherSheetTest {

    @get:Rule
    val compose = createComposeRule()

    private fun state() = ChatUiState(
        model = ModelCatalog.defaultFor(ProviderId.Nvidia),
        models = ModelCatalog.byProvider,
        configuredProviders = ProviderId.entries.toSet(),
    )

    private fun content() {
        compose.setContent {
            EmbersmithTheme(darkTheme = true) {
                ModelSwitcherSheet(
                    state = state(),
                    onPick = {},
                    onRefresh = {},
                    onRefreshAll = {},
                    onDismissError = {},
                    onDismiss = {},
                )
            }
        }
    }

    private fun field() = compose.onNode(hasSetTextAction())

    private fun type(text: String) {
        field().performTextInput(text)
        compose.waitForIdle()
    }

    @Test
    fun a_single_character() {
        content()
        type("g")
    }

    @Test
    fun b_word_gpt() {
        content()
        type("gpt")
    }

    @Test
    fun c_word_qwen() {
        content()
        type("qwen")
    }

    @Test
    fun d_word_zzz() {
        content()
        type("zzz")
    }

    @Test
    fun e_clear_after_typing() {
        content()
        type("g")
        field().performTextClearance()
        compose.waitForIdle()
    }

    @Test
    fun f_all_then_type() {
        content()
        compose.onNodeWithText("Show Every Model").performClick()
        compose.waitForIdle()
        type("gpt")
    }

    @Test
    fun expanding_every_model_does_not_crash() {
        content()
        compose.onNodeWithText("Show Every Model").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Show Every Model").performClick()
        compose.waitForIdle()
    }
}
