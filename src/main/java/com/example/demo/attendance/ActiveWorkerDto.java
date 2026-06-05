package com.example.demo.attendance;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class ActiveWorkerDto {
    private Long workerId;
    private String workerName;
    private String designation;
    private BigDecimal dailyWageRate;
    private Long siteId;
    private String siteName;
    private LocalDateTime clockInTime;

    public ActiveWorkerDto() {
    }

    public ActiveWorkerDto(Long workerId, String workerName, String designation, BigDecimal dailyWageRate, Long siteId, String siteName, LocalDateTime clockInTime) {
        this.workerId = workerId;
        this.workerName = workerName;
        this.designation = designation;
        this.dailyWageRate = dailyWageRate;
        this.siteId = siteId;
        this.siteName = siteName;
        this.clockInTime = clockInTime;
    }

    public Long getWorkerId() {
        return workerId;
    }

    public void setWorkerId(Long workerId) {
        this.workerId = workerId;
    }

    public String getWorkerName() {
        return workerName;
    }

    public void setWorkerName(String workerName) {
        this.workerName = workerName;
    }

    public String getDesignation() {
        return designation;
    }

    public void setDesignation(String designation) {
        this.designation = designation;
    }

    public BigDecimal getDailyWageRate() {
        return dailyWageRate;
    }

    public void setDailyWageRate(BigDecimal dailyWageRate) {
        this.dailyWageRate = dailyWageRate;
    }

    public Long getSiteId() {
        return siteId;
    }

    public void setSiteId(Long siteId) {
        this.siteId = siteId;
    }

    public String getSiteName() {
        return siteName;
    }

    public void setSiteName(String siteName) {
        this.siteName = siteName;
    }

    public LocalDateTime getClockInTime() {
        return clockInTime;
    }

    public void setClockInTime(LocalDateTime clockInTime) {
        this.clockInTime = clockInTime;
    }
}
