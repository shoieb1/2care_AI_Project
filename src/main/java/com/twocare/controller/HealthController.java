package com.twocare.controller;

import com.twocare.config.AppConfig;
import com.twocare.service.LanguageService;
import com.twocare.service.LatencyMetrics;
import com.twocare.service.MemoryService;
import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Health check and system info endpoints.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class HealthController {

	@Autowired
    private final AppConfig appConfig;
	@Autowired
    private final MemoryService memoryService;
	@Autowired
    private final LanguageService languageService;
	@Autowired
    private final LatencyMetrics latencyMetrics;

    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("stt_provider", appConfig.getSttProvider());
        config.put("tts_provider", appConfig.getTtsProvider());
        config.put("llm_model", appConfig.getEffectiveLlmModel());
        config.put("target_latency_ms", 450);
        config.put("openai_configured", appConfig.getOpenaiApiKey() != null && !appConfig.getOpenaiApiKey().isBlank());
        config.put("active_sessions", memoryService.getActiveSessionCount());
        config.put("known_patients", memoryService.getKnownPatientCount());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "healthy");
        result.put("version", "1.0.0");
        result.put("timestamp", LocalDateTime.now().toString());
        result.put("config", config);
        return result;
    }

    @GetMapping("/latency")
    public Map<String, Object> latency() {
        return latencyMetrics.getAggregates();
    }

    @GetMapping("/languages")
    public Map<String, Object> languages() {
        return Map.of("languages", languageService.getSupportedLanguagesMap());
    }
}
