package com.twocare.controller;

import com.twocare.model.dto.DoctorDTO;
import com.twocare.service.DoctorDataProvider;
import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * Doctor REST endpoints.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class DoctorController {

	@Autowired
    private final DoctorDataProvider doctorDataProvider;

    @GetMapping("/doctors")
    public Map<String, Object> listDoctors(@RequestParam(required = false) String speciality) {
        List<DoctorDTO> docs = speciality != null
                ? doctorDataProvider.getDoctorsBySpeciality(speciality)
                : doctorDataProvider.getAllDoctors();

        List<Map<String, Object>> list = docs.stream().map(d -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", d.getName());
            m.put("specialty", d.getSpeciality());
            m.put("available_days", d.getAvailableDays());
            m.put("available_hours", d.getAvailableHours());
            m.put("consultation_duration_min", d.getConsultationDuration());
            m.put("languages", String.join(", ", d.getLanguages()).toUpperCase());
            return m;
        }).toList();

        return Map.of("doctors", list);
    }
}
