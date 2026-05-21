package com.twocare.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Campaign entity — maps to the 'campaigns' table.
 */
@Entity
@Table(name = "campaigns")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CampaignEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "campaign_type", nullable = false, length = 20)
    private String campaignType;

    @Column(name = "message_template", nullable = false, columnDefinition = "TEXT")
    private String messageTemplate;

    @Column(name = "target_patients", columnDefinition = "TEXT")
    @Builder.Default
    private String targetPatients = "[]"; // JSON array

    @Column(length = 5)
    @Builder.Default
    private String language = "en";

    @Column(length = 20)
    @Builder.Default
    private String status = "pending";

    @Column(name = "total_calls")
    @Builder.Default
    private int totalCalls = 0;

    @Column(name = "completed_calls")
    @Builder.Default
    private int completedCalls = 0;

    @Column(name = "failed_calls")
    @Builder.Default
    private int failedCalls = 0;

    @Column(name = "scheduled_time")
    private LocalDateTime scheduledTime;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
