package com.debankar.featureflags.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;

public class EvaluateRequest {

    @NotBlank(message = "Flag key is required")
    @Size(max = 100, message = "Flag key must be at most 100 characters")
    private String flagKey;

    @NotBlank(message = "User ID is required")
    @Size(max = 255, message = "User ID must be at most 255 characters")
    private String userId;

    @Size(max = 50, message = "At most 50 attributes are allowed")
    private Map<String, Object> attributes;

    public String getFlagKey() { return flagKey; }
    public void setFlagKey(String flagKey) { this.flagKey = flagKey; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public Map<String, Object> getAttributes() { return attributes; }
    public void setAttributes(Map<String, Object> attributes) {
        this.attributes = attributes;
    }
}