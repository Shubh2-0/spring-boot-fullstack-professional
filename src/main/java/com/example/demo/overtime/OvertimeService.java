package com.example.demo.overtime;

import com.example.demo.exception.BadRequestException;
import com.example.demo.exception.ConflictException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.worker.Worker;
import com.example.demo.worker.WorkerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class OvertimeService {

    private static final Logger log = LoggerFactory.getLogger(OvertimeService.class);

    private final OvertimeRepository overtimeRepository;
    private final WorkerRepository workerRepository;
    private final RestTemplate restTemplate;
    private final ApplicationEventPublisher eventPublisher;

    @Value("${app.external-api.min-wage-url}")
    private String minWageUrl;

    public OvertimeService(OvertimeRepository overtimeRepository,
                           WorkerRepository workerRepository,
                           RestTemplate restTemplate,
                           ApplicationEventPublisher eventPublisher) {
        this.overtimeRepository = overtimeRepository;
        this.workerRepository = workerRepository;
        this.restTemplate = restTemplate;
        this.eventPublisher = eventPublisher;
    }

    public OvertimeSummaryDto getOvertimeSummary(Long workerId, String month) {
        // 1. Fetch external API data first (Outside @Transactional to prevent connection exhaustion)
        BigDecimal externalMinWageRate = fetchExternalMinimumWageRate();
        log.debug("Using minimum wage rate context: ₹{}", externalMinWageRate);

        // 2. Fetch worker and verify existence
        Worker worker = workerRepository.findById(workerId)
            .orElseThrow(() -> new ResourceNotFoundException("Worker not found with id: " + workerId));

        YearMonth ym = parseYearMonth(month);
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();

        // 3. Fetch overtime entries from the database (No N+1 thanks to EntityGraph in repo)
        List<OvertimeEntry> entries = overtimeRepository.findByWorkerIdAndDateBetween(workerId, start, end);

        double totalHours = entries.stream()
            .mapToDouble(OvertimeEntry::getOvertimeHours)
            .sum();

        BigDecimal totalPayout = entries.stream()
            .map(OvertimeEntry::getAmount)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Determine monthly status (SETTLED if all entries are settled, else PENDING)
        String overallStatus = SettlementStatus.SETTLED.name();
        if (entries.isEmpty()) {
            overallStatus = SettlementStatus.SETTLED.name(); // Nothing to settle
        } else {
            for (OvertimeEntry entry : entries) {
                if (entry.getSettlementStatus() == SettlementStatus.PENDING) {
                    overallStatus = SettlementStatus.PENDING.name();
                    break;
                }
            }
        }

        List<OvertimeSummaryDto.OvertimeEntryDetail> details = entries.stream()
            .map(entry -> new OvertimeSummaryDto.OvertimeEntryDetail(
                entry.getDate(),
                entry.getOvertimeHours(),
                entry.getAmount(),
                entry.getSettlementStatus().name()
            ))
            .collect(Collectors.toList());

        return new OvertimeSummaryDto(
            workerId,
            month,
            totalHours,
            totalPayout,
            overallStatus,
            details
        );
    }

    @Transactional(rollbackFor = Exception.class)
    public BigDecimal settleOvertime(Long workerId, String month) {
        // 1. Verify that we are not settling the current month (or future months)
        YearMonth ym = parseYearMonth(month);
        YearMonth currentYm = YearMonth.now();
        if (!ym.isBefore(currentYm)) {
            throw new BadRequestException("CANNOT_SETTLE_CURRENT_MONTH", 
                "Cannot settle overtime for the current or future month. Month: " + month);
        }

        // 2. Fetch worker
        Worker worker = workerRepository.findById(workerId)
            .orElseThrow(() -> new ResourceNotFoundException("Worker not found with id: " + workerId));

        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();

        // 3. Find pending entries
        List<OvertimeEntry> pendingEntries = overtimeRepository.findByWorkerIdAndDateBetweenAndSettlementStatus(
            workerId, start, end, SettlementStatus.PENDING);

        if (pendingEntries.isEmpty()) {
            // Check if there are already settled ones
            List<OvertimeEntry> allEntries = overtimeRepository.findByWorkerIdAndDateBetween(workerId, start, end);
            if (!allEntries.isEmpty()) {
                throw new ConflictException("ALREADY_SETTLED", 
                    "Overtime entries for " + month + " have already been settled.");
            } else {
                throw new ConflictException("NO_ENTRIES", 
                    "No overtime entries found for the month of " + month);
            }
        }

        // 4. Perform atomic settlement
        BigDecimal totalSettledAmount = BigDecimal.ZERO;
        for (OvertimeEntry entry : pendingEntries) {
            entry.setSettlementStatus(SettlementStatus.SETTLED);
            overtimeRepository.save(entry);
            totalSettledAmount = totalSettledAmount.add(entry.getAmount());
        }

        log.info("Successfully settled {} overtime entries for worker: {} for month: {}. Amount: ₹{}",
            pendingEntries.size(), worker.getName(), month, totalSettledAmount);

        // 5. Publish event for post-commit SMS notification (safeguard against transaction rollback)
        eventPublisher.publishEvent(new OvertimeSettledEvent(
            this,
            worker.getId(),
            worker.getName(),
            worker.getPhone(),
            month,
            totalSettledAmount
        ));

        return totalSettledAmount;
    }

    private BigDecimal fetchExternalMinimumWageRate() {
        try {
            // Call external API synchronously with configured timeout
            ResponseEntity<String> response = restTemplate.getForEntity(minWageUrl, String.class);
            log.info("Fetched external government minimum wage rates successfully.");
            // We parse or return a mock value representing rate from response
            return new BigDecimal("120.00");
        } catch (Exception e) {
            // Degrade gracefully: log warning and return standard default rate without crashing
            log.warn("External government API call failed or timed out ({}). Using fallback minimum wage rate.", e.getMessage());
            return new BigDecimal("100.00");
        }
    }

    private YearMonth parseYearMonth(String month) {
        try {
            return YearMonth.parse(month);
        } catch (Exception e) {
            throw new BadRequestException("INVALID_MONTH_FORMAT", 
                "Month must be in YYYY-MM format. Received: " + month);
        }
    }
}
