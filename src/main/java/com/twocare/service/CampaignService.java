package com.twocare.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.twocare.model.dto.CampaignCreateDTO;
import com.twocare.model.entity.CampaignEntity;
import com.twocare.repository.CampaignRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Campaign Manager — manages outbound call campaigns.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class CampaignService {

	@Autowired
	private final CampaignRepository campaignRepository;
	@Autowired
	private final ObjectMapper objectMapper;
	@Autowired
	private final org.springframework.context.ApplicationEventPublisher eventPublisher;

	@Transactional
	public CampaignEntity createCampaign(CampaignCreateDTO data) {
		CampaignEntity campaign = CampaignEntity.builder().id(UUID.randomUUID().toString()).name(data.getName())
				.campaignType(data.getCampaignType()).messageTemplate(data.getMessageTemplate())
				.language(data.getLanguage() != null ? data.getLanguage() : "en").status("pending")
				.totalCalls(data.getTargetPatients() != null ? data.getTargetPatients().size() : 0)
				.scheduledTime(data.getScheduledTime()).build();

		try {
			campaign.setTargetPatients(objectMapper
					.writeValueAsString(data.getTargetPatients() != null ? data.getTargetPatients() : List.of()));
		} catch (Exception e) {
			campaign.setTargetPatients("[]");
		}

		campaign = campaignRepository.save(campaign);
		log.info("Campaign created: {} ({}) — {} targets", campaign.getId(), campaign.getName(),
				campaign.getTotalCalls());
		return campaign;
	}

	public Optional<CampaignEntity> getCampaign(String id) {
		return campaignRepository.findById(id);
	}

	public List<CampaignEntity> listCampaigns() {
		return campaignRepository.findAllByOrderByCreatedAtDesc();
	}

	@Transactional
	public CampaignEntity startCampaign(String id) {
		CampaignEntity campaign = campaignRepository.findById(id)
				.orElseThrow(() -> new IllegalArgumentException("Campaign " + id + " not found"));
		campaign.setStatus("running");
		return campaignRepository.save(campaign);
	}

	@Transactional
	public CampaignEntity pauseCampaign(String id) {
		CampaignEntity campaign = campaignRepository.findById(id)
				.orElseThrow(() -> new IllegalArgumentException("Campaign " + id + " not found"));
		campaign.setStatus("paused");
		return campaignRepository.save(campaign);
	}

	@Transactional
	public void recordCallResult(String campaignId, String patientId, boolean success) {
		campaignRepository.findById(campaignId).ifPresent(c -> {
			if (success)
				c.setCompletedCalls(c.getCompletedCalls() + 1);
			else
				c.setFailedCalls(c.getFailedCalls() + 1);

			if (c.getCompletedCalls() + c.getFailedCalls() >= c.getTotalCalls()) {
				c.setStatus("completed");
			}
			campaignRepository.save(c);
		});
	}

	public Map<String, Object> getCampaignStatus(String id) {
		CampaignEntity c = campaignRepository.findById(id)
				.orElseThrow(() -> new IllegalArgumentException("Campaign " + id + " not found"));

		int total = Math.max(c.getTotalCalls(), 1);
		double progress = ((c.getCompletedCalls() + c.getFailedCalls()) / (double) total) * 100;

		Map<String, Object> result = new LinkedHashMap<>();
		result.put("id", c.getId());
		result.put("name", c.getName());
		result.put("type", c.getCampaignType());
		result.put("status", c.getStatus());
		result.put("total_calls", c.getTotalCalls());
		result.put("completed", c.getCompletedCalls());
		result.put("failed", c.getFailedCalls());
		result.put("remaining", c.getTotalCalls() - c.getCompletedCalls() - c.getFailedCalls());
		result.put("progress_percent", Math.round(progress * 10.0) / 10.0);
		return result;
	}

	@org.springframework.scheduling.annotation.Scheduled(fixedDelay = 5000)
	@Transactional
	public void processRunningCampaigns() {
		List<CampaignEntity> all = campaignRepository.findAll();
		for (CampaignEntity c : all) {
			if ("running".equals(c.getStatus())) {
				if (c.getCompletedCalls() + c.getFailedCalls() < c.getTotalCalls()) {
					log.info("Campaign {}: Simulating outbound call...", c.getName());
					c.setCompletedCalls(c.getCompletedCalls() + 1);
					if (c.getCompletedCalls() + c.getFailedCalls() >= c.getTotalCalls()) {
						c.setStatus("completed");
					}
					campaignRepository.save(c);
				} else {
					c.setStatus("completed");
					campaignRepository.save(c);
				}
			}
		}
	}
}
