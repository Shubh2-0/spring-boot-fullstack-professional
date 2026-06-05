package com.example.demo.overtime;

import java.math.BigDecimal;

public class OvertimeSettleResponse {
    private Long workerId;
    private String month;
    private BigDecimal settledAmount;
    private String status;

    public OvertimeSettleResponse() {
    }

    public OvertimeSettleResponse(Long workerId, String month, BigDecimal settledAmount, String status) {
        this.workerId = workerId;
        this.month = month;
        this.settledAmount = settledAmount;
        this.status = status;
    }

    public Long getWorkerId() {
        return workerId;
    }

    public void setWorkerId(Long workerId) {
        this.workerId = workerId;
    }

    public String getMonth() {
        return month;
    }

    public void setMonth(String month) {
        this.month = month;
    }

    public BigDecimal getSettledAmount() {
        return settledAmount;
    }

    public void setSettledAmount(BigDecimal settledAmount) {
        this.settledAmount = settledAmount;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
