package com.twocare.service;

import com.twocare.config.AppConfig;
import com.twocare.model.dto.AppointmentCreateDTO;
import com.twocare.model.dto.AppointmentUpdateDTO;
import com.twocare.model.dto.DoctorDTO;
import com.twocare.model.entity.AppointmentEntity;
import com.twocare.model.enums.AppointmentStatus;
import com.twocare.model.event.OutboundCallEvent;
import com.twocare.repository.AppointmentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Appointment Service — CRUD operations with conflict detection, phone
 * validation, and email notifications.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AppointmentService {

	@Autowired
	private final AppointmentRepository appointmentRepository;
	@Autowired
	private final DoctorDataProvider doctorDataProvider;
	@Autowired
	private final EmailService emailService;
	@Autowired
	private final ApplicationEventPublisher eventPublisher;

	private static final String HOSPITAL_NAME = "2Care Health";
	private static final int MIN_BOOKING_BUFFER_MINUTES = 30;
	private static final int MAX_BOOKING_DAYS_IN_ADVANCE = 10;
	private static final Pattern INDIAN_PHONE_PATTERN = Pattern.compile("^\\+91[6-9]\\d{9}$");

	// ── Appointment ID Generation ────────────────────────────

	/**
	 * Generates a structured appointment ID: YYYYMM#### 
	 * Example: 2026050001, 2026050002, 2026050003 ...
	 *
	 * - First 4 chars : current year  (e.g. 2026)
	 * - Next  2 chars : current month (e.g. 05)
	 * - Last  4 chars : zero-padded sequential number (0001–9999)
	 *
	 * Thread-safe: synchronized on class to prevent concurrent duplicate IDs.
	 */
	private synchronized String generateAppointmentId() {
		ZoneId istZone = ZoneId.of("Asia/Kolkata");
		LocalDate today = LocalDate.now(istZone);
		String prefix = String.format("%04d%02d", today.getYear(), today.getMonthValue()); // e.g. "202605"

		try {
			String maxId = appointmentRepository.findMaxIdByPrefix(prefix);
			int nextSeq;
			if (maxId == null || maxId.length() < 10) {
				// No existing IDs for this month — start at 1
				nextSeq = 1;
			} else {
				// Extract last 4 digits and increment
				int currentSeq = Integer.parseInt(maxId.substring(6));
				nextSeq = currentSeq + 1;
			}
			if (nextSeq > 9999) {
				throw new IllegalStateException("Appointment ID limit reached for this month (max 9999). Contact admin.");
			}
			return String.format("%s%04d", prefix, nextSeq); // e.g. "2026050001"
		} catch (IllegalStateException e) {
			throw e;
		} catch (Exception e) {
			// Fallback: use random 4-digit suffix to avoid blocking a booking on DB error
			int fallback = (int)(Math.random() * 9000) + 1000;
			log.warn("ID generation DB query failed, using random fallback: {}", e.getMessage());
			return String.format("%s%04d", prefix, fallback);
		}
	}


	// ── Phone Validation ────────────────────────────────────

	public String validateIndianPhone(String phone) {
		phone = phone.strip().replace(" ", "");

		if (!phone.startsWith("+")) {
			if (phone.startsWith("91") && phone.length() == 12) {
				phone = "+" + phone;
			} else if (phone.length() == 10) {
				phone = "+91" + phone;
			}
		}

		if (!INDIAN_PHONE_PATTERN.matcher(phone).matches()) {
			throw new IllegalArgumentException("Invalid Indian mobile number: " + phone
					+ ". Number must start with +91 followed by a digit 6, 7, 8, or 9 (e.g., +919876543210).");
		}
		return phone;
	}

	// ── CRUD ────────────────────────────────────────────────

	@Transactional
	public AppointmentEntity createAppointment(AppointmentCreateDTO data) {
		// ── Mandatory field validation ──────────────────────────
		if (data.getPatientName() == null || data.getPatientName().isBlank()
				|| data.getPatientName().equalsIgnoreCase("null")
				|| data.getPatientName().equalsIgnoreCase("undefined")) {
			throw new IllegalArgumentException(
					"Patient full name is mandatory for booking. Please provide the patient's full name.");
		}
		if (data.getPatientEmail() == null || data.getPatientEmail().isBlank()
				|| data.getPatientEmail().equalsIgnoreCase("null")
				|| data.getPatientEmail().equalsIgnoreCase("undefined")
				|| !data.getPatientEmail().contains("@")) {
			throw new IllegalArgumentException(
					"A valid email address is mandatory for booking. Please provide the patient's email address.");
		}

		// Validate phone
		data.setPatientPhone(validateIndianPhone(data.getPatientPhone()));

		// Validate date/time
		ZoneId istZone = ZoneId.of("Asia/Kolkata");
		LocalDate today = LocalDate.now(istZone);
		LocalDateTime now = LocalDateTime.now(istZone);

		if (data.getAppointmentDate().isBefore(today)) {
			throw new IllegalArgumentException("Cannot book an appointment in the past. Please choose today ("
					+ today.format(DateTimeFormatter.ofPattern("MMMM dd, yyyy")) + ") or a future date.");
		}

		LocalDate maxAllowedDate = today.plusDays(MAX_BOOKING_DAYS_IN_ADVANCE);
		if (data.getAppointmentDate().isAfter(maxAllowedDate)) {
			throw new IllegalArgumentException("Cannot book an appointment more than " + MAX_BOOKING_DAYS_IN_ADVANCE
					+ " days in advance. Please choose a date on or before "
					+ maxAllowedDate.format(DateTimeFormatter.ofPattern("MMMM dd, yyyy")) + ".");
		}

		if (data.getAppointmentDate().equals(today)) {
			LocalTime minAllowed = now.plusMinutes(MIN_BOOKING_BUFFER_MINUTES).toLocalTime();
			if (data.getAppointmentTime().isBefore(minAllowed)) {
				throw new IllegalArgumentException(
						"Cannot book an appointment before " + minAllowed.format(DateTimeFormatter.ofPattern("hh:mm a"))
								+ " today. The earliest available slot is at least " + MIN_BOOKING_BUFFER_MINUTES
								+ " minutes from now.");
			}
		}

		// Check for conflicts
		if (data.getDoctorName() != null && !data.getDoctorName().isBlank()) {
			List<AppointmentEntity> conflicts = appointmentRepository.findConflicts(data.getDoctorName(),
					data.getAppointmentDate(), data.getAppointmentTime());
			if (!conflicts.isEmpty()) {
				throw new IllegalArgumentException("Time slot conflict: Dr. " + data.getDoctorName()
						+ " already has an appointment at " + data.getAppointmentTime() + " on "
						+ data.getAppointmentDate() + ". Please choose a different time.");
			}
		}

		// Create appointment with structured ID: YYYYMM####
		AppointmentEntity appointment = AppointmentEntity.builder().id(generateAppointmentId())
				.patientName(data.getPatientName()).patientPhone(data.getPatientPhone())
				.patientEmail(data.getPatientEmail()).doctorName(data.getDoctorName()).speciality(data.getSpeciality())
				.appointmentDate(data.getAppointmentDate()).appointmentTime(data.getAppointmentTime())
				.reason(data.getReason()).notes(data.getNotes()).status(AppointmentStatus.SCHEDULED.getValue()).build();

		appointment = appointmentRepository.save(appointment);
		log.info("Appointment created: {} for {} on {} at {}", appointment.getId(), data.getPatientName(),
				data.getAppointmentDate(), data.getAppointmentTime());

		// Send email notification (async)
		final AppointmentEntity savedAppt = appointment;
		emailService.sendBookingConfirmation(savedAppt);

		// Publish outbound event — booking confirmed (triggers WhatsApp + browser notification)
		eventPublisher.publishEvent(new OutboundCallEvent(
				appointment.getPatientPhone(),
				appointment.getId(),
				appointment.getPatientName(),
				appointment.getDoctorName() != null ? appointment.getDoctorName() : "your doctor",
				HOSPITAL_NAME,
				"confirmed",
				appointment.getAppointmentDate().toString(),
				appointment.getAppointmentTime().format(DateTimeFormatter.ofPattern("hh:mm a"))
		));

		return appointment;
	}

	public Optional<AppointmentEntity> getAppointment(String id) {
		return appointmentRepository.findById(id);
	}

	public List<AppointmentEntity> getAppointmentsByPhone(String phone) {
		return appointmentRepository.findByPatientPhoneOrderByAppointmentDateAscAppointmentTimeAsc(phone);
	}

	public List<AppointmentEntity> getUpcomingAppointments(String phone) {
		ZoneId istZone = ZoneId.of("Asia/Kolkata");
		LocalDate today = LocalDate.now(istZone);
		LocalTime now = LocalTime.now(istZone);
		if (phone != null && !phone.isBlank()) {
			return appointmentRepository.findUpcomingByPhone(phone, today, now);
		}
		return appointmentRepository.findUpcoming(today, now);
	}

	public List<AppointmentEntity> getAllAppointments() {
		return appointmentRepository.findAllByOrderByCreatedAtDesc();
	}

	@Transactional
	public AppointmentEntity updateAppointment(String id, AppointmentUpdateDTO data) {
		AppointmentEntity appointment = appointmentRepository.findById(id)
				.orElseThrow(() -> new IllegalArgumentException("Appointment " + id + " not found"));

		if (data.getAppointmentDate() != null || data.getAppointmentTime() != null) {
			LocalDate newDate = data.getAppointmentDate() != null ? data.getAppointmentDate()
					: appointment.getAppointmentDate();
			LocalTime newTime = data.getAppointmentTime() != null ? data.getAppointmentTime()
					: appointment.getAppointmentTime();

			ZoneId istZone = ZoneId.of("Asia/Kolkata");
			LocalDate today = LocalDate.now(istZone);
			LocalDateTime now = LocalDateTime.now(istZone);

			if (newDate.isBefore(today)) {
				throw new IllegalArgumentException("Cannot reschedule to a past date. Please choose today or a future date.");
			}
			
			LocalDate maxAllowedDate = today.plusDays(MAX_BOOKING_DAYS_IN_ADVANCE);
			if (newDate.isAfter(maxAllowedDate)) {
				throw new IllegalArgumentException("Cannot reschedule more than " + MAX_BOOKING_DAYS_IN_ADVANCE
						+ " days in advance. Please choose a date on or before "
						+ maxAllowedDate.format(DateTimeFormatter.ofPattern("MMMM dd, yyyy")) + ".");
			}
			if (newDate.equals(today)) {
				LocalTime minAllowed = now.plusMinutes(MIN_BOOKING_BUFFER_MINUTES).toLocalTime();
				if (newTime.isBefore(minAllowed)) {
					throw new IllegalArgumentException(
							"Cannot reschedule to before " + minAllowed.format(DateTimeFormatter.ofPattern("hh:mm a"))
									+ " today. Earliest available slot is " + MIN_BOOKING_BUFFER_MINUTES + " minutes from now.");
				}
			}

			if (appointment.getDoctorName() != null) {
				List<AppointmentEntity> conflicts = appointmentRepository
						.findConflictsExcluding(appointment.getDoctorName(), newDate, newTime, id);
				if (!conflicts.isEmpty()) {
					throw new IllegalArgumentException(
							"Cannot reschedule: time slot conflict at " + newTime + " on " + newDate);
				}
			}
			appointment.setAppointmentDate(newDate);
			appointment.setAppointmentTime(newTime);
		}

		if (data.getStatus() != null)
			appointment.setStatus(data.getStatus());
		if (data.getReason() != null)
			appointment.setReason(data.getReason());
		if (data.getNotes() != null)
			appointment.setNotes(data.getNotes());

		appointment = appointmentRepository.save(appointment);
		log.info("Appointment updated: {}", id);
		return appointment;
	}

	@Transactional
	public AppointmentEntity cancelAppointment(String id, String reason) {
		AppointmentEntity appointment = appointmentRepository.findById(id)
				.orElseThrow(() -> new IllegalArgumentException("Appointment " + id + " not found"));

		appointment.setStatus(AppointmentStatus.CANCELLED.getValue());
		if (reason != null)
			appointment.setNotes("Cancelled: " + reason);

		appointment = appointmentRepository.save(appointment);
		log.info("Appointment cancelled: {} — {}", id, reason);

		emailService.sendCancellationNotification(appointment, reason);

		// Publish outbound event — booking cancelled (triggers WhatsApp + browser notification)
		eventPublisher.publishEvent(new OutboundCallEvent(
				appointment.getPatientPhone(),
				appointment.getId(),
				appointment.getPatientName(),
				appointment.getDoctorName() != null ? appointment.getDoctorName() : "your doctor",
				HOSPITAL_NAME,
				"cancelled",
				appointment.getAppointmentDate().toString(),
				appointment.getAppointmentTime().format(DateTimeFormatter.ofPattern("hh:mm a"))
		));

		return appointment;
	}

	@Transactional
	public AppointmentEntity rescheduleAppointment(String id, LocalDate newDate, LocalTime newTime) {
		AppointmentUpdateDTO update = AppointmentUpdateDTO.builder().appointmentDate(newDate).appointmentTime(newTime)
				.status(AppointmentStatus.RESCHEDULED.getValue()).build();

		AppointmentEntity appointment = updateAppointment(id, update);
		emailService.sendRescheduleNotification(appointment);

		// Publish outbound event — booking rescheduled (triggers WhatsApp + browser notification)
		eventPublisher.publishEvent(new OutboundCallEvent(
				appointment.getPatientPhone(),
				appointment.getId(),
				appointment.getPatientName(),
				appointment.getDoctorName() != null ? appointment.getDoctorName() : "your doctor",
				HOSPITAL_NAME,
				"rescheduled",
				appointment.getAppointmentDate().toString(),
				appointment.getAppointmentTime().format(DateTimeFormatter.ofPattern("hh:mm a"))
		));

		return appointment;
	}

	// ── Availability ────────────────────────────────────────

	public List<Map<String, Object>> getAvailableSlots(String doctorName, String speciality, LocalDate targetDate) {
		ZoneId istZone = ZoneId.of("Asia/Kolkata");
		if (targetDate == null) {
			targetDate = LocalDate.now(istZone).plusDays(1);
		}

		String dayName = targetDate.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH);

		List<DoctorDTO> doctors;
		if (doctorName != null && !doctorName.isBlank()) {
			doctors = doctorDataProvider.findByName(doctorName).map(List::of).orElse(List.of());
		} else if (speciality != null && !speciality.isBlank()) {
			doctors = doctorDataProvider.getDoctorsBySpeciality(speciality);
		} else {
			doctors = doctorDataProvider.getAllDoctors();
		}

		List<Map<String, Object>> slots = new ArrayList<>();
		for (DoctorDTO doc : doctors) {
			if (!doc.getAvailableDays().contains(dayName))
				continue;

			String[] parts = doc.getAvailableHours().split("-");
			String[] startParts = parts[0].split(":");
			String[] endParts = parts[1].split(":");

			LocalTime start = LocalTime.of(Integer.parseInt(startParts[0]), Integer.parseInt(startParts[1]));
			LocalTime end = LocalTime.of(Integer.parseInt(endParts[0]), Integer.parseInt(endParts[1]));
			int duration = doc.getConsultationDuration();

			LocalTime minBookable = targetDate.equals(LocalDate.now(istZone))
					? LocalTime.now(istZone).plusMinutes(MIN_BOOKING_BUFFER_MINUTES)
					: LocalTime.MIN;

			LocalTime current = start;
			while (current.plusMinutes(duration).isBefore(end) || current.plusMinutes(duration).equals(end)) {
				if (current.isBefore(minBookable)) {
					current = current.plusMinutes(duration);
					continue;
				}

				// Check if slot is booked
				List<AppointmentEntity> conflicts = appointmentRepository.findConflicts(doc.getName(), targetDate,
						current);
				if (conflicts.isEmpty()) {
					Map<String, Object> slot = new LinkedHashMap<>();
					slot.put("doctor", doc.getName());
					slot.put("speciality", doc.getSpeciality());
					slot.put("date", targetDate.toString());
					slot.put("time", current.format(DateTimeFormatter.ofPattern("HH:mm")));
					slot.put("duration", duration);
					slots.add(slot);
				}

				current = current.plusMinutes(duration);
			}
		}
		return slots;
	}

	// ── Stats ───────────────────────────────────────────────

	public Map<String, Object> getStats() {
		List<AppointmentEntity> all = appointmentRepository.findAll();
		Map<String, Long> byStatus = new HashMap<>();
		for (AppointmentEntity a : all) {
			byStatus.merge(a.getStatus(), 1L, Long::sum);
		}
		return Map.of("total", all.size(), "by_status", byStatus, "doctors", doctorDataProvider.getAllDoctors().size());
	}
}
