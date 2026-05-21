package com.twocare.model.dto;

import lombok.*;
import java.util.Map;

/**
 * Doctor data structure (seed data, not a JPA entity).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DoctorDTO {
    private String id;
    private String name;
    private String speciality;
    private java.util.List<String> availableDays;
    private String availableHours;
    private int consultationDuration;
    private java.util.List<String> languages;
}
