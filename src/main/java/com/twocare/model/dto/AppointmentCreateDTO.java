package com.twocare.model.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * DTO for creating a new appointment.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AppointmentCreateDTO {

    @JsonProperty("patient_name")
    private String patientName;

    @JsonProperty("patient_phone")
    private String patientPhone;

    @JsonProperty("patient_email")
    private String patientEmail;

    @JsonProperty("doctor_name")
    private String doctorName;

    private String speciality;

    @JsonProperty("appointment_date")
    private LocalDate appointmentDate;

    @JsonProperty("appointment_time")
    private LocalTime appointmentTime;

    private String reason;
    private String notes;
}
