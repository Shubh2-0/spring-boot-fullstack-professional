package com.example.demo.overtime;

import org.springframework.context.ApplicationEvent;

import java.math.BigDecimal;

public class OvertimeSettledEvent extends ApplicationEvent {
    private final Long workerId;
    private final String workerName;
    private final String phone;
    private final String month;
    private final BigDecimal settledAmount;

    public OvertimeSettledEvent(Object source, Long workerId, String workerName, String phone, String month, BigDecimal settledAmount) {
        super(source);
        this.workerId = workerId;
        this.workerName = workerName;
        this.phone = phone;
        this.month = month;
        this.settledAmount = settledAmount;
    }

    public Long getWorkerId() {
        return workerId;
    }

    public String getWorkerName() {
        return workerName;
    }

    public String getPhone() {
        return phone;
    }

    public String getMonth() {
        return month;
    }

    public BigDecimal getSettledAmount() {
        return settledAmount;
    }
}
