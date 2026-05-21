package com.twocare.repository;

import com.twocare.model.entity.CampaignEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CampaignRepository extends JpaRepository<CampaignEntity, String> {

    List<CampaignEntity> findByStatusOrderByCreatedAtDesc(String status);

    List<CampaignEntity> findAllByOrderByCreatedAtDesc();
}
