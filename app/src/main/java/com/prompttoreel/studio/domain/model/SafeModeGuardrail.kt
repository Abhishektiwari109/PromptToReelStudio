package com.prompttoreel.studio.domain.model

object SafeModeGuardrail {
    private val blockedBrandTokens = listOf(
        "nike", "adidas", "apple logo", "iphone logo", "coca-cola", "pepsi",
        "starbucks", "mcdonald", "google logo", "meta logo", "microsoft logo",
        "amazon logo", "tesla logo", "gucci", "louis vuitton", "rolex",
        "watermark", "corporate logo", "brand logo", "trademark"
    )

    const val VISUAL_DIRECTIVE =
        "editorial illustration, no brand logos, no trademarks, no corporate watermarks, clean unbranded composition"

    fun applyToVisualPrompt(prompt: String, safeModeEnabled: Boolean): String {
        if (!safeModeEnabled) return prompt
        var sanitized = prompt
        blockedBrandTokens.forEach { token ->
            sanitized = sanitized.replace(Regex("\\b${Regex.escape(token)}\\b", RegexOption.IGNORE_CASE), "unbranded object")
        }
        return "$sanitized, $VISUAL_DIRECTIVE"
    }

    fun systemPromptClause(safeModeEnabled: Boolean): String {
        return if (safeModeEnabled) {
            "STRICT SAFE MODE: Never include brand names, corporate logos, trademarks, watermarks, or sensationalist clickbait. Keep visuals editorial, unbranded, and ethically grounded."
        } else {
            "Keep visuals clear, cinematic, and cohesive."
        }
    }
}
