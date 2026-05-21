package com.twocare.model.enums;

/**
 * Campaign status values.
 */
public enum CampaignStatus {
    PENDING("pending"),
    RUNNING("running"),
    COMPLETED("completed"),
    PAUSED("paused"),
    FAILED("failed");

    private final String value;

    CampaignStatus(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }
}
