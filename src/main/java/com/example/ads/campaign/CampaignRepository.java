package com.example.ads.campaign;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface CampaignRepository extends JpaRepository<Campaign, Long>, JpaSpecificationExecutor<Campaign> {

    boolean existsByAdvertiserIdAndNameIgnoreCaseAndStatusNot(Long advertiserId, String name, CampaignStatus status);

    boolean existsByAdvertiserIdAndNameIgnoreCaseAndStatusNotAndIdNot(Long advertiserId, String name,
            CampaignStatus status, Long id);
}
