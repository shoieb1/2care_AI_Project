package com.twocare.model.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

/**
 * DTO for creating a new campaign.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CampaignCreateDTO {

    private String name;

    @JsonProperty("campaign_type")
    private String campaignType;

    @JsonProperty("target_patients")
    private List<String> targetPatients;

    @JsonProperty("message_template")
    private String messageTemplate;

    @JsonProperty("scheduled_time")
    private LocalDateTime scheduledTime;

    private String language = "en";
}
