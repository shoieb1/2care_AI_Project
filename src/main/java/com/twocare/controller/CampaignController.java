package com.twocare.controller;

import com.twocare.model.dto.CampaignCreateDTO;
import com.twocare.model.entity.CampaignEntity;
import com.twocare.service.CampaignService;
import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * Campaign REST endpoints.
 */
@RestController
@RequestMapping("/api/campaigns")
@RequiredArgsConstructor
public class CampaignController {

	@Autowired
    private final CampaignService campaignService;

    @GetMapping
    public Map<String, Object> listCampaigns() {
        return Map.of("campaigns", campaignService.listCampaigns());
    }

    @PostMapping
    public Map<String, Object> createCampaign(@RequestBody CampaignCreateDTO data) {
        CampaignEntity campaign = campaignService.createCampaign(data);
        return Map.of("success", true, "campaign", campaign);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getCampaignStatus(@PathVariable String id) {
        try {
            return ResponseEntity.ok(campaignService.getCampaignStatus(id));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/{id}/start")
    public ResponseEntity<?> startCampaign(@PathVariable String id) {
        try {
            campaignService.startCampaign(id);
            return ResponseEntity.ok(Map.of("success", true, "message", "Campaign started"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/reminder")
    public Map<String, Object> createReminder(
            @RequestParam(defaultValue = "Appointment Reminder") String name,
            @RequestParam(defaultValue = "1") int days_ahead) {
        CampaignCreateDTO dto = CampaignCreateDTO.builder()
                .name(name).campaignType("reminder")
                .messageTemplate("Reminder: You have an appointment in " + days_ahead + " day(s).")
                .targetPatients(List.of()).build();
        CampaignEntity c = campaignService.createCampaign(dto);
        return Map.of("message", "Campaign created", "campaign_id", c.getId());
    }

    @PostMapping("/followup")
    public Map<String, Object> createFollowup(
            @RequestParam(defaultValue = "Follow-up Check-in") String name,
            @RequestParam(defaultValue = "7") int days_after) {
        CampaignCreateDTO dto = CampaignCreateDTO.builder()
                .name(name).campaignType("follow_up")
                .messageTemplate("Follow-up: How are you feeling " + days_after + " days after your visit?")
                .targetPatients(List.of()).build();
        CampaignEntity c = campaignService.createCampaign(dto);
        return Map.of("message", "Campaign created", "campaign_id", c.getId());
    }

    @PostMapping("/{id}/execute")
    public Map<String, Object> executeCampaign(@PathVariable String id) {
        campaignService.startCampaign(id);
        return Map.of("message", "Campaign executed", "sessions_created", List.of());
    }
}
