package com.example.demo.overtime;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public class OvertimeSummaryDto {
    private Long workerId;
    private String month;
    private Double totalOvertimeHours;
    private BigDecimal totalPayoutAmount;
    private String settlementStatus;
    private List<OvertimeEntryDetail> entries;

    public OvertimeSummaryDto() {
    }

    public OvertimeSummaryDto(Long workerId, String month, Double totalOvertimeHours, BigDecimal totalPayoutAmount, String settlementStatus, List<OvertimeEntryDetail> entries) {
        this.workerId = workerId;
        this.month = month;
        this.totalOvertimeHours = totalOvertimeHours;
        this.totalPayoutAmount = totalPayoutAmount;
        this.settlementStatus = settlementStatus;
        this.entries = entries;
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

    public Double getTotalOvertimeHours() {
        return totalOvertimeHours;
    }

    public void setTotalOvertimeHours(Double totalOvertimeHours) {
        this.totalOvertimeHours = totalOvertimeHours;
    }

    public BigDecimal getTotalPayoutAmount() {
        return totalPayoutAmount;
    }

    public void setTotalPayoutAmount(BigDecimal totalPayoutAmount) {
        this.totalPayoutAmount = totalPayoutAmount;
    }

    public String getSettlementStatus() {
        return settlementStatus;
    }

    public void setSettlementStatus(String settlementStatus) {
        this.settlementStatus = settlementStatus;
    }

    public List<OvertimeEntryDetail> getEntries() {
        return entries;
    }

    public void setEntries(List<OvertimeEntryDetail> entries) {
        this.entries = entries;
    }

    public static class OvertimeEntryDetail {
        private LocalDate date;
        private Double overtimeHours;
        private BigDecimal amount;
        private String settlementStatus;

        public OvertimeEntryDetail() {
        }

        public OvertimeEntryDetail(LocalDate date, Double overtimeHours, BigDecimal amount, String settlementStatus) {
            this.date = date;
            this.overtimeHours = overtimeHours;
            this.amount = amount;
            this.settlementStatus = settlementStatus;
        }

        public LocalDate getDate() {
            return date;
        }

        public void setDate(LocalDate date) {
            this.date = date;
        }

        public Double getOvertimeHours() {
            return overtimeHours;
        }

        public void setOvertimeHours(Double overtimeHours) {
            this.overtimeHours = overtimeHours;
        }

        public BigDecimal getAmount() {
            return amount;
        }

        public void setAmount(BigDecimal amount) {
            this.amount = amount;
        }

        public String getSettlementStatus() {
            return settlementStatus;
        }

        public void setSettlementStatus(String settlementStatus) {
            this.settlementStatus = settlementStatus;
        }
    }
}
