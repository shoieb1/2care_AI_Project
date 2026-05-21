package com.twocare.model.dto;

import lombok.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Session memory — held in-memory during a voice call.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SessionMemory {

    private String sessionId;
    private String patientPhone;
    private String language = "en";
    private boolean explicitLanguage = false;
    private List<ConversationTurn> conversationHistory = new java.util.ArrayList<>();
    private String currentIntent;
    private Map<String, Object> extractedEntities = new java.util.HashMap<>();
    private Map<String, Object> activeAppointment;
    private LocalDateTime createdAt = LocalDateTime.now();

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ConversationTurn {
        private String role;  // "user", "assistant", "system"
        private String content;
        private LocalDateTime timestamp = LocalDateTime.now();
        private String language;
    }
}
