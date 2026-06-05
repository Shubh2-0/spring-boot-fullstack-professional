package com.example.demo.attendance;

import javax.validation.constraints.NotNull;

public class ClockInRequest {
    @NotNull(message = "workerId is required")
    private Long workerId;

    @NotNull(message = "siteId is required")
    private Long siteId;

    public ClockInRequest() {
    }

    public ClockInRequest(Long workerId, Long siteId) {
        this.workerId = workerId;
        this.siteId = siteId;
    }

    public Long getWorkerId() {
        return workerId;
    }

    public void setWorkerId(Long workerId) {
        this.workerId = workerId;
    }

    public Long getSiteId() {
        return siteId;
    }

    public void setSiteId(Long siteId) {
        this.siteId = siteId;
    }
}
