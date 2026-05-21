package com.twocare.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.twocare.model.dto.SessionMemory;
import com.twocare.model.dto.SessionMemory.ConversationTurn;
import com.twocare.model.entity.PatientMemoryEntity;
import com.twocare.repository.PatientMemoryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Memory Manager — session memory (within a call) and persistent memory (across calls).
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class MemoryService {

    private static final int MAX_TURNS = 20;
    private static final int MAX_SUMMARIES = 10;

    @Autowired
    private final PatientMemoryRepository memoryRepository;
    @Autowired
    private final ObjectMapper objectMapper;

    private final ConcurrentHashMap<String, SessionMemory> sessions = new ConcurrentHashMap<>();

    // ── Session Memory ──────────────────────────────────────

    public SessionMemory createSession(String sessionId, String patientPhone, boolean explicitLanguage) {
        SessionMemory session = SessionMemory.builder()
                .sessionId(sessionId)
                .patientPhone(patientPhone)
                .language("en")
                .explicitLanguage(explicitLanguage)
                .conversationHistory(new ArrayList<>())
                .extractedEntities(new HashMap<>())
                .build();

        if (patientPhone != null) {
            memoryRepository.findById(patientPhone).ifPresent(p -> {
                session.setLanguage(p.getPreferredLanguage());
                log.info("Session {}: loaded persistent memory for {}", sessionId, patientPhone);
            });
        }
        sessions.put(sessionId, session);
        log.info("Session {}: created", sessionId);
        return session;
    }

    public SessionMemory getSession(String sessionId) {
        return sessions.get(sessionId);
    }

    public void addTurn(String sessionId, String role, String content, String language) {
        SessionMemory session = sessions.get(sessionId);
        if (session == null) session = createSession(sessionId, null, false);

        ConversationTurn turn = ConversationTurn.builder()
                .role(role).content(content)
                .timestamp(LocalDateTime.now())
                .language(language != null ? language : session.getLanguage())
                .build();
        session.getConversationHistory().add(turn);

        if (session.getConversationHistory().size() > MAX_TURNS) {
            int excess = session.getConversationHistory().size() - MAX_TURNS;
            session.getConversationHistory().subList(0, excess).clear();
        }
    }

    public void updateSessionLanguage(String sessionId, String language, boolean isExplicit) {
        SessionMemory s = sessions.get(sessionId);
        if (s != null) {
            s.setLanguage(language);
            if (isExplicit) s.setExplicitLanguage(true);
        }
    }

    public void updateSessionIntent(String sessionId, String intent) {
        SessionMemory s = sessions.get(sessionId);
        if (s != null) s.setCurrentIntent(intent);
    }

    public void updateSessionEntities(String sessionId, Map<String, Object> entities) {
        SessionMemory s = sessions.get(sessionId);
        if (s != null) s.getExtractedEntities().putAll(entities);
    }

    public void setActiveAppointment(String sessionId, Map<String, Object> appointment) {
        SessionMemory s = sessions.get(sessionId);
        if (s != null) s.setActiveAppointment(appointment);
    }

    public List<Map<String, String>> getConversationForLlm(String sessionId) {
        SessionMemory s = sessions.get(sessionId);
        if (s == null) return List.of();
        return s.getConversationHistory().stream()
                .map(t -> Map.of("role", t.getRole(), "content", t.getContent()))
                .toList();
    }

    public String getSessionContext(String sessionId) {
        SessionMemory s = sessions.get(sessionId);
        if (s == null) return "";

        List<String> parts = new ArrayList<>();
        if (s.getPatientPhone() != null) {
            parts.add("Patient phone: " + s.getPatientPhone());
            memoryRepository.findById(s.getPatientPhone()).ifPresent(p -> {
                if (p.getPatientName() != null) parts.add("Patient name: " + p.getPatientName());
                if (p.getPreferredDoctor() != null) parts.add("Preferred doctor: " + p.getPreferredDoctor());
            });
        }
        if (s.getCurrentIntent() != null) parts.add("Current intent: " + s.getCurrentIntent());
        if (!s.getExtractedEntities().isEmpty()) {
            StringBuilder sb = new StringBuilder("Extracted info: ");
            s.getExtractedEntities().forEach((k, v) -> sb.append(k).append(": ").append(v).append(", "));
            parts.add(sb.toString());
        }
        return parts.isEmpty() ? "No prior context available." : String.join("\n", parts);
    }

    public void endSession(String sessionId) {
        SessionMemory session = sessions.remove(sessionId);
        if (session != null && session.getPatientPhone() != null) {
            saveToPersistent(session);
        }
        log.info("Session {}: ended", sessionId);
    }

    // ── Persistent Memory ───────────────────────────────────

    public void createOrUpdatePersistent(String phone, String name, String lang, String doctor) {
        PatientMemoryEntity memory = memoryRepository.findById(phone)
                .orElse(PatientMemoryEntity.builder()
                        .patientPhone(phone).preferredLanguage("en")
                        .interactionSummaries("[]").preferences("{}")
                        .build());

        if (name != null) memory.setPatientName(name);
        if (lang != null) memory.setPreferredLanguage(lang);
        if (doctor != null) memory.setPreferredDoctor(doctor);
        memory.setLastInteraction(LocalDateTime.now());
        memoryRepository.save(memory);
    }

    private void saveToPersistent(SessionMemory session) {
        try {
            createOrUpdatePersistent(session.getPatientPhone(),
                    (String) session.getExtractedEntities().get("patient_name"),
                    session.getLanguage(), null);

            PatientMemoryEntity mem = memoryRepository.findById(session.getPatientPhone()).orElse(null);
            if (mem != null) {
                List<String> summaries = objectMapper.readValue(
                        mem.getInteractionSummaries(), new TypeReference<>() {});
                String summary = generateSummary(session);
                if (summary != null) {
                    summaries.add(summary);
                    if (summaries.size() > MAX_SUMMARIES) {
                        summaries = summaries.subList(summaries.size() - MAX_SUMMARIES, summaries.size());
                    }
                    mem.setInteractionSummaries(objectMapper.writeValueAsString(summaries));
                    memoryRepository.save(mem);
                }
            }
        } catch (Exception e) {
            log.error("Error saving persistent memory: {}", e.getMessage());
        }
    }

    private String generateSummary(SessionMemory session) {
        if (session.getConversationHistory().isEmpty()) return null;
        List<String> parts = new ArrayList<>();
        parts.add("[" + LocalDateTime.now() + "]");
        if (session.getCurrentIntent() != null) parts.add("Intent: " + session.getCurrentIntent());
        parts.add("Turns: " + session.getConversationHistory().size());
        parts.add("Language: " + session.getLanguage());
        return String.join(" | ", parts);
    }

    public int getActiveSessionCount() { return sessions.size(); }
    public long getKnownPatientCount() { return memoryRepository.count(); }
}
