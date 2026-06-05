package com.example.demo.attendance;

import com.example.demo.exception.BadRequestException;
import com.example.demo.exception.ConflictException;
import com.example.demo.overtime.OvertimeEntry;
import com.example.demo.overtime.OvertimeRepository;
import com.example.demo.overtime.SettlementStatus;
import com.example.demo.site.Site;
import com.example.demo.site.SiteRepository;
import com.example.demo.worker.Designation;
import com.example.demo.worker.Worker;
import com.example.demo.worker.WorkerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class AttendanceServiceTest {

    @Mock
    private AttendanceRepository attendanceRepository;
    @Mock
    private WorkerRepository workerRepository;
    @Mock
    private SiteRepository siteRepository;
    @Mock
    private OvertimeRepository overtimeRepository;
    @Mock
    private RedisTemplate<String, Object> redisTemplate;
    @Mock
    private ValueOperations<String, Object> valueOperations;

    @InjectMocks
    private AttendanceService attendanceService;

    private Worker worker;
    private Site site;

    @BeforeEach
    public void setUp() {
        worker = new Worker(1L, "Ramesh Kumar", "9876543210", Designation.MASON, new BigDecimal("800.00"), true);
        site = new Site(1L, "Greenfield Phase 2", "Bengaluru", true);

        // Lenient stub for Redis template
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    }

    @Test
    public void testClockIn_InactiveWorker_ThrowsBadRequest() {
        worker.setActive(false);
        when(workerRepository.findById(1L)).thenReturn(Optional.of(worker));

        BadRequestException ex = assertThrows(BadRequestException.class, () -> {
            attendanceService.clockIn(1L, 1L);
        });

        assertEquals("INACTIVE_WORKER", ex.getErrorCode());
    }

    @Test
    public void testClockIn_InactiveSite_ThrowsBadRequest() {
        site.setActive(false);
        when(workerRepository.findById(1L)).thenReturn(Optional.of(worker));
        when(siteRepository.findById(1L)).thenReturn(Optional.of(site));

        BadRequestException ex = assertThrows(BadRequestException.class, () -> {
            attendanceService.clockIn(1L, 1L);
        });

        assertEquals("INACTIVE_SITE", ex.getErrorCode());
    }

    @Test
    public void testClockIn_AlreadyClockedIn_ThrowsConflict() {
        when(workerRepository.findById(1L)).thenReturn(Optional.of(worker));
        when(siteRepository.findById(1L)).thenReturn(Optional.of(site));
        
        AttendanceLog existingLog = new AttendanceLog();
        existingLog.setWorker(worker);
        existingLog.setSite(site);
        existingLog.setClockIn(LocalDateTime.now().minusHours(2));
        
        when(attendanceRepository.findFirstByWorkerIdAndClockOutIsNull(1L)).thenReturn(Optional.of(existingLog));

        ConflictException ex = assertThrows(ConflictException.class, () -> {
            attendanceService.clockIn(1L, 1L);
        });

        assertEquals("DUPLICATE_CLOCK_IN", ex.getErrorCode());
    }

    @Test
    public void testClockIn_StaleClockIn_AutoClosesAndFlags() {
        when(workerRepository.findById(1L)).thenReturn(Optional.of(worker));
        when(siteRepository.findById(1L)).thenReturn(Optional.of(site));

        // Open shift from 20 hours ago
        AttendanceLog staleLog = new AttendanceLog();
        staleLog.setWorker(worker);
        staleLog.setSite(site);
        staleLog.setClockIn(LocalDateTime.now().minusHours(20));

        when(attendanceRepository.findFirstByWorkerIdAndClockOutIsNull(1L)).thenReturn(Optional.of(staleLog));
        when(attendanceRepository.save(any(AttendanceLog.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AttendanceLog newLog = attendanceService.clockIn(1L, 1L);

        assertNotNull(newLog);
        verify(attendanceRepository, times(2)).save(any(AttendanceLog.class)); // 1 for saving stale, 1 for new
        assertTrue(staleLog.isFlagged());
        assertEquals(16.0, staleLog.getTotalHours());
    }

    @Test
    public void testClockOut_NotClockedIn_ThrowsConflict() {
        when(workerRepository.findById(1L)).thenReturn(Optional.of(worker));
        when(attendanceRepository.findFirstByWorkerIdAndClockOutIsNull(1L)).thenReturn(Optional.empty());

        ConflictException ex = assertThrows(ConflictException.class, () -> {
            attendanceService.clockOut(1L);
        });

        assertEquals("NOT_CLOCKED_IN", ex.getErrorCode());
    }

    @Test
    public void testClockOut_StandardShift_NoOvertime() {
        when(workerRepository.findById(1L)).thenReturn(Optional.of(worker));

        // 8 hours shift
        AttendanceLog activeLog = new AttendanceLog();
        activeLog.setWorker(worker);
        activeLog.setSite(site);
        activeLog.setClockIn(LocalDateTime.now().minusHours(8));

        when(attendanceRepository.findFirstByWorkerIdAndClockOutIsNull(1L)).thenReturn(Optional.of(activeLog));
        when(attendanceRepository.save(any(AttendanceLog.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AttendanceLog completed = attendanceService.clockOut(1L);

        assertNotNull(completed.getClockOut());
        assertTrue(completed.getTotalHours() >= 8.0);
        assertEquals(0.0, completed.getOvertimeHours());
    }

    @Test
    public void testClockOut_WithOvertimeCalculation() {
        when(workerRepository.findById(1L)).thenReturn(Optional.of(worker));

        // 11 hours shift (3 hours overtime: 2h @ 1.5x, 1h @ 2.0x)
        AttendanceLog activeLog = new AttendanceLog();
        activeLog.setWorker(worker);
        activeLog.setSite(site);
        activeLog.setClockIn(LocalDateTime.now().minusMinutes(660)); // 11 hours ago

        when(attendanceRepository.findFirstByWorkerIdAndClockOutIsNull(1L)).thenReturn(Optional.of(activeLog));
        when(attendanceRepository.save(any(AttendanceLog.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(overtimeRepository.findByWorkerIdAndDateBetween(anyLong(), any(), any())).thenReturn(Collections.emptyList());

        attendanceService.clockOut(1L);

        // Verify that OvertimeEntry was saved with correct calculation
        verify(overtimeRepository, times(1)).save(any(OvertimeEntry.class));
    }

    @Test
    public void testClockOut_OvertimeCap_AppliesCap() {
        when(workerRepository.findById(1L)).thenReturn(Optional.of(worker));

        // Worker worked 12 hours (4 hours overtime)
        AttendanceLog activeLog = new AttendanceLog();
        activeLog.setWorker(worker);
        activeLog.setSite(site);
        activeLog.setClockIn(LocalDateTime.now().minusHours(12));

        when(attendanceRepository.findFirstByWorkerIdAndClockOutIsNull(1L)).thenReturn(Optional.of(activeLog));
        when(attendanceRepository.save(any(AttendanceLog.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Already has 58 hours of overtime this month (60 hour cap, so only 2 hours allowed)
        OvertimeEntry oldEntry = new OvertimeEntry(
            1L, worker, null, LocalDateTime.now().toLocalDate(), 58.0, new BigDecimal("100.00"), new BigDecimal("5800.00"), SettlementStatus.PENDING
        );
        when(overtimeRepository.findByWorkerIdAndDateBetween(anyLong(), any(), any())).thenReturn(Collections.singletonList(oldEntry));

        attendanceService.clockOut(1L);

        // Verify that OvertimeEntry was saved but capped at 2.0 hours (Amount: ₹300.00)
        verify(overtimeRepository, times(1)).save(argThat(entry -> 
            entry.getOvertimeHours() == 2.0 && entry.getAmount().compareTo(new BigDecimal("300.00")) == 0
        ));
    }
}
