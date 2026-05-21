package com.twocare.controller;

import com.twocare.model.dto.AgentResponse;
import com.twocare.service.AgentService;
import com.twocare.service.LanguageService;
import com.twocare.service.LatencyMetrics;
import com.twocare.service.MemoryService;
import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * Text chat endpoint for testing the agent without voice. Also captures latency
 * metrics for REST-based interactions.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ChatController {

	@Autowired
	private final AgentService agentService;
	@Autowired
	private final MemoryService memoryService;
	@Autowired
	private final LanguageService languageService;
	@Autowired
	private final LatencyMetrics latencyMetrics;

	@PostMapping("/chat")
	public ResponseEntity<?> textChat(@RequestBody Map<String, String> body) {
		String sessionId = body.getOrDefault("session_id", "text-session");
		String message = body.getOrDefault("message", "");

		if (message.isBlank()) {
			return ResponseEntity.badRequest().body(Map.of("error", "Message is required"));
		}

		if (memoryService.getSession(sessionId) == null) {
			memoryService.createSession(sessionId, null);
		}

		long start = System.currentTimeMillis();
		AgentResponse agentResponse = agentService.processMessage(sessionId, message);
		long totalMs = System.currentTimeMillis() - start;

		// Record latency (STT=0 for text, TTS=0 for text)
		latencyMetrics.record(0, agentResponse.getLlmDurationMs(), 0);

		// Build trace list
		List<Map<String, Object>> traces = new ArrayList<>();
		for (AgentResponse.ToolTrace t : agentResponse.getToolTraces()) {
			Map<String, Object> trace = new LinkedHashMap<>();
			trace.put("tool", t.getTool());
			trace.put("args", t.getArgs());
			trace.put("duration_ms", t.getDurationMs());
			trace.put("success", t.isSuccess());
			traces.add(trace);
		}

		Map<String, Object> result = new LinkedHashMap<>();
		result.put("response", agentResponse.getText());
		result.put("session_id", sessionId);
		var session = memoryService.getSession(sessionId);
		result.put("language", session != null ? session.getLanguage() : "en");
		result.put("latency_ms", totalMs);
		result.put("llm_ms", agentResponse.getLlmDurationMs());
		result.put("tool_traces", traces);

		return ResponseEntity.ok(result);
	}
}
