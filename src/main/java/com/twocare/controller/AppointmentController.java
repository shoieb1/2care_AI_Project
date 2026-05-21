package com.twocare.controller;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.twocare.model.dto.AppointmentCreateDTO;
import com.twocare.model.dto.AppointmentUpdateDTO;
import com.twocare.model.entity.AppointmentEntity;
import com.twocare.service.AppointmentService;

import lombok.RequiredArgsConstructor;

/**
 * Appointment REST endpoints.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AppointmentController {

	@Autowired
    private  AppointmentService appointmentService;

    @GetMapping("/appointments")
    public Map<String, Object> listAppointments(@RequestParam(required = false) String phone) {
        List<AppointmentEntity> appts;
        if (phone != null && !phone.isBlank()) {
            appts = appointmentService.getAppointmentsByPhone(phone);
        } else {
            appts = appointmentService.getAllAppointments();
        }
        return Map.of("appointments", appts, "total", appts.size());
    }

    @PostMapping("/appointments")
    public ResponseEntity<?> createAppointment(@RequestBody AppointmentCreateDTO data) {
        try {
            AppointmentEntity appt = appointmentService.createAppointment(data);
            return ResponseEntity.ok(Map.of("success", true, "appointment", appt));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/appointments/{id}")
    public ResponseEntity<?> getAppointment(@PathVariable String id) {
        return appointmentService.getAppointment(id)
                .map(a -> ResponseEntity.ok((Object) a))
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/appointments/{id}")
    public ResponseEntity<?> updateAppointment(@PathVariable String id, @RequestBody AppointmentUpdateDTO data) {
        try {
            AppointmentEntity appt = appointmentService.updateAppointment(id, data);
            return ResponseEntity.ok(Map.of("success", true, "appointment", appt));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/appointments/{id}")
    public ResponseEntity<?> cancelAppointment(@PathVariable String id,
                                               @RequestParam(required = false) String reason) {
        try {
            AppointmentEntity appt = appointmentService.cancelAppointment(id, reason);
            return ResponseEntity.ok(Map.of("success", true, "appointment", appt));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/availability")
    public Map<String, Object> checkAvailability(
            @RequestParam(required = false) String doctor,
            @RequestParam(required = false) String speciality,
            @RequestParam(required = false) String date) {
        LocalDate targetDate = date != null ? LocalDate.parse(date) : null;
        var slots = appointmentService.getAvailableSlots(doctor, speciality, targetDate);
        return Map.of("slots", slots, "total", slots.size());
    }
}
