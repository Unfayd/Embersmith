package dev.embersmith.app.ui.chat

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.embersmith.app.R
import dev.embersmith.app.data.model.ModelBrand

/**
 * Small brand mark for a model family. Null brands render nothing, so unknown models keep
 * the row clean instead of showing a placeholder.
 */
@Composable
fun BrandIcon(
    brand: ModelBrand?,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
) {
    val resource = when (brand) {
        null -> return
        ModelBrand.OpenAI -> R.drawable.brand_openai
        ModelBrand.Gemini -> R.drawable.brand_gemini
        ModelBrand.Kimi -> R.drawable.brand_kimi
        ModelBrand.Qwen -> R.drawable.brand_qwen
        ModelBrand.Llama -> R.drawable.brand_llama
        ModelBrand.Mistral -> R.drawable.brand_mistral
        ModelBrand.DeepSeek -> R.drawable.brand_deepseek
        ModelBrand.Glm -> R.drawable.brand_glm
        ModelBrand.Nvidia -> R.drawable.brand_nvidia
        ModelBrand.Cloudflare -> R.drawable.brand_cloudflare
        ModelBrand.Groq -> R.drawable.brand_groq
        ModelBrand.OpenRouter -> R.drawable.brand_openrouter
        ModelBrand.Anthropic -> R.drawable.brand_anthropic
    }
    Image(
        painter = painterResource(resource),
        contentDescription = null,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size / 4)),
    )
}
