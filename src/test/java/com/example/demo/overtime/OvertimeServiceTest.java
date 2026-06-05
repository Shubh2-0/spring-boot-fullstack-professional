package com.example.demo.overtime;

import com.example.demo.exception.BadRequestException;
import com.example.demo.exception.ConflictException;
import com.example.demo.worker.Designation;
import com.example.demo.worker.Worker;
import com.example.demo.worker.WorkerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class OvertimeServiceTest {

    @Mock
    private OvertimeRepository overtimeRepository;

    @Mock
    private WorkerRepository workerRepository;

    @Mock
    private RestTemplate restTemplate;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private OvertimeService overtimeService;

    private Worker worker;

    @BeforeEach
    public void setUp() {
        worker = new Worker(1L, "Ramesh Kumar", "9876543210", Designation.MASON, new BigDecimal("800.00"), true);
    }

    @Test
    public void testSettleOvertime_CurrentMonth_ThrowsBadRequest() {
        String currentMonth = YearMonth.now().toString(); // e.g. "2026-06"

        BadRequestException ex = assertThrows(BadRequestException.class, () -> {
            overtimeService.settleOvertime(1L, currentMonth);
        });

        assertEquals("CANNOT_SETTLE_CURRENT_MONTH", ex.getErrorCode());
    }

    @Test
    public void testSettleOvertime_FutureMonth_ThrowsBadRequest() {
        String futureMonth = YearMonth.now().plusMonths(1).toString();

        BadRequestException ex = assertThrows(BadRequestException.class, () -> {
            overtimeService.settleOvertime(1L, futureMonth);
        });

        assertEquals("CANNOT_SETTLE_CURRENT_MONTH", ex.getErrorCode());
    }

    @Test
    public void testSettleOvertime_NoPendingEntries_ThrowsConflict() {
        String pastMonth = YearMonth.now().minusMonths(1).toString();

        when(workerRepository.findById(1L)).thenReturn(Optional.of(worker));
        when(overtimeRepository.findByWorkerIdAndDateBetweenAndSettlementStatus(
            anyLong(), any(LocalDate.class), any(LocalDate.class), any(SettlementStatus.class)))
            .thenReturn(Collections.emptyList());

        when(overtimeRepository.findByWorkerIdAndDateBetween(
            anyLong(), any(LocalDate.class), any(LocalDate.class)))
            .thenReturn(Collections.emptyList());

        ConflictException ex = assertThrows(ConflictException.class, () -> {
            overtimeService.settleOvertime(1L, pastMonth);
        });

        assertEquals("NO_ENTRIES", ex.getErrorCode());
    }

    @Test
    public void testSettleOvertime_Successful_PublishesEvent() {
        String pastMonth = YearMonth.now().minusMonths(1).toString();

        when(workerRepository.findById(1L)).thenReturn(Optional.of(worker));

        OvertimeEntry pendingEntry = new OvertimeEntry(
            10L,
            worker,
            null,
            LocalDate.now().minusMonths(1),
            4.0,
            new BigDecimal("150.00"),
            new BigDecimal("600.00"),
            SettlementStatus.PENDING
        );

        when(overtimeRepository.findByWorkerIdAndDateBetweenAndSettlementStatus(
            anyLong(), any(LocalDate.class), any(LocalDate.class), any(SettlementStatus.class)))
            .thenReturn(Collections.singletonList(pendingEntry));

        BigDecimal settledAmount = overtimeService.settleOvertime(1L, pastMonth);

        assertEquals(new BigDecimal("600.00"), settledAmount);
        assertEquals(SettlementStatus.SETTLED, pendingEntry.getSettlementStatus());
        verify(overtimeRepository, times(1)).save(pendingEntry);
        verify(eventPublisher, times(1)).publishEvent(any(OvertimeSettledEvent.class));
    }
}
