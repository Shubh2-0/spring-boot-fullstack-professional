package com.example.demo.overtime;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/overtime")
public class OvertimeController {

    private final OvertimeService overtimeService;

    public OvertimeController(OvertimeService overtimeService) {
        this.overtimeService = overtimeService;
    }

    @GetMapping("/summary/{workerId}")
    public ResponseEntity<OvertimeSummaryDto> getOvertimeSummary(
            @PathVariable Long workerId,
            @RequestParam String month) {
        return ResponseEntity.ok(overtimeService.getOvertimeSummary(workerId, month));
    }

    @PostMapping("/settle/{workerId}")
    public ResponseEntity<OvertimeSettleResponse> settleOvertime(
            @PathVariable Long workerId,
            @RequestParam String month) {
        BigDecimal settledAmount = overtimeService.settleOvertime(workerId, month);
        
        OvertimeSettleResponse response = new OvertimeSettleResponse(
            workerId,
            month,
            settledAmount,
            SettlementStatus.SETTLED.name()
        );
            
        return ResponseEntity.ok(response);
    }
}
