package com.smartstock.module.ai.client;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Locale;

/**
 * Strongly-typed AI gateway configuration bound from {@code app.ai.*}.
 */
@ConfigurationProperties(prefix = "app.ai")
public record AiProperties(
        String provider,
        int visionTimeoutSeconds,
        int alertTimeoutSeconds,
        int retryMaxAttempts,
        long retryBackoffMs,
        GeminiProperties gemini,
        OpenRouterProperties openrouter
) {
    private static final String DEFAULT_GEMINI_BASE_URL = "https://generativelanguage.googleapis.com";
    private static final String DEFAULT_GEMINI_MODEL = "gemini-2.5-flash";
    private static final String DEFAULT_OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1";
    private static final String DEFAULT_OPENROUTER_MODEL = "google/gemini-2.5-flash";

    public AiProperties {
        provider = (provider == null || provider.isBlank()) ? "GEMINI" : provider.trim().toUpperCase(Locale.ROOT);
        visionTimeoutSeconds = visionTimeoutSeconds <= 0 ? 45 : visionTimeoutSeconds;
        alertTimeoutSeconds = alertTimeoutSeconds <= 0 ? 30 : alertTimeoutSeconds;
        retryMaxAttempts = Math.max(0, retryMaxAttempts);
        retryBackoffMs = Math.max(0L, retryBackoffMs);
        gemini = gemini == null
                ? new GeminiProperties("", DEFAULT_GEMINI_BASE_URL, DEFAULT_GEMINI_MODEL)
                : gemini;
        openrouter = openrouter == null
                ? new OpenRouterProperties("", DEFAULT_OPENROUTER_BASE_URL, DEFAULT_OPENROUTER_MODEL)
                : openrouter;
    }

    public record GeminiProperties(String apiKey, String baseUrl, String model) {
        public GeminiProperties {
            apiKey = apiKey == null ? "" : apiKey.trim();
            baseUrl = (baseUrl == null || baseUrl.isBlank())
                    ? DEFAULT_GEMINI_BASE_URL
                    : stripTrailingSlash(baseUrl.trim());
            model = (model == null || model.isBlank()) ? DEFAULT_GEMINI_MODEL : model.trim();
        }

        @Override
        public String toString() {
            return "GeminiProperties[apiKey=***, baseUrl=" + baseUrl + ", model=" + model + "]";
        }
    }

    public record OpenRouterProperties(String apiKey, String baseUrl, String model) {
        public OpenRouterProperties {
            apiKey = apiKey == null ? "" : apiKey.trim();
            baseUrl = (baseUrl == null || baseUrl.isBlank())
                    ? DEFAULT_OPENROUTER_BASE_URL
                    : stripTrailingSlash(baseUrl.trim());
            model = (model == null || model.isBlank()) ? DEFAULT_OPENROUTER_MODEL : model.trim();
        }

        @Override
        public String toString() {
            return "OpenRouterProperties[apiKey=***, baseUrl=" + baseUrl + ", model=" + model + "]";
        }
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
