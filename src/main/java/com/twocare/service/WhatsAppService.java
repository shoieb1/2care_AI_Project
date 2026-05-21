package com.twocare.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.twocare.config.AppConfig;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WhatsApp Business Cloud API Service.
 *
 * Sends appointment notification messages with interactive buttons:
 *   [ ✅ CONFIRM ]  [ ❌ CANCEL ]
 *
 * If the user does not respond within the timeout window, the appointment
 * is treated as AUTO-CONFIRMED (handled in WhatsAppWebhookController).
 *
 * Setup (all free, no credit card):
 *  1. Go to https://developers.facebook.com → Create App → Business
 *  2. Add WhatsApp product → complete Getting Started
 *  3. Note: Phone Number ID, Temporary Access Token, WhatsApp Business Account ID
 *  4. Set in application.properties:
 *       app.whatsapp-phone-id=YOUR_PHONE_NUMBER_ID
 *       app.whatsapp-token=YOUR_ACCESS_TOKEN
 *       app.whatsapp-verify-token=any_random_secret_string
 *       app.whatsapp-enabled=true
 *  5. Register webhook URL (needs ngrok for local dev):
 *       ngrok http 8000
 *       Webhook URL: https://YOUR_NGROK.ngrok.io/api/whatsapp/webhook
 */
@Service
@Slf4j
public class WhatsAppService {

    private static final String GRAPH_API_URL = "https://graph.facebook.com/v19.0";
    private static final String CONFIRM_ID = "CONFIRM_APPT";
    private static final String CANCEL_ID  = "CANCEL_APPT";

    private final AppConfig appConfig;
    private final ObjectMapper objectMapper;
    private final OkHttpClient httpClient;

    // Track appointmentId by patient phone (for webhook to look up which appointment to update)
    private final ConcurrentHashMap<String, String> pendingConfirmations = new ConcurrentHashMap<>();

    public WhatsAppService(AppConfig appConfig, ObjectMapper objectMapper) {
        this.appConfig = appConfig;
        this.objectMapper = objectMapper;
        this.httpClient = new OkHttpClient();
    }

    /**
     * Returns true if WhatsApp is configured and enabled.
     */
    public boolean isEnabled() {
        return appConfig.isWhatsappEnabled()
                && appConfig.getWhatsappPhoneId() != null
                && !appConfig.getWhatsappPhoneId().isBlank()
                && appConfig.getWhatsappToken() != null
                && !appConfig.getWhatsappToken().isBlank();
    }

    /**
     * Sends an appointment notification message with Confirm / Cancel buttons.
     *
     * @param toPhone       Patient phone in E.164 format (e.g. +919876543210)
     * @param appointmentId Appointment ID (stored for webhook lookup)
     * @param patientName   Patient name for personalisation
     * @param doctorName    Doctor name
     * @param date          Appointment date (e.g. "2026-05-22")
     * @param time          Appointment time (e.g. "10:00 AM")
     * @param status        "confirmed", "cancelled", or "rescheduled"
     */
    public boolean sendAppointmentNotification(String toPhone, String appointmentId,
                                               String patientName, String doctorName,
                                               String date, String time, String status) {
        if (!isEnabled()) {
            log.info("WhatsApp not enabled — skipping message to {}", toPhone);
            return false;
        }

        // Store pending confirmation so webhook can find the appointment
        pendingConfirmations.put(normalizePhone(toPhone), appointmentId);

        try {
            String messageJson = buildInteractiveMessage(toPhone, patientName, doctorName, date, time, status);
            return sendToGraphApi(messageJson, toPhone);
        } catch (Exception e) {
            log.error("WhatsApp send failed to {}: {}", toPhone, e.getMessage());
            return false;
        }
    }

    /**
     * Looks up the appointment ID associated with a patient phone.
     * Called by the webhook controller to resolve button clicks.
     */
    public String getAppointmentIdForPhone(String phone) {
        return pendingConfirmations.remove(normalizePhone(phone));
    }

    /**
     * Sends a plain text WhatsApp message (used for acknowledgements after button clicks).
     */
    public boolean sendSimpleMessage(String toPhone, String text) {
        if (!isEnabled()) return false;
        try {
            ObjectNode root = objectMapper.createObjectNode();
            root.put("messaging_product", "whatsapp");
            root.put("recipient_type", "individual");
            root.put("to", normalizePhone(toPhone));
            root.put("type", "text");
            ObjectNode textNode = objectMapper.createObjectNode();
            textNode.put("body", text);
            root.set("text", textNode);
            return sendToGraphApi(objectMapper.writeValueAsString(root), toPhone);
        } catch (Exception e) {
            log.error("WhatsApp simple message failed to {}: {}", toPhone, e.getMessage());
            return false;
        }
    }

    // ── Message Builders ──────────────────────────────────────────────────

    private String buildInteractiveMessage(String toPhone, String patientName,
                                           String doctorName, String date,
                                           String time, String status) throws Exception {
        String statusLine = switch (status) {
            case "cancelled"   -> "🔴 *CANCELLED*";
            case "rescheduled" -> "🔄 *RESCHEDULED* to " + date + " at " + time;
            default            -> "✅ *CONFIRMED* for " + date + " at " + time;
        };

        String bodyText = "🏥 *2Care Health — Appointment Notification*\n\n"
                + "Hello " + patientName + "! 👋\n\n"
                + "Your appointment with *" + doctorName + "* is " + statusLine + ".\n\n"
                + "📅 Date: " + date + "\n"
                + "⏰ Time: " + time + "\n\n"
                + "Please confirm or cancel your appointment below.\n"
                + "_If you do not respond, your appointment will be auto-confirmed._";

        ObjectNode root = objectMapper.createObjectNode();
        root.put("messaging_product", "whatsapp");
        root.put("recipient_type", "individual");
        root.put("to", normalizePhone(toPhone));
        root.put("type", "interactive");

        ObjectNode interactive = objectMapper.createObjectNode();
        interactive.put("type", "button");

        ObjectNode body = objectMapper.createObjectNode();
        body.put("text", bodyText);
        interactive.set("body", body);

        ArrayNode buttons = objectMapper.createArrayNode();

        ObjectNode btn1 = objectMapper.createObjectNode();
        ObjectNode btn1Reply = objectMapper.createObjectNode();
        btn1Reply.put("id", CONFIRM_ID);
        btn1Reply.put("title", "✅ Confirm");
        btn1.put("type", "reply");
        btn1.set("reply", btn1Reply);
        buttons.add(btn1);

        ObjectNode btn2 = objectMapper.createObjectNode();
        ObjectNode btn2Reply = objectMapper.createObjectNode();
        btn2Reply.put("id", CANCEL_ID);
        btn2Reply.put("title", "❌ Cancel");
        btn2.put("type", "reply");
        btn2.set("reply", btn2Reply);
        buttons.add(btn2);

        ObjectNode action = objectMapper.createObjectNode();
        action.set("buttons", buttons);
        interactive.set("action", action);

        root.set("interactive", interactive);

        return objectMapper.writeValueAsString(root);
    }

    private boolean sendToGraphApi(String jsonBody, String toPhone) throws IOException {
        String url = GRAPH_API_URL + "/" + appConfig.getWhatsappPhoneId() + "/messages";

        Request request = new Request.Builder()
                .url(url)
                .header("Authorization", "Bearer " + appConfig.getWhatsappToken())
                .header("Content-Type", "application/json")
                .post(RequestBody.create(jsonBody, MediaType.parse("application/json")))
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            String body = response.body() != null ? response.body().string() : "";
            if (response.isSuccessful()) {
                log.info("📱 WhatsApp message sent to {} — response: {}", toPhone, body);
                return true;
            } else {
                log.error("WhatsApp API error {} sending to {}: {}", response.code(), toPhone, body);
                return false;
            }
        }
    }

    /** Normalises phone: ensures it starts with + */
    private String normalizePhone(String phone) {
        if (phone == null) return "";
        phone = phone.strip().replace(" ", "").replace("-", "");
        if (!phone.startsWith("+")) phone = "+" + phone;
        return phone;
    }

    public static String getConfirmId() { return CONFIRM_ID; }
    public static String getCancelId()  { return CANCEL_ID; }
}
