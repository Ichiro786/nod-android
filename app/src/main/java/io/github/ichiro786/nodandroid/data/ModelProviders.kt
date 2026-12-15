package io.github.ichiro786.nodandroid.data

internal data class ModelProvider(
    val id: String,
    val name: String,
    val keyUrl: String? = null,
    val featured: Boolean = false,
    val bundled: Boolean = false,
) {
    val endpoint get() = id == "compatible" || id == "bifrost"
    fun matches(query: String) = name.contains(query.trim(), ignoreCase = true) ||
        id.contains(query.trim(), ignoreCase = true)
}

// Nod v0.10.16 src/shared/models.ts, modelProviders, modelProviderNames and modelProviderInfo.
internal val modelProviders = listOf(
    ModelProvider("openai", "OpenAI", "https://platform.openai.com/api-keys", featured = true),
    ModelProvider("anthropic", "Anthropic", "https://console.anthropic.com/settings/keys", featured = true),
    ModelProvider("google", "Google Gemini", "https://aistudio.google.com/api-keys", featured = true),
    ModelProvider("openrouter", "OpenRouter", "https://openrouter.ai/settings/keys", featured = true),
    ModelProvider("hostinger", "Hostinger AI Router", "https://hpanel.hostinger.com/ai-router", featured = true),
    ModelProvider("amazon-bedrock", "Amazon Bedrock", "https://console.aws.amazon.com/bedrock"),
    ModelProvider("google-vertex", "Google Vertex AI", "https://console.cloud.google.com/apis/credentials"),
    ModelProvider("azure", "Azure OpenAI", "https://ai.azure.com"),
    ModelProvider("ant-ling", "Ant Ling", "https://chat.ant-ling.com/open", bundled = true),
    ModelProvider("baseten", "Baseten", "https://app.baseten.co/settings/api_keys", bundled = true),
    ModelProvider("cerebras", "Cerebras", "https://cloud.cerebras.ai"),
    ModelProvider("cloudflare-workers-ai", "Cloudflare Workers AI", "https://dash.cloudflare.com"),
    ModelProvider("cloudflare-ai-gateway", "Cloudflare AI Gateway", "https://dash.cloudflare.com"),
    ModelProvider("deepseek", "DeepSeek", "https://platform.deepseek.com/api_keys"),
    ModelProvider("fireworks", "Fireworks AI", "https://app.fireworks.ai/settings/users/api-keys", bundled = true),
    ModelProvider("groq", "Groq", "https://console.groq.com/keys"),
    ModelProvider("huggingface", "Hugging Face", "https://huggingface.co/settings/tokens", bundled = true),
    ModelProvider("kimi-coding", "Kimi Coding China", "https://www.kimi.com/code/console", bundled = true),
    ModelProvider("meta", "Meta", "https://dev.meta.ai", bundled = true),
    ModelProvider("minimax", "MiniMax", "https://platform.minimax.io", bundled = true),
    ModelProvider("minimax-cn", "MiniMax China", "https://platform.minimaxi.com", bundled = true),
    ModelProvider("mistral", "Mistral", "https://console.mistral.ai/api-keys"),
    ModelProvider("moonshotai", "Moonshot AI", "https://platform.moonshot.ai/console/api-keys"),
    ModelProvider("moonshotai-cn", "Moonshot AI China", "https://platform.moonshot.cn/console/api-keys"),
    ModelProvider("nvidia", "NVIDIA", "https://build.nvidia.com"),
    ModelProvider("opencode", "OpenCode Zen", "https://opencode.ai/auth", bundled = true),
    ModelProvider("opencode-go", "OpenCode Go", "https://opencode.ai/auth", bundled = true),
    ModelProvider("qwen-token-plan", "Qwen Token Plan", "https://modelstudio.console.alibabacloud.com", bundled = true),
    ModelProvider("qwen-token-plan-cn", "Qwen Token Plan China", "https://bailian.console.aliyun.com", bundled = true),
    ModelProvider("qwen-token-plan-individual", "Qwen Token Plan Individual", "https://modelstudio.console.alibabacloud.com", bundled = true),
    ModelProvider("radius", "Radius", "https://radius.earendil.com/enter"),
    ModelProvider("together", "Together AI", "https://api.together.ai/settings/projects/~current/api-keys"),
    ModelProvider("vercel-ai-gateway", "Vercel AI Gateway", "https://vercel.com/dashboard/ai-gateway", bundled = true),
    ModelProvider("xai", "xAI", "https://console.x.ai"),
    ModelProvider("xiaomi", "Xiaomi MiMo", "https://platform.xiaomimimo.com", bundled = true),
    ModelProvider("xiaomi-token-plan-ams", "Xiaomi Token Plan Amsterdam", "https://platform.xiaomimimo.com", bundled = true),
    ModelProvider("xiaomi-token-plan-cn", "Xiaomi Token Plan China", "https://platform.xiaomimimo.com", bundled = true),
    ModelProvider("xiaomi-token-plan-sgp", "Xiaomi Token Plan Singapore", "https://platform.xiaomimimo.com", bundled = true),
    ModelProvider("zai", "Z.AI", "https://z.ai/manage-apikey/apikey-list", bundled = true),
    ModelProvider("zai-coding-cn", "Z.AI Coding China", "https://open.bigmodel.cn", bundled = true),
    ModelProvider("bifrost", "Bifrost"),
    ModelProvider("compatible", "OpenAI-compatible"),
)

internal val openAiRegions = linkedMapOf(
    "global" to "Global",
    "eu" to "Europe (EEA + Switzerland)",
    "us" to "United States",
    "au" to "Australia",
    "ca" to "Canada",
    "in" to "India",
    "jp" to "Japan",
    "sg" to "Singapore",
    "kr" to "South Korea",
    "ae" to "United Arab Emirates",
    "gb" to "United Kingdom",
)
