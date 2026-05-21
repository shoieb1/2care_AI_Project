package com.twocare.service;

import com.twocare.config.AppConfig;
import com.twocare.model.entity.AppointmentEntity;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Email notification service for appointment events. Sends booking
 * confirmations, cancellations, and reschedule notifications.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class EmailService {

	@Autowired
	private final JavaMailSender mailSender;
	@Autowired
	private final AppConfig appConfig;

	@Async
	public void sendBookingConfirmation(AppointmentEntity appointment) {
		String subject = "Appointment Confirmation - 2Care Health";
		String body = String.format("""
				Hello %s,

				Your appointment has been successfully booked.

				Appointment ID: %s
				Doctor: %s
				Date: %s
				Time: %s
				Mobile Number: %s

				Thank you for choosing 2Care Health.
				""", appointment.getPatientName(), appointment.getId(), appointment.getDoctorName(),
				appointment.getAppointmentDate(), appointment.getAppointmentTime(), appointment.getPatientPhone());
		sendEmail(subject, body, appointment.getPatientEmail());
	}

	@Async
	public void sendCancellationNotification(AppointmentEntity appointment, String reason) {
		String subject = "Appointment Cancelled - 2Care Health";
		String body = String.format("""
				Hello %s,

				Your appointment has been successfully CANCELLED.

				Appointment ID: %s
				Doctor: %s
				Date: %s
				Time: %s
				Mobile Number: %s
				Reason: %s

				If you need to re-book, please contact us.
				""", appointment.getPatientName(), appointment.getId(), appointment.getDoctorName(),
				appointment.getAppointmentDate(), appointment.getAppointmentTime(), appointment.getPatientPhone(),
				reason != null ? reason : "No reason provided");
		sendEmail(subject, body, appointment.getPatientEmail());
	}

	@Async
	public void sendRescheduleNotification(AppointmentEntity appointment) {
		String subject = "Appointment Rescheduled - 2Care Health";
		String body = String.format("""
				Hello %s,

				Your appointment has been RESCHEDULED.

				Appointment ID: %s
				Doctor: %s
				New Date: %s
				New Time: %s
				Mobile Number: %s

				Thank you for choosing 2Care Health.
				""", appointment.getPatientName(), appointment.getId(), appointment.getDoctorName(),
				appointment.getAppointmentDate(), appointment.getAppointmentTime(), appointment.getPatientPhone());
		sendEmail(subject, body, appointment.getPatientEmail());
	}

	private void sendEmail(String subject, String body, String recipientEmail) {
		String senderEmail = mailSender instanceof org.springframework.mail.javamail.JavaMailSenderImpl impl
				? impl.getUsername()
				: null;

		if (senderEmail == null || senderEmail.isBlank()) {
			log.error("❌ SMTP credentials not configured. Skipping email.");
			return;
		}

		if (recipientEmail == null || recipientEmail.isBlank()) {
			recipientEmail = senderEmail;
		}

		try {
			MimeMessage message = mailSender.createMimeMessage();
			MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

			String displayName = appConfig.getSmtpDisplayName();
			if (displayName.contains("(")) {
				displayName = displayName.substring(0, displayName.indexOf("(")).trim();
			}

			helper.setFrom(new InternetAddress(senderEmail, displayName));
			helper.setTo(recipientEmail);
			helper.setSubject(subject);
			helper.setText(body);

			log.info("📧 Sending email to {}...", recipientEmail);
			mailSender.send(message);
			log.info("✅ Email sent successfully to {}", recipientEmail);

		} catch (MessagingException e) {
			log.error("❌ SMTP error sending email: {}", e.getMessage());
		} catch (Exception e) {
			log.error("❌ Failed to send email: {}", e.getMessage());
		}
	}
}
