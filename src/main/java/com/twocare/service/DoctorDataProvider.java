package com.twocare.service;

import com.twocare.config.AppConfig;
import com.twocare.model.dto.DoctorDTO;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Provides seed doctor data (same as Python SAMPLE_DOCTORS).
 */
@Component
public class DoctorDataProvider {

    private final Map<String, DoctorDTO> doctors = new LinkedHashMap<>();

    public DoctorDataProvider() {
        addDoctor("doc-001", "Dr. Priya Sharma", "General Medicine",
                List.of("Monday", "Tuesday", "Wednesday", "Thursday", "Friday"),
                "09:00-17:00", 30, List.of("en", "hi"));

        addDoctor("doc-002", "Dr. Rajesh Kumar", "Cardiology",
                List.of("Monday", "Wednesday", "Friday"),
                "10:00-16:00", 45, List.of("en", "hi", "ta"));

        addDoctor("doc-003", "Dr. Meena Iyer", "Dermatology",
                List.of("Tuesday", "Thursday", "Saturday"),
                "09:00-14:00", 20, List.of("en", "ta"));

        addDoctor("doc-004", "Dr. Amit Patel", "Orthopedics",
                List.of("Monday", "Tuesday", "Thursday", "Friday"),
                "08:00-15:00", 30, List.of("en", "hi"));

        addDoctor("doc-005", "Dr. Lakshmi Nair", "Pediatrics",
                List.of("Monday", "Wednesday", "Thursday", "Saturday"),
                "09:00-18:00", 25, List.of("en", "hi", "ta"));

        addDoctor("doc-006", "Dr. Rohan Verma", "Cardiology",
                List.of("Tuesday", "Thursday", "Saturday"),
                "09:00-15:00", 45, List.of("en", "hi"));
    }

    private void addDoctor(String id, String name, String speciality,
                           List<String> days, String hours, int duration, List<String> langs) {
        doctors.put(id, DoctorDTO.builder()
                .id(id).name(name).speciality(speciality)
                .availableDays(days).availableHours(hours)
                .consultationDuration(duration).languages(langs)
                .build());
    }

    public List<DoctorDTO> getAllDoctors() {
        return new ArrayList<>(doctors.values());
    }

    public List<DoctorDTO> getDoctorsBySpeciality(String speciality) {
        if (speciality == null || speciality.isBlank()) return getAllDoctors();
        String lower = speciality.toLowerCase();
        return doctors.values().stream()
                .filter(d -> d.getSpeciality().toLowerCase().contains(lower))
                .toList();
    }

    public Optional<DoctorDTO> findByName(String name) {
        if (name == null) return Optional.empty();
        String lower = name.toLowerCase();
        return doctors.values().stream()
                .filter(d -> d.getName().toLowerCase().contains(lower))
                .findFirst();
    }

    public Optional<DoctorDTO> findById(String id) {
        return Optional.ofNullable(doctors.get(id));
    }
}
