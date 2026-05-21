package com.twocare.controller;

import com.twocare.model.entity.PatientEntity;
import com.twocare.repository.PatientRepository;
import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;

/**
 * Patient REST endpoints.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PatientController {

	@Autowired
    private final PatientRepository patientRepository;

    @GetMapping("/patients")
    public Map<String, Object> listPatients() {
        List<PatientEntity> patients = patientRepository.findAll();
        List<Map<String, Object>> list = patients.stream().map(p -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.getId());
            m.put("name", p.getName());
            m.put("phone", p.getPhone());
            m.put("language_preference", p.getPreferredLanguage());
            return m;
        }).toList();
        return Map.of("patients", list);
    }
}
