package com.twocare.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.twocare.config.AppConfig;
import com.twocare.model.entity.AppointmentEntity;
import com.twocare.service.AppointmentService;
import com.twocare.service.WhatsAppService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

/**
 * WhatsApp Cloud API Webhook Controller.
 *
 * Handles:
 *  GET  /api/whatsapp/webhook  — Meta webhook verification challenge
 *  POST /api/whatsapp/webhook  — Incoming messages & button click callbacks
 *
 * Button logic:
 *  ✅ CONFIRM  → appointment stays as-is (confirmed)
 *  ❌ CANCEL   → appointment is cancelled in DB
 *  No response → auto-confirmed (no action needed — default is already confirmed)
 */
@RestController
@RequestMapping("/api/whatsapp")
@RequiredArgsConstructor
@Slf4j
public class WhatsAppWebhookController {

    private final AppConfig appConfig;
    private final AppointmentService appointmentService;
    private final WhatsAppService whatsAppService;
    private final ObjectMapper objectMapper;

    // ── Webhook Verification (GET) ────────────────────────────────────────
    @GetMapping("/webhook")
    public ResponseEntity<String> verifyWebhook(
            @RequestParam(name = "hub.mode",         required = false) String mode,
            @RequestParam(name = "hub.verify_token", required = false) String token,
            @RequestParam(name = "hub.challenge",    required = false) String challenge) {

        log.info("WhatsApp webhook verify — mode: {}, token: {}", mode, token);

        if ("subscribe".equals(mode) && appConfig.getWhatsappVerifyToken().equals(token)) {
            log.info("✅ WhatsApp webhook verified");
            return ResponseEntity.ok(challenge);
        }
        log.warn("❌ WhatsApp webhook verification failed");
        return ResponseEntity.status(403).body("Forbidden");
    }

    // ── Incoming Messages & Button Clicks (POST) ──────────────────────────
    @PostMapping("/webhook")
    public ResponseEntity<String> receiveWebhook(@RequestBody String payload) {
        log.debug("WhatsApp webhook payload: {}", payload);

        try {
            JsonNode root = objectMapper.readTree(payload);
            JsonNode entry = root.path("entry");
            if (!entry.isArray() || entry.isEmpty()) return ResponseEntity.ok("ok");

            for (JsonNode e : entry) {
                for (JsonNode change : e.path("changes")) {
                    processChange(change);
                }
            }
        } catch (Exception ex) {
            log.error("Webhook processing error: {}", ex.getMessage());
        }

        // Always return 200 OK immediately so Meta doesn't retry
        return ResponseEntity.ok("ok");
    }

    // ── Processing ────────────────────────────────────────────────────────

    private void processChange(JsonNode change) {
        JsonNode value = change.path("value");
        JsonNode messages = value.path("messages");
        if (!messages.isArray()) return;

        for (JsonNode msg : messages) {
            String msgType = msg.path("type").asText("");
            String fromPhone = msg.path("from").asText("");

            if ("interactive".equals(msgType)) {
                // Button reply clicked
                String buttonId = msg.path("interactive")
                                     .path("button_reply")
                                     .path("id").asText("");
                handleButtonClick(fromPhone, buttonId);
            } else if ("text".equals(msgType)) {
                // Plain text fallback (e.g. user types "1" or "2")
                String text = msg.path("text").path("body").asText("").trim();
                if ("1".equals(text) || text.equalsIgnoreCase("confirm")) {
                    handleButtonClick(fromPhone, WhatsAppService.getConfirmId());
                } else if ("2".equals(text) || text.equalsIgnoreCase("cancel")) {
                    handleButtonClick(fromPhone, WhatsAppService.getCancelId());
                }
            }
        }
    }

    private void handleButtonClick(String phone, String buttonId) {
        log.info("📱 WhatsApp button click — phone: {}, button: {}", phone, buttonId);

        String appointmentId = whatsAppService.getAppointmentIdForPhone(phone);
        if (appointmentId == null) {
            log.warn("No pending appointment found for phone: {}", phone);
            return;
        }

        if (WhatsAppService.getCancelId().equals(buttonId)) {
            // Patient pressed CANCEL
            try {
                AppointmentEntity appt = appointmentService.cancelAppointment(
                        appointmentId, "Cancelled by patient via WhatsApp");
                log.info("🔴 Appointment {} cancelled via WhatsApp by {}", appointmentId, phone);

                // Send cancellation acknowledgement
                whatsAppService.sendSimpleMessage(phone,
                        "❌ Your appointment has been *cancelled* as requested.\n\n"
                        + "To book a new appointment, please contact us again. 🏥 *2Care Health*");
            } catch (Exception e) {
                log.error("Cancel via WhatsApp failed: {}", e.getMessage());
            }

        } else if (WhatsAppService.getConfirmId().equals(buttonId)) {
            // Patient pressed CONFIRM
            log.info("✅ Appointment {} confirmed via WhatsApp by {}", appointmentId, phone);
            whatsAppService.sendSimpleMessage(phone,
                    "✅ Your appointment is *confirmed*! We look forward to seeing you.\n\n"
                    + "🏥 *2Care Health* — See you soon!");
        }
    }
}
