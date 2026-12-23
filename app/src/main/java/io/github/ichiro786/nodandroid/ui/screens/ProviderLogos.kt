package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.R

// nod-v0.11.2 src/web/components/models.tsx, modelProviderLogos
internal fun providerLogo(provider: String): Int? = when (provider) {
    "openai" -> R.drawable.model_openai
    "anthropic" -> R.drawable.model_anthropic
    "google" -> R.drawable.model_google
    "openrouter" -> R.drawable.model_openrouter
    "hostinger" -> R.drawable.model_hostinger
    "amazon-bedrock" -> R.drawable.model_amazon_bedrock
    "google-vertex" -> R.drawable.model_google_vertex
    "azure" -> R.drawable.model_azure
    "ant-ling" -> R.drawable.model_ant_ling
    "baseten" -> R.drawable.model_baseten
    "cerebras" -> R.drawable.model_cerebras
    "cloudflare-workers-ai", "cloudflare-ai-gateway" -> R.drawable.model_cloudflare
    "deepseek" -> R.drawable.model_deepseek
    "fireworks" -> R.drawable.model_fireworks
    "groq" -> R.drawable.model_groq
    "huggingface" -> R.drawable.model_huggingface
    "kimi-coding" -> R.drawable.model_kimi
    "meta" -> R.drawable.model_meta
    "minimax", "minimax-cn" -> R.drawable.model_minimax
    "mistral" -> R.drawable.model_mistral
    "moonshotai", "moonshotai-cn" -> R.drawable.model_moonshot
    "nvidia" -> R.drawable.model_nvidia
    "opencode" -> R.drawable.model_opencode
    "opencode-go" -> R.drawable.model_opencode_go
    "qwen-token-plan", "qwen-token-plan-cn", "qwen-token-plan-individual" -> R.drawable.model_qwen
    "radius" -> R.drawable.model_radius
    "together" -> R.drawable.model_together
    "vercel-ai-gateway" -> R.drawable.model_vercel
    "xai" -> R.drawable.model_xai
    "xiaomi", "xiaomi-token-plan-ams", "xiaomi-token-plan-cn", "xiaomi-token-plan-sgp" -> R.drawable.model_xiaomi
    "zai", "zai-coding-cn" -> R.drawable.model_zai
    "bifrost" -> R.drawable.model_bifrost
    "compatible" -> R.drawable.model_server
    else -> null
}
