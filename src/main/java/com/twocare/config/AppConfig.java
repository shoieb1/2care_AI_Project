package com.twocare.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;
import java.util.List;

/**
 * 2Care.AI — Application Configuration
 * Centralized settings loaded from application.properties / environment variables.
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "app")
public class AppConfig {

    // ── AI Provider Keys ─────────────────────────────────────
    private String openaiApiKey = "";
    private String deepgramApiKey = "";
    private String elevenlabsApiKey = "";

    // ── Model Configuration ──────────────────────────────────
    private String llmModel = "llama-3.1-8b-instant";
    private String sttProvider = "deepgram";
    private String ttsProvider = "browser";
    private String elevenlabsVoiceId = "21m00Tcm4TlvDq8ikWAM";
    private String openaiTtsVoice = "nova";

    // ── Voice Pipeline ───────────────────────────────────────
    private int audioSampleRate = 16000;
    private double vadSensitivity = 0.5;
    private double maxSilenceDuration = 1.5;

    // ── Language Settings ────────────────────────────────────
    private String defaultLanguage = "en";
    private String supportedLanguages = "en,hi,ta";

    // ── Campaign Settings ────────────────────────────────────
    private int maxConcurrentCalls = 5;
    private int campaignRetryAttempts = 3;
    private int campaignRetryDelay = 300;

    // ── SMTP ─────────────────────────────────────────────────
    private String smtpDisplayName = "2Care Appointments";

    // ── WhatsApp Business Cloud API ──────────────────────────
    private boolean whatsappEnabled = false;
    private String whatsappPhoneId = "";
    private String whatsappToken = "";
    private String whatsappVerifyToken = "2care_whatsapp_secret";

    // ── Debug ────────────────────────────────────────────────
    private boolean debug = true;

    /**
     * Return supported languages as a list.
     */
    public List<String> getSupportedLanguageList() {
        return Arrays.stream(supportedLanguages.split(","))
                .map(String::trim)
                .toList();
    }

    /**
     * Check if Groq API is being used (key starts with gsk_).
     */
    public boolean isGroq() {
        return openaiApiKey != null && openaiApiKey.startsWith("gsk_");
    }

    /**
     * Get the effective LLM model, auto-switching for Groq.
     */
    public String getEffectiveLlmModel() {
        if (isGroq() && (llmModel.contains("gpt-") || llmModel.equals("gpt-4o"))) {
            return "llama-3.1-8b-instant";
        }
        return llmModel;
    }

    /**
     * Get the base URL for the LLM API.
     */
    public String getLlmBaseUrl() {
        return isGroq() ? "https://api.groq.com/openai/v1" : "https://api.openai.com/v1";
    }
}
