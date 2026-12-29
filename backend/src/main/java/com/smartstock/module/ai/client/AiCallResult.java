package com.smartstock.module.ai.client;

/**
 * Result wrapper returned by {@link AiProviderClient} capturing parsed structured output,
 * raw response text, provider/model metadata, token usage, and measured latency.
 */
public record AiCallResult<T>(
        T parsed,
        String rawResponse,
        String providerName,
        String modelName,
        Integer promptTokens,
        Integer completionTokens,
        int latencyMs
) {
}
