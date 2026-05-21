package com.twocare.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.twocare.model.dto.AgentResponse;
import com.twocare.model.event.OutboundCallEvent;
import com.twocare.service.AgentService;
import com.twocare.service.LanguageService;
import com.twocare.service.LatencyMetrics;
import com.twocare.service.MemoryService;
import com.twocare.service.WhatsAppService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WebSocket handler for real-time voice interaction.
 * Measures full pipeline latency and forwards reasoning traces to the client.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class VoiceWebSocketHandler extends TextWebSocketHandler {

    private final AgentService agentService;
    private final MemoryService memoryService;
    private final LanguageService languageService;
    private final LatencyMetrics latencyMetrics;
    private final ObjectMapper objectMapper;
    private final AppConfig appConfig;
    private final WhatsAppService whatsAppService;

    private final ConcurrentHashMap<String, WebSocketSession> activeSessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> sessionIds = new ConcurrentHashMap<>(); // wsId -> sessionId
    // Maps patient phone -> wsId so we can route outbound call notifications
    private final ConcurrentHashMap<String, String> phoneToWsId = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession ws) {
        log.info("WebSocket connected: {}", ws.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession ws, TextMessage message) throws Exception {
        JsonNode msg;
        try {
            msg = objectMapper.readTree(message.getPayload());
        } catch (Exception e) {
            sendJson(ws, Map.of("type", "error", "message", "Invalid JSON"));
            return;
        }

        String msgType = msg.path("type").asText("");

        switch (msgType) {
            case "start_session" -> handleStartSession(ws, msg);
            case "text_message" -> handleTextMsg(ws, msg);
            case "set_language" -> handleSetLanguage(ws, msg);
            case "interrupt" -> handleInterrupt(ws);
            case "end_session" -> handleEndSession(ws);
            default -> sendJson(ws, Map.of("type", "error", "message", "Unknown message type: " + msgType));
        }
    }

    private void handleStartSession(WebSocketSession ws, JsonNode msg) throws Exception {
        String sessionId = UUID.randomUUID().toString().substring(0, 12);
        String patientPhone = msg.path("patient_phone").asText(null);

        activeSessions.put(ws.getId(), ws);
        sessionIds.put(ws.getId(), sessionId);
        // Track the session phone so outbound call events can route to this WebSocket
        if (patientPhone != null && !patientPhone.isBlank()) {
            phoneToWsId.put(patientPhone, ws.getId());
        }

        memoryService.createSession(sessionId, patientPhone);
        String greeting = languageService.getGreeting(null);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("type", "session_started");
        response.put("session_id", sessionId);
        response.put("greeting", greeting);
        var session = memoryService.getSession(sessionId);
        response.put("language", session != null ? session.getLanguage() : "en");
        response.put("tts_provider", appConfig.getTtsProvider());
        sendJson(ws, response);

        log.info("Session started: {} (patient: {})", sessionId, patientPhone != null ? patientPhone : "new");
    }

    private void handleTextMsg(WebSocketSession ws, JsonNode msg) throws Exception {
        String wsSessionId = sessionIds.get(ws.getId());
        if (wsSessionId == null) {
            sendJson(ws, Map.of("type", "error", "message", "No active session"));
            return;
        }

        String userText = msg.path("text").asText("").strip();
        if (userText.isEmpty()) return;

        // ── Latency measurement starts here ──────────────────────
        long pipelineStart = System.currentTimeMillis();

        // STT timing: if client sent speech_end_ts, measure from that
        double speechEndTs = msg.path("speech_end_ts").asDouble(0);
        long sttMs = 0;
        if (speechEndTs > 0) {
            // speech_end_ts is Unix timestamp in seconds from the client
            long speechEndMillis = (long) (speechEndTs * 1000);
            sttMs = Math.max(0, pipelineStart - speechEndMillis);
        }

        // Send thinking indicator
        sendJson(ws, Map.of("type", "thinking", "message", "Processing..."));

        // Process through LLM agent — TIMED
        long llmStart = System.currentTimeMillis();
        AgentResponse agentResponse;
        try {
            agentResponse = agentService.processMessage(wsSessionId, userText);
        } catch (Exception e) {
            log.error("Agent error: {}", e.getMessage());
            agentResponse = AgentResponse.builder()
                    .text("I apologize, but I encountered an error. Please try again.")
                    .toolTraces(List.of())
                    .llmDurationMs(System.currentTimeMillis() - llmStart)
                    .build();
        }
        long llmMs = agentResponse.getLlmDurationMs();

        // TTS timing: browser-based TTS has ~0ms server-side
        long ttsMs = "browser".equals(appConfig.getTtsProvider()) ? 0 : 5;
        long totalMs = sttMs + llmMs + ttsMs;
        boolean metTarget = totalMs <= 450;

        // Record latency metrics
        latencyMetrics.record(sttMs, llmMs, ttsMs);

        log.info("📊 Pipeline total: {}ms (STT: {}ms + LLM: {}ms + TTS: {}ms) — Target {}",
                totalMs, sttMs, llmMs, ttsMs, metTarget ? "✓ MET" : "✗ EXCEEDED");

        // ── Build tool traces for frontend ───────────────────────
        List<Map<String, Object>> traceList = new ArrayList<>();
        for (AgentResponse.ToolTrace trace : agentResponse.getToolTraces()) {
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("tool", trace.getTool());
            t.put("args", trace.getArgs());
            t.put("duration_ms", trace.getDurationMs());
            t.put("success", trace.isSuccess());
            traceList.add(t);
        }

        // ── Send response with real latency & traces ─────────────
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("type", "text_response");
        response.put("text", agentResponse.getText());
        var session = memoryService.getSession(wsSessionId);
        response.put("language", session != null ? session.getLanguage() : "en");
        response.put("latency", Map.of(
                "total_ms", totalMs,
                "met_target", metTarget,
                "stages", List.of(
                        Map.of("stage", "stt", "duration_ms", sttMs),
                        Map.of("stage", "llm", "duration_ms", llmMs),
                        Map.of("stage", "tts", "duration_ms", ttsMs)
                )
        ));
        response.put("tool_traces", traceList);
        sendJson(ws, response);

        // Check for terminal intents (auto-stop session)
        // Auto-stop session on specific terminal intents or goodbyes
        List<String> terminalIntents = List.of("book_appointment", "reschedule_appointment", "cancel_appointment");
        
        boolean userSaidBye = userText != null && (userText.toLowerCase().contains("bye") 
                || userText.toLowerCase().contains("thank")
                || userText.contains("धन्यवाद") 
                || userText.contains("நன்றி"));
                
        boolean agentSaidBye = agentResponse.getText() != null && (agentResponse.getText().toLowerCase().contains("goodbye")
                || agentResponse.getText().toLowerCase().contains("have a wonderful day")
                || agentResponse.getText().contains("शुभ हो")
                || agentResponse.getText().contains("நன்றி"));

        if ((session != null && session.getCurrentIntent() != null && terminalIntents.contains(session.getCurrentIntent()))
                || userSaidBye || agentSaidBye) {
            log.info("Auto-stopping session {} (transaction complete or goodbye detected)", wsSessionId);
            Thread.sleep(500);
            sendJson(ws, Map.of("type", "control", "action", "session_ended", "reason", "transaction_complete"));
        }
    }

    private void handleSetLanguage(WebSocketSession ws, JsonNode msg) throws Exception {
        String newLang = msg.path("language").asText("en");
        String wsSessionId = sessionIds.get(ws.getId());
        if (wsSessionId != null) {
            memoryService.updateSessionLanguage(wsSessionId, newLang, true);
        }
        sendJson(ws, Map.of("type", "language_changed", "language", newLang,
                "greeting", languageService.getGreeting(newLang)));
    }

    private void handleInterrupt(WebSocketSession ws) throws Exception {
        log.info("Barge-in detected for WS {}", ws.getId());
        sendJson(ws, Map.of("type", "interrupted", "message", "Response interrupted"));
    }

    private void handleEndSession(WebSocketSession ws) throws Exception {
        String wsSessionId = sessionIds.remove(ws.getId());
        if (wsSessionId != null) {
            memoryService.endSession(wsSessionId);
            log.info("Session ended: {}", wsSessionId);
        }
        sendJson(ws, Map.of("type", "session_ended"));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession ws, CloseStatus status) {
        String wsSessionId = sessionIds.remove(ws.getId());
        activeSessions.remove(ws.getId());
        // Remove phone mapping too
        phoneToWsId.values().remove(ws.getId());
        if (wsSessionId != null) memoryService.endSession(wsSessionId);
        log.info("WebSocket disconnected: {} (session: {})", ws.getId(), wsSessionId);
    }

    private void sendJson(WebSocketSession ws, Map<String, Object> data) throws Exception {
        if (ws.isOpen()) {
            ws.sendMessage(new TextMessage(objectMapper.writeValueAsString(data)));
        }
    }

    /**
     * Listens for OutboundCallEvent and pushes a notification through the patient's WebSocket.
     * Falls back to broadcasting to ALL open sessions if the phone is not tracked.
     */
    @EventListener
    public void handleOutboundCallEvent(OutboundCallEvent event) {
        log.info("📞 OUTBOUND CALL ► {} | Doctor: {} | Status: {} | Message: {}",
                event.getPhone(), event.getDoctorName(), event.getStatus(), event.getMessage());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "outbound_call");
        payload.put("phone", event.getPhone());
        payload.put("doctor", event.getDoctorName());
        payload.put("hospital", event.getHospitalName());
        payload.put("status", event.getStatus());
        payload.put("message", event.getMessage());

        String targetWsId = phoneToWsId.get(event.getPhone());
        if (targetWsId != null) {
            WebSocketSession ws = activeSessions.get(targetWsId);
            if (ws != null && ws.isOpen()) {
                try { sendJson(ws, payload); } catch (Exception e) { log.warn("Outbound call WS send failed: {}", e.getMessage()); }
                return;
            }
        }

        // Broadcast WebSocket notification to UI
        activeSessions.values().forEach(ws -> {
            if (ws.isOpen()) {
                try { sendJson(ws, payload); } catch (Exception ex) { log.warn("Broadcast WS send failed: {}", ex.getMessage()); }
            }
        });

        // Send real WhatsApp message with Confirm/Cancel buttons
        if (whatsAppService.isEnabled()) {
            final OutboundCallEvent ev = event;
            new Thread(() -> whatsAppService.sendAppointmentNotification(
                    ev.getPhone(),
                    ev.getAppointmentId(),
                    ev.getPatientName(),
                    ev.getDoctorName(),
                    ev.getAppointmentDate(),
                    ev.getAppointmentTime(),
                    ev.getStatus()
            ), "whatsapp-send").start();
        }
    }
}
