package com.example.demo.attendance;

import com.example.demo.exception.BadRequestException;
import com.example.demo.exception.ConflictException;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.overtime.OvertimeEntry;
import com.example.demo.overtime.OvertimeRepository;
import com.example.demo.overtime.SettlementStatus;
import com.example.demo.site.Site;
import com.example.demo.site.SiteRepository;
import com.example.demo.worker.Worker;
import com.example.demo.worker.WorkerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
public class AttendanceService {

    private static final Logger log = LoggerFactory.getLogger(AttendanceService.class);

    private final AttendanceRepository attendanceRepository;
    private final WorkerRepository workerRepository;
    private final SiteRepository siteRepository;
    private final OvertimeRepository overtimeRepository;
    private final RedisTemplate<String, Object> redisTemplate;

    private static final String ACTIVE_WORKER_KEY_PREFIX = "active_worker:";
    private static final int MAX_SHIFT_HOURS_TTL = 16;

    public AttendanceService(AttendanceRepository attendanceRepository,
                             WorkerRepository workerRepository,
                             SiteRepository siteRepository,
                             OvertimeRepository overtimeRepository,
                             RedisTemplate<String, Object> redisTemplate) {
        this.attendanceRepository = attendanceRepository;
        this.workerRepository = workerRepository;
        this.siteRepository = siteRepository;
        this.overtimeRepository = overtimeRepository;
        this.redisTemplate = redisTemplate;
    }

    @Transactional
    public AttendanceLog clockIn(Long workerId, Long siteId) {
        LocalDateTime now = LocalDateTime.now();

        // 1. Worker must exist and be active
        Worker worker = workerRepository.findById(workerId)
            .orElseThrow(() -> new ResourceNotFoundException("Worker not found with id: " + workerId));
        if (!worker.isActive()) {
            throw new BadRequestException("INACTIVE_WORKER", "Worker is inactive and cannot clock in.");
        }

        // 2. Site must exist and be active
        Site site = siteRepository.findById(siteId)
            .orElseThrow(() -> new ResourceNotFoundException("Site not found with id: " + siteId));
        if (!site.isActive()) {
            throw new BadRequestException("INACTIVE_SITE", "Site is inactive and cannot accept clock-ins.");
        }

        // 3. Worker cannot clock in if already clocked in (no double entry)
        Optional<AttendanceLog> activeLogOpt = attendanceRepository.findFirstByWorkerIdAndClockOutIsNull(workerId);
        if (activeLogOpt.isPresent()) {
            AttendanceLog activeLog = activeLogOpt.get();
            // TTL safety net check: if the existing open log is older than 16 hours, auto-flag and close it
            Duration duration = Duration.between(activeLog.getClockIn(), now);
            if (duration.toHours() >= MAX_SHIFT_HOURS_TTL) {
                activeLog.setClockOut(activeLog.getClockIn().plusHours(MAX_SHIFT_HOURS_TTL));
                activeLog.setTotalHours((double) MAX_SHIFT_HOURS_TTL);
                activeLog.setOvertimeHours(calculateOvertimeHoursForLog(activeLog.getTotalHours()));
                activeLog.setFlagged(true);
                attendanceRepository.save(activeLog);
                log.info("Stale open shift found for worker ID: {}. Auto-flagged and closed.", workerId);
            } else {
                throw new ConflictException("DUPLICATE_CLOCK_IN", 
                    "Worker is already clocked in at Site: " + activeLog.getSite().getSiteName());
            }
        }

        // Create new log using standard setters (Lombok builder removed)
        AttendanceLog logEntry = new AttendanceLog();
        logEntry.setWorker(worker);
        logEntry.setSite(site);
        logEntry.setClockIn(now);
        logEntry.setFlagged(false);

        AttendanceLog saved = attendanceRepository.save(logEntry);

        // Cache active worker details to Redis with 16h TTL
        ActiveWorkerDto cacheDto = new ActiveWorkerDto(
            worker.getId(),
            worker.getName(),
            worker.getDesignation().name(),
            worker.getDailyWageRate(),
            site.getId(),
            site.getSiteName(),
            now
        );

        try {
            String cacheKey = ACTIVE_WORKER_KEY_PREFIX + workerId;
            redisTemplate.opsForValue().set(cacheKey, cacheDto, MAX_SHIFT_HOURS_TTL, TimeUnit.HOURS);
            log.info("Cached active status for worker ID: {} for {} hours", workerId, MAX_SHIFT_HOURS_TTL);
        } catch (Exception e) {
            log.warn("Failed to write to Redis cache for worker ID: {}. Gracefully falling back. Error: {}", 
                workerId, e.getMessage());
        }

        return saved;
    }

    @Transactional
    public AttendanceLog clockOut(Long workerId) {
        LocalDateTime now = LocalDateTime.now();

        // 1. Worker must exist
        Worker worker = workerRepository.findById(workerId)
            .orElseThrow(() -> new ResourceNotFoundException("Worker not found with id: " + workerId));

        // 2. Worker must be currently clocked in
        AttendanceLog activeLog = attendanceRepository.findFirstByWorkerIdAndClockOutIsNull(workerId)
            .orElseThrow(() -> new ConflictException("NOT_CLOCKED_IN", "Worker is not currently clocked in."));

        // Calculate hours
        activeLog.setClockOut(now);
        double totalHours = Duration.between(activeLog.getClockIn(), now).toMinutes() / 60.0;
        activeLog.setTotalHours(totalHours);

        // Auto-flag if exceeds 16 hours
        if (totalHours > MAX_SHIFT_HOURS_TTL) {
            activeLog.setFlagged(true);
            log.warn("Shift for worker ID: {} exceeded {} hours. Auto-flagged for review.", workerId, MAX_SHIFT_HOURS_TTL);
        }

        // Calculate actual overtime hours from the shift
        double rawOvertime = calculateOvertimeHoursForLog(totalHours);
        activeLog.setOvertimeHours(rawOvertime);

        AttendanceLog saved = attendanceRepository.save(activeLog);

        // Overtime Entry creation with monthly cap logic
        if (rawOvertime > 0) {
            processOvertimeCalculation(worker, activeLog, rawOvertime);
        }

        // Remove from Redis active cache
        try {
            String cacheKey = ACTIVE_WORKER_KEY_PREFIX + workerId;
            redisTemplate.delete(cacheKey);
            log.info("Evicted active status cache for worker ID: {}", workerId);
        } catch (Exception e) {
            log.warn("Failed to remove worker ID: {} from Redis cache. Error: {}", workerId, e.getMessage());
        }

        return saved;
    }

    public List<ActiveWorkerDto> getActiveWorkers() {
        try {
            Set<String> keys = redisTemplate.keys(ACTIVE_WORKER_KEY_PREFIX + "*");
            if (keys == null || keys.isEmpty()) {
                return Collections.emptyList();
            }

            List<Object> values = redisTemplate.opsForValue().multiGet(keys);
            if (values == null) {
                return Collections.emptyList();
            }

            List<ActiveWorkerDto> activeWorkers = new ArrayList<>();
            for (Object val : values) {
                if (val instanceof ActiveWorkerDto) {
                    activeWorkers.add((ActiveWorkerDto) val);
                }
            }
            return activeWorkers;
        } catch (Exception e) {
            log.warn("Redis is unavailable. Falling back to Database to fetch active workers. Error: {}", e.getMessage());
            
            // Graceful degradation: query active logs from the DB
            List<AttendanceLog> activeLogs = attendanceRepository.findByClockOutIsNull();
            List<ActiveWorkerDto> result = new ArrayList<>();
            for (AttendanceLog logEntry : activeLogs) {
                result.add(new ActiveWorkerDto(
                    logEntry.getWorker().getId(),
                    logEntry.getWorker().getName(),
                    logEntry.getWorker().getDesignation().name(),
                    logEntry.getWorker().getDailyWageRate(),
                    logEntry.getSite().getId(),
                    logEntry.getSite().getSiteName(),
                    logEntry.getClockIn()
                ));
            }
            return result;
        }
    }

    public Page<AttendanceLog> getAttendanceHistory(Long workerId, LocalDate from, LocalDate to, Pageable pageable) {
        if (from.isAfter(to)) {
            throw new BadRequestException("INVALID_DATE_RANGE", "Start date cannot be after end date.");
        }

        LocalDateTime startDateTime = from.atStartOfDay();
        LocalDateTime endDateTime = to.atTime(23, 59, 59, 999999999);

        return attendanceRepository.findByWorkerIdAndClockInBetween(workerId, startDateTime, endDateTime, pageable);
    }

    private double calculateOvertimeHoursForLog(double totalHours) {
        if (totalHours > 8.0) {
            return totalHours - 8.0;
        }
        return 0.0;
    }

    private void processOvertimeCalculation(Worker worker, AttendanceLog attendanceLog, double rawOvertime) {
        LocalDate date = attendanceLog.getClockIn().toLocalDate();
        LocalDate startOfMonth = date.withDayOfMonth(1);
        LocalDate endOfMonth = date.withDayOfMonth(date.lengthOfMonth());

        // Find existing overtime entries in this month
        List<OvertimeEntry> monthlyEntries = overtimeRepository.findByWorkerIdAndDateBetween(
            worker.getId(), startOfMonth, endOfMonth);

        double accumulatedOvertime = monthlyEntries.stream()
            .mapToDouble(OvertimeEntry::getOvertimeHours)
            .sum();

        double remainingCap = Math.max(0.0, 60.0 - accumulatedOvertime);
        if (remainingCap <= 0) {
            log.info("Worker ID: {} has already hit the monthly overtime cap of 60 hours. Skipping overtime entry.", worker.getId());
            return;
        }

        double cappedOvertime = Math.min(rawOvertime, remainingCap);

        // Derived hourly wage rate = daily wage rate / 8
        BigDecimal baseHourlyRate = worker.getDailyWageRate().divide(BigDecimal.valueOf(8), 4, RoundingMode.HALF_UP);

        // Tiered calculation: 1.5x for first 2 hours, 2x for remaining
        double firstTierHours = Math.min(2.0, cappedOvertime);
        double secondTierHours = Math.max(0.0, cappedOvertime - 2.0);

        BigDecimal firstTierPayout = BigDecimal.valueOf(firstTierHours)
            .multiply(BigDecimal.valueOf(1.5))
            .multiply(baseHourlyRate);

        BigDecimal secondTierPayout = BigDecimal.valueOf(secondTierHours)
            .multiply(BigDecimal.valueOf(2.0))
            .multiply(baseHourlyRate);

        BigDecimal totalPayout = firstTierPayout.add(secondTierPayout).setScale(2, RoundingMode.HALF_UP);
        BigDecimal effectiveRate = totalPayout.divide(BigDecimal.valueOf(cappedOvertime), 2, RoundingMode.HALF_UP);

        OvertimeEntry entry = new OvertimeEntry(
            null,
            worker,
            attendanceLog,
            date,
            cappedOvertime,
            effectiveRate,
            totalPayout,
            SettlementStatus.PENDING
        );

        overtimeRepository.save(entry);
        log.info("Recorded OvertimeEntry for Worker: {}, Hours: {} (Capped from {}), Amount: ₹{}", 
            worker.getName(), cappedOvertime, rawOvertime, totalPayout);
    }
}
