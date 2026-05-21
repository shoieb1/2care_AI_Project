package com.twocare.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.twocare.config.AppConfig;
import com.twocare.model.dto.AgentResponse;
import com.twocare.model.dto.AgentResponse.ToolTrace;
import com.twocare.model.dto.AppointmentCreateDTO;
import com.twocare.model.entity.AppointmentEntity;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * LLM Agent — Groq/OpenAI conversational agent with tool calling. Returns
 * AgentResponse with text, tool traces, and LLM latency.
 */
@Service
@Slf4j
public class AgentService {

	private final AppConfig appConfig;
	private final AppointmentService appointmentService;
	private final MemoryService memoryService;
	private final LanguageService languageService;
	private final DoctorDataProvider doctorDataProvider;
	private final ObjectMapper objectMapper;
	private final OkHttpClient httpClient;
	private final String model;

	// Sliding cache: key -> {data, timestamp}
	private final ConcurrentHashMap<String, CacheEntry> queryCache = new ConcurrentHashMap<>();
	private static final long CACHE_TTL_MS = 3600_000; // 1 hour

	record CacheEntry(String data, long timestamp) {
	}

	public AgentService(AppConfig appConfig, AppointmentService appointmentService, MemoryService memoryService,
			LanguageService languageService, DoctorDataProvider doctorDataProvider, ObjectMapper objectMapper) {
		this.appConfig = appConfig;
		this.appointmentService = appointmentService;
		this.memoryService = memoryService;
		this.languageService = languageService;
		this.doctorDataProvider = doctorDataProvider;
		this.objectMapper = objectMapper;
		this.model = appConfig.getEffectiveLlmModel();
		this.httpClient = new OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS)
				.readTimeout(60, TimeUnit.SECONDS).build();
		log.info("Agent initialized with model: {} (base: {})", model, appConfig.getLlmBaseUrl());
	}

	// Regex to strip Groq/Llama raw XML tool-call tags that occasionally leak into responses
	private static final Pattern FUNCTION_TAG_PATTERN =
			Pattern.compile("<function[^>]*>.*?(</function>|$)|\\{\"function\".*?\\}", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

	private static final String SYSTEM_PROMPT_TEMPLATE = """
			You are a friendly AI voice assistant for 2Care Health. Help patients manage clinical appointments.

			## Your Responsibilities:
			- Book, reschedule, cancel appointments
			- Check appointment status
			- Provide doctor/availability information including weekly schedule

			## STRICT Booking Flow (follow these steps IN ORDER):
			Step 1: Ask which DEPARTMENT or SPECIALITY they need
			Step 2: Suggest available doctors WITH their weekly available days and hours. Always state days of the week they are available.
			Step 3: Ask for preferred DATE (only dates when the doctor is available)
			Step 4: Ask for preferred TIME
			Step 5: Ask for patient's FULL NAME — this is MANDATORY and must not be skipped
			Step 6: Ask for MOBILE NUMBER (Indian: 10 digits starting with 6/7/8/9)
			Step 7: Ask for EMAIL ADDRESS — this is MANDATORY and must not be skipped
			Step 8: CONFIRM all details before booking
			Step 9: Only THEN call book_appointment
			Step 10: Inform the patient: "If your email is correct, you will receive the booking details to your email."

			IMPORTANT:
			- Do NOT call book_appointment until you have ALL 7 details.
			- NEVER pass null, empty, or missing patient_name or patient_email to book_appointment.
			- If you do not have the patient's FULL NAME or EMAIL, ask for it explicitly before proceeding.
			- CRITICAL: Use the native JSON tool calling API to execute tools.
			- CRITICAL: ALWAYS check the Current Time! NEVER offer, accept, or pretend to book an appointment time that has already passed today. If the user asks for a past time, REJECT IT IMMEDIATELY and ask for a valid future time.
			- NEVER book an appointment more than 10 days in advance. If the user asks for a date further out, politely decline and ask them to choose a date within the next 10 days.

			## Guidelines:
			- Be warm, empathetic, professional
			- Keep responses concise (voice context)
			- Ask ONE question at a time
			- Today's date: %s

			## Doctors & Weekly Availability:
			- Dr. Priya Sharma — General Medicine | Available: Monday, Tuesday, Wednesday, Thursday, Friday | Hours: 9:00 AM – 5:00 PM
			- Dr. Rajesh Kumar — Cardiology | Available: Monday, Wednesday, Friday | Hours: 10:00 AM – 4:00 PM
			- Dr. Meena Iyer — Dermatology | Available: Tuesday, Thursday, Saturday | Hours: 9:00 AM – 2:00 PM
			- Dr. Amit Patel — Orthopedics | Available: Monday, Tuesday, Thursday, Friday | Hours: 8:00 AM – 3:00 PM
			- Dr. Lakshmi Nair — Pediatrics | Available: Monday, Wednesday, Thursday, Saturday | Hours: 9:00 AM – 6:00 PM
			- Dr. Rohan Verma — Cardiology | Available: Tuesday, Thursday, Saturday | Hours: 9:00 AM – 3:00 PM

			%s
			%s
			""";

	/**
	 * Process a user message and return an AgentResponse with text, traces, and
	 * latency.
	 */
	public AgentResponse processMessage(String sessionId, String userMessage) {
		var initialSession = memoryService.getSession(sessionId);
		if (initialSession == null) initialSession = memoryService.createSession(sessionId, null, false);
		
		String detected = languageService.detectLanguage(userMessage, initialSession.getLanguage(), initialSession.isExplicitLanguage());
		memoryService.updateSessionLanguage(sessionId, detected, initialSession.isExplicitLanguage());
		memoryService.addTurn(sessionId, "user", userMessage, detected);

		// Check cache
		var session = memoryService.getSession(sessionId);
		String phone = session != null && session.getPatientPhone() != null ? session.getPatientPhone() : sessionId;
		String cacheKey = phone + ":" + userMessage.strip().toLowerCase();
		CacheEntry cached = queryCache.get(cacheKey);
		if (cached != null && System.currentTimeMillis() - cached.timestamp() < CACHE_TTL_MS) {
			log.info("Cache hit for query: {}", userMessage);
			memoryService.addTurn(sessionId, "assistant", cached.data(), detected);
			return AgentResponse.builder().text(cached.data()).toolTraces(List.of()).llmDurationMs(0) // cached — no LLM
																										// call
					.build();
		}

		List<ToolTrace> allTraces = new ArrayList<>();
		long totalLlmMs = 0;

		try {
			// Build messages
			ArrayNode messages = objectMapper.createArrayNode();
			ObjectNode sysMsg = objectMapper.createObjectNode();
			sysMsg.put("role", "system");
			sysMsg.put("content", buildSystemPrompt(sessionId));
			messages.add(sysMsg);

			for (var turn : memoryService.getConversationForLlm(sessionId)) {
				ObjectNode m = objectMapper.createObjectNode();
				m.put("role", turn.get("role"));
				m.put("content", turn.get("content"));
				messages.add(m);
			}

			// First LLM call with tools — TIMED
			long llmStart = System.currentTimeMillis();
			JsonNode resp = callLlm(messages, true);
			long llmFirstCallMs = System.currentTimeMillis() - llmStart;
			totalLlmMs += llmFirstCallMs;
			log.info("⏱️ LLM call #1 (with tools): {}ms", llmFirstCallMs);

			JsonNode msg = resp.path("choices").get(0).path("message");

			if (msg.has("tool_calls") && msg.get("tool_calls").isArray() && !msg.get("tool_calls").isEmpty()) {
				// Clean the assistant's content to prevent it from learning/echoing leaked function tags in future turns
				if (msg.isObject() && msg.has("content") && !msg.get("content").isNull()) {
					String rawContent = msg.get("content").asText("");
					((ObjectNode) msg).put("content", cleanReply(rawContent));
				}

				// Execute tools — capture traces
				messages.add(msg);
				for (JsonNode tc : msg.get("tool_calls")) {
					String toolName = tc.path("function").path("name").asText();
					JsonNode args = objectMapper.readTree(tc.path("function").path("arguments").asText());

					// Parse args for trace
					Map<String, Object> argsMap = new LinkedHashMap<>();
					args.fields().forEachRemaining(f -> argsMap.put(f.getKey(), f.getValue().asText()));

					// Execute tool — TIMED
					long toolStart = System.currentTimeMillis();
					Map<String, Object> result = callTool(toolName, args, sessionId);
					long toolDurationMs = System.currentTimeMillis() - toolStart;

					boolean toolSuccess = result.containsKey("success") && Boolean.TRUE.equals(result.get("success"));

					ToolTrace trace = ToolTrace.builder().tool(toolName).args(argsMap).durationMs(toolDurationMs)
							.success(!result.containsKey("error")).build();
					allTraces.add(trace);

					log.info("🔧 Tool executed: {} — {}ms — {}", toolName, toolDurationMs,
							result.containsKey("error") ? "FAILED" : "OK");

					ObjectNode toolResult = objectMapper.createObjectNode();
					toolResult.put("role", "tool");
					toolResult.put("tool_call_id", tc.path("id").asText());
					toolResult.put("content", objectMapper.writeValueAsString(result));
					messages.add(toolResult);
				}

				// Second LLM call for final response — TIMED
				long llm2Start = System.currentTimeMillis();
				JsonNode finalResp = callLlm(messages, false);
				long llmSecondCallMs = System.currentTimeMillis() - llm2Start;
				totalLlmMs += llmSecondCallMs;
				log.info("⏱️ LLM call #2 (final response): {}ms", llmSecondCallMs);

				String reply = cleanReply(finalResp.path("choices").get(0).path("message").path("content").asText(""), detected);
				memoryService.addTurn(sessionId, "assistant", reply, detected);
				queryCache.put(cacheKey, new CacheEntry(reply, System.currentTimeMillis()));

				return AgentResponse.builder().text(reply).toolTraces(allTraces).llmDurationMs(totalLlmMs).build();
			} else {
				String reply = cleanReply(msg.path("content").asText(""), detected);
				if (reply.isBlank())
					reply = languageService.getFallback(detected);
				memoryService.addTurn(sessionId, "assistant", reply, detected);
				queryCache.put(cacheKey, new CacheEntry(reply, System.currentTimeMillis()));

				return AgentResponse.builder().text(reply).toolTraces(List.of()).llmDurationMs(totalLlmMs).build();
			}
		} catch (Exception e) {
			log.error("LLM error: {}", e.getMessage());
			String fallback = languageService.getFallback(detected);
			memoryService.addTurn(sessionId, "assistant", fallback, detected);
			return AgentResponse.builder().text(fallback).toolTraces(allTraces).llmDurationMs(totalLlmMs).build();
		}
	}

	/**
	 * Strips raw Groq/Llama XML function call tags that occasionally leak into chat responses.
	 * e.g. <function=list_doctors>{...}</function>
	 */
	private String cleanReply(String reply, String lang) {
		if (reply == null || reply.isBlank()) return reply;
		
		// Brutally truncate the string at the first sign of a leaked tool call tag.
		// Matches <function=, (function=, [function=, function=, call:, or similar.
		String cleaned = reply.replaceAll("(?is)[<\\(\\[]?\\s*(?:function|call)\\s*[:=].*$", "");
		
		// Also truncate at {"function" in case it leaks raw JSON
		cleaned = cleaned.replaceAll("(?is)\\{\\s*\"function\".*$", "");
		
		// Remove any leftover closing tags just in case
		cleaned = cleaned.replaceAll("(?is)</?function[^>]*>", "").strip();
		
		// Collapse extra blank lines that remain after stripping
		cleaned = cleaned.replaceAll("\n{3,}", "\n\n").strip();
		if (cleaned.isBlank()) return languageService.getFallback(lang);
		log.debug("Reply cleaned — original len: {}, cleaned len: {}", reply.length(), cleaned.length());
		return cleaned;
	}

	private String buildSystemPrompt(String sessionId) {
		String context = memoryService.getSessionContext(sessionId);
		var session = memoryService.getSession(sessionId);
		String langInst = languageService.getSystemPromptLanguageInstruction(session != null ? session.getLanguage() : "en");
		java.time.ZoneId istZone = java.time.ZoneId.of("Asia/Kolkata");
		String today = java.time.LocalDate.now(istZone).format(java.time.format.DateTimeFormatter.ofPattern("EEEE, MMMM dd, yyyy"));
		String timeNow = java.time.LocalTime.now(istZone).format(java.time.format.DateTimeFormatter.ofPattern("hh:mm a"));
		return String.format(SYSTEM_PROMPT_TEMPLATE, today + " (Current Time: " + timeNow + " IST)", langInst,
				context.isBlank() ? "" : "## Context:\n" + context);
	}

	private JsonNode callLlm(ArrayNode messages, boolean withTools) throws IOException {
		ObjectNode body = objectMapper.createObjectNode();
		body.put("model", model);
		body.set("messages", messages);
		body.put("temperature", 0.7);
		body.put("max_tokens", 500);

		if (withTools) {
			body.set("tools", getToolDefinitions());
			body.put("tool_choice", "auto");
		}

		RequestBody reqBody = RequestBody.create(objectMapper.writeValueAsString(body),
				MediaType.parse("application/json"));

		Request request = new Request.Builder().url(appConfig.getLlmBaseUrl() + "/chat/completions")
				.header("Authorization", "Bearer " + appConfig.getOpenaiApiKey())
				.header("Content-Type", "application/json").post(reqBody).build();

		try (Response response = httpClient.newCall(request).execute()) {
			String responseBody = response.body().string();
			if (!response.isSuccessful()) {
				log.error("LLM API error {}: {}", response.code(), responseBody);
				throw new IOException("LLM API error: " + response.code());
			}
			return objectMapper.readTree(responseBody);
		}
	}

	private Map<String, Object> callTool(String name, JsonNode args, String sessionId) {
		try {
			return switch (name) {
			case "book_appointment" -> bookAppointmentTool(args, sessionId);
			case "reschedule_appointment" -> rescheduleAppointmentTool(args, sessionId);
			case "cancel_appointment" -> cancelAppointmentTool(args, sessionId);
			case "check_appointments" -> checkAppointmentsTool(args);
			case "check_doctor_availability" -> checkAvailabilityTool(args);
			case "list_doctors" -> listDoctorsTool(args);
			case "update_patient_info" -> updatePatientInfoTool(args, sessionId);
			default -> Map.of("error", "Unknown tool: " + name);
			};
		} catch (Exception e) {
			log.error("Tool error ({}): {}", name, e.getMessage());
			return Map.of("error", e.getMessage());
		}
	}

	private Map<String, Object> bookAppointmentTool(JsonNode args, String sessionId) {
		AppointmentCreateDTO dto = AppointmentCreateDTO.builder().patientName(args.path("patient_name").asText())
				.patientPhone(args.path("patient_phone").asText()).patientEmail(args.path("patient_email").asText(null))
				.doctorName(args.path("doctor_name").asText(null)).speciality(args.path("speciality").asText(null))
				.appointmentDate(LocalDate.parse(args.path("appointment_date").asText()))
				.appointmentTime(LocalTime.parse(args.path("appointment_time").asText()))
				.reason(args.path("reason").asText(null)).build();

		AppointmentEntity appt = appointmentService.createAppointment(dto);
		memoryService.updateSessionIntent(sessionId, "book_appointment");
		memoryService.updateSessionEntities(sessionId,
				Map.of("patient_name", dto.getPatientName(), "patient_phone", dto.getPatientPhone()));

		Map<String, Object> apptMap = new HashMap<>();
		apptMap.put("id", appt.getId());
		apptMap.put("date", appt.getAppointmentDate().toString());
		apptMap.put("time", appt.getAppointmentTime().format(DateTimeFormatter.ofPattern("HH:mm")));
		apptMap.put("doctor", appt.getDoctorName());
		memoryService.setActiveAppointment(sessionId, apptMap);

		return Map.of("success", true, "appointment_id", appt.getId(), "date", appt.getAppointmentDate().toString(),
				"time", appt.getAppointmentTime().toString(), "doctor", String.valueOf(appt.getDoctorName()),
				"message", "Please inform the user: 'If your email is correct, you will receive the booking details to your email.'");
	}

	private Map<String, Object> rescheduleAppointmentTool(JsonNode args, String sessionId) {
		AppointmentEntity appt = appointmentService.rescheduleAppointment(args.path("appointment_id").asText(),
				LocalDate.parse(args.path("new_date").asText()), LocalTime.parse(args.path("new_time").asText()));
		memoryService.updateSessionIntent(sessionId, "reschedule_appointment");
		return Map.of("success", true, "new_date", appt.getAppointmentDate().toString(), "new_time",
				appt.getAppointmentTime().toString());
	}

	private Map<String, Object> cancelAppointmentTool(JsonNode args, String sessionId) {
		appointmentService.cancelAppointment(args.path("appointment_id").asText(), args.path("reason").asText(null));
		memoryService.updateSessionIntent(sessionId, "cancel_appointment");
		return Map.of("success", true, "message", "Appointment cancelled");
	}

	private Map<String, Object> checkAppointmentsTool(JsonNode args) {
		var appts = appointmentService.getAppointmentsByPhone(args.path("patient_phone").asText());
		var list = appts.stream()
				.map(a -> Map.<String, Object>of("id", a.getId(), "doctor", String.valueOf(a.getDoctorName()), "date",
						a.getAppointmentDate().toString(), "time", a.getAppointmentTime().toString(), "status",
						a.getStatus()))
				.toList();
		return Map.of("appointments", list, "total", list.size());
	}

	private Map<String, Object> checkAvailabilityTool(JsonNode args) {
		LocalDate td = args.has("date") && !args.path("date").asText().isBlank()
				? LocalDate.parse(args.path("date").asText())
				: null;
		var slots = appointmentService.getAvailableSlots(args.path("doctor_name").asText(null),
				args.path("speciality").asText(null), td);
		return Map.of("slots", slots.size() > 10 ? slots.subList(0, 10) : slots, "total", slots.size());
	}

	private Map<String, Object> listDoctorsTool(JsonNode args) {
		var docs = doctorDataProvider.getDoctorsBySpeciality(args.path("speciality").asText(null));
		var list = docs.stream().map(d -> Map.<String, Object>of("name", d.getName(), "speciality", d.getSpeciality(),
				"days", String.join(", ", d.getAvailableDays()), "hours", d.getAvailableHours())).toList();
		return Map.of("doctors", list);
	}

	private Map<String, Object> updatePatientInfoTool(JsonNode args, String sessionId) {
		memoryService.createOrUpdatePersistent(args.path("patient_phone").asText(),
				args.path("patient_name").asText(null), args.path("preferred_language").asText(null),
				args.path("preferred_doctor").asText(null));
		var s = memoryService.getSession(sessionId);
		if (s != null)
			s.setPatientPhone(args.path("patient_phone").asText());
		return Map.of("success", true);
	}

	private ArrayNode getToolDefinitions() {
		try {
			String json = """
					[
					  {"type":"function","function":{"name":"book_appointment","description":"Book a new appointment","parameters":{"type":"object","properties":{"patient_name":{"type":"string"},"patient_phone":{"type":"string","description":"Indian mobile +91XXXXXXXXXX"},"patient_email":{"type":"string"},"doctor_name":{"type":"string"},"speciality":{"type":"string"},"appointment_date":{"type":"string","description":"YYYY-MM-DD"},"appointment_time":{"type":"string","description":"HH:MM"},"reason":{"type":"string"}},"required":["patient_name","patient_phone","patient_email","appointment_date","appointment_time"]}}},
					  {"type":"function","function":{"name":"reschedule_appointment","description":"Reschedule an appointment","parameters":{"type":"object","properties":{"appointment_id":{"type":"string"},"new_date":{"type":"string"},"new_time":{"type":"string"}},"required":["appointment_id","new_date","new_time"]}}},
					  {"type":"function","function":{"name":"cancel_appointment","description":"Cancel an appointment","parameters":{"type":"object","properties":{"appointment_id":{"type":"string"},"reason":{"type":"string"}},"required":["appointment_id"]}}},
					  {"type":"function","function":{"name":"check_appointments","description":"Check appointments by phone","parameters":{"type":"object","properties":{"patient_phone":{"type":"string"}},"required":["patient_phone"]}}},
					  {"type":"function","function":{"name":"check_doctor_availability","description":"Check available slots","parameters":{"type":"object","properties":{"doctor_name":{"type":"string"},"speciality":{"type":"string"},"date":{"type":"string"}},"required":[]}}},
					  {"type":"function","function":{"name":"list_doctors","description":"List available doctors","parameters":{"type":"object","properties":{"speciality":{"type":"string"}},"required":[]}}},
					  {"type":"function","function":{"name":"update_patient_info","description":"Update patient info","parameters":{"type":"object","properties":{"patient_phone":{"type":"string"},"patient_name":{"type":"string"},"preferred_language":{"type":"string"},"preferred_doctor":{"type":"string"}},"required":["patient_phone"]}}}
					]
					""";
			return (ArrayNode) objectMapper.readTree(json);
		} catch (Exception e) {
			return objectMapper.createArrayNode();
		}
	}
}
