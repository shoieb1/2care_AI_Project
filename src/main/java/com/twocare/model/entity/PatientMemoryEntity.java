package com.twocare.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Patient Memory entity — maps to the 'patient_memory' table.
 * Stores persistent context across voice sessions for returning patients.
 */
@Entity
@Table(name = "patient_memory")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PatientMemoryEntity {

    @Id
    @Column(name = "patient_phone", length = 15)
    private String patientPhone;

    @Column(name = "patient_name", length = 200)
    private String patientName;

    @Column(name = "preferred_language", length = 5)
    @Builder.Default
    private String preferredLanguage = "en";

    @Column(name = "preferred_doctor", length = 200)
    private String preferredDoctor;

    @Column(name = "interaction_summaries", columnDefinition = "TEXT")
    @Builder.Default
    private String interactionSummaries = "[]"; // JSON array

    @Column(columnDefinition = "TEXT")
    @Builder.Default
    private String preferences = "{}"; // JSON object

    @Column(name = "last_interaction")
    private LocalDateTime lastInteraction;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
