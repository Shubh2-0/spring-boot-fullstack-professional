package com.example.demo.attendance;

import com.example.demo.dto.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/attendance")
public class AttendanceController {

    private final AttendanceService attendanceService;

    public AttendanceController(AttendanceService attendanceService) {
        this.attendanceService = attendanceService;
    }

    @PostMapping("/clock-in")
    public ResponseEntity<AttendanceLog> clockIn(@Valid @RequestBody ClockInRequest request) {
        AttendanceLog logEntry = attendanceService.clockIn(request.getWorkerId(), request.getSiteId());
        return new ResponseEntity<>(logEntry, HttpStatus.CREATED);
    }

    @PostMapping("/clock-out")
    public ResponseEntity<AttendanceLog> clockOut(@Valid @RequestBody ClockOutRequest request) {
        AttendanceLog logEntry = attendanceService.clockOut(request.getWorkerId());
        return ResponseEntity.ok(logEntry);
    }

    @GetMapping("/active")
    public ResponseEntity<List<ActiveWorkerDto>> getActiveWorkers() {
        return ResponseEntity.ok(attendanceService.getActiveWorkers());
    }

    @GetMapping("/log")
    public ResponseEntity<PageResponse<AttendanceLog>> getAttendanceHistory(
            @RequestParam Long workerId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        
        Pageable pageable = PageRequest.of(page, size, Sort.by("clockIn").descending());
        Page<AttendanceLog> historyPage = attendanceService.getAttendanceHistory(workerId, from, to, pageable);
        return ResponseEntity.ok(PageResponse.fromPage(historyPage));
    }
}
