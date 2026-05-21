package com.twocare.service;

import com.twocare.config.AppConfig;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Language detection and management service.
 */
@Service
@Slf4j
public class LanguageService {

	@Autowired
    private final AppConfig appConfig;

    private static final Map<String, Map<String, String>> LANG_CFG = new HashMap<>();
    private static final Pattern DEVANAGARI = Pattern.compile("[\\u0900-\\u097F]");
    private static final Pattern TAMIL_SCRIPT = Pattern.compile("[\\u0B80-\\u0BFF]");

    static {
        LANG_CFG.put("en", Map.of("name","English","nativeName","English",
            "greeting","Hello! Welcome to 2Care Health. How can I help you today?",
            "goodbye","Thank you for calling 2Care Health. Have a wonderful day!",
            "fallback","I'm sorry, I didn't quite catch that. Could you please repeat?",
            "ttsVoiceElevenlabs","21m00Tcm4TlvDq8ikWAM","ttsVoiceOpenai","nova"));
        LANG_CFG.put("hi", Map.of("name","Hindi","nativeName","हिन्दी",
            "greeting","नमस्ते! 2Care Health में आपका स्वागत है। मैं आपकी कैसे मदद कर सकती हूँ?",
            "goodbye","2Care Health को कॉल करने के लिए धन्यवाद। आपका दिन शुभ हो!",
            "fallback","क्षमा करें, मैं समझ नहीं पाई। कृपया दोबारा बोलें।",
            "ttsVoiceElevenlabs","21m00Tcm4TlvDq8ikWAM","ttsVoiceOpenai","nova"));
        LANG_CFG.put("ta", Map.of("name","Tamil","nativeName","தமிழ்",
            "greeting","வணக்கம்! 2Care Health-க்கு வரவேற்கிறோம்.",
            "goodbye","2Care Health-ஐ அழைத்ததற்கு நன்றி.",
            "fallback","மன்னிக்கவும், எனக்கு புரியவில்லை. மீண்டும் சொல்லுங்கள்.",
            "ttsVoiceElevenlabs","21m00Tcm4TlvDq8ikWAM","ttsVoiceOpenai","nova"));
    }

    public LanguageService(AppConfig appConfig) {
        this.appConfig = appConfig;
    }

    public String detectLanguage(String text, String fallbackLang, boolean explicitLanguage) {
        if (text == null || text.strip().length() < 3) return fallbackLang;
        
        // If the user explicitly set their language via UI, do not auto-detect back to English
        // unless it's overwhelmingly obvious, but for simplicity, we just obey explicit language
        // unless they type in a clear different script.
        if (DEVANAGARI.matcher(text).find()) return "hi";
        if (TAMIL_SCRIPT.matcher(text).find()) return "ta";
        
        // If they didn't explicitly set a language, and we see Latin characters, we can guess English.
        if (!explicitLanguage && Pattern.compile("[a-zA-Z]").matcher(text).find()) {
            return "en";
        }
        
        return fallbackLang;
    }

    public String getGreeting(String lang) {
        return LANG_CFG.getOrDefault(lang != null ? lang : appConfig.getDefaultLanguage(), LANG_CFG.get("en")).get("greeting");
    }

    public String getFallback(String lang) {
        return LANG_CFG.getOrDefault(lang != null ? lang : appConfig.getDefaultLanguage(), LANG_CFG.get("en")).get("fallback");
    }

    public String getLanguageName(String lang) {
        var cfg = LANG_CFG.get(lang != null ? lang : appConfig.getDefaultLanguage());
        return cfg != null ? cfg.get("name") : "Unknown";
    }

    public String getSystemPromptLanguageInstruction(String lang) {
        String effectiveLang = lang != null ? lang : appConfig.getDefaultLanguage();
        String name = getLanguageName(effectiveLang);
        String nat = LANG_CFG.getOrDefault(effectiveLang, LANG_CFG.get("en")).get("nativeName");
        return "The patient is speaking in " + name + " (" + nat + "). Respond in " + name + ".";
    }

    public Map<String, String> getSupportedLanguagesMap() {
        Map<String, String> r = new LinkedHashMap<>();
        for (String l : appConfig.getSupportedLanguageList()) {
            var c = LANG_CFG.get(l);
            if (c != null) r.put(l, c.get("name"));
        }
        return r;
    }
}
