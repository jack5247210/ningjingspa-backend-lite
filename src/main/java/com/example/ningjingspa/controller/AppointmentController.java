package com.example.ningjingspa.controller;

import com.example.ningjingspa.entity.Holiday;
import com.example.ningjingspa.entity.User;
import com.example.ningjingspa.req.AppointmentReq;
import com.example.ningjingspa.res.AppointmentRes;
import com.example.ningjingspa.service.AppointmentService;
import com.example.ningjingspa.service.HolidayService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@RestController
@RequestMapping("/api/appointments")
public class AppointmentController {

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private HolidayService holidayService;

    private User requireCurrentUser(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User user)) {
            throw new AccessDeniedException("請先登入");
        }
        return user;
    }

    // 管理者：取得所有預約
    @GetMapping("/admin/all")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<List<AppointmentRes>> getAllAppointments() {
        List<AppointmentRes> res = appointmentService.getAllAppointments();
        return ResponseEntity.ok(res);
    }

    // 使用者：新增預約（強制使用當前登入者身分，防止 IDOR）
    @PostMapping
    public ResponseEntity<AppointmentRes> create(@RequestBody AppointmentReq req, Authentication authentication) {
        User currentUser = requireCurrentUser(authentication);
        req.setUserId(currentUser.getUserId());
        AppointmentRes res = appointmentService.create(req);
        return ResponseEntity.ok(res);
    }

    // 使用者：查詢自己的預約（僅允許查本人或管理員查詢）
    @GetMapping("/user/{userId}")
    public ResponseEntity<List<AppointmentRes>> getByUser(
            @PathVariable("userId") Integer userId,
            Authentication authentication) {
        User currentUser = requireCurrentUser(authentication);
        boolean isAdmin = Boolean.TRUE.equals(currentUser.getIsAdmin());
        if (!isAdmin && !Objects.equals(currentUser.getUserId(), userId)) {
            throw new AccessDeniedException("無權查詢他人預約紀錄");
        }
        return ResponseEntity.ok(appointmentService.getByUser(userId));
    }

    // 使用者：查詢自己的預約（無需傳 userId）
    @GetMapping("/me")
    public ResponseEntity<List<AppointmentRes>> getMyAppointments(Authentication authentication) {
        User currentUser = requireCurrentUser(authentication);
        return ResponseEntity.ok(appointmentService.getByUser(currentUser.getUserId()));
    }

    // 使用者：取消預約（強制以登入者身分驗證）
    @DeleteMapping("/{appointmentId}")
    public ResponseEntity<Void> cancel(
            @PathVariable("appointmentId") Integer appointmentId,
            @RequestParam(value = "userId", required = false) Integer ignoredUserId,
            Authentication authentication) {
        User currentUser = requireCurrentUser(authentication);
        appointmentService.cancel(appointmentId, currentUser.getUserId());
        return ResponseEntity.noContent().build();
    }

    // 取得日期區間內每天的剩餘名額（排除公休日）
    @GetMapping("/availability")
    public ResponseEntity<Map<LocalDate, Integer>> getAvailability(
            @RequestParam("start") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam("end") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {

        Map<LocalDate, Integer> counts = appointmentService.getDailyCounts(start, end);
        Map<LocalDate, Integer> available = new HashMap<>();
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            if (appointmentService.isHoliday(date)) {
                available.put(date, 0);
            } else {
                int booked = counts.getOrDefault(date, 0);
                available.put(date, Math.max(0, 2 - booked));
            }
        }
        return ResponseEntity.ok(available);
    }

    // 取得指定日期的各時段即時可預約狀態
    @GetMapping("/slots")
    public ResponseEntity<List<Map<String, Object>>> getSlots(
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(appointmentService.getSlotAvailability(date));
    }

    @PutMapping("/admin/{appointmentId}/confirm")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<Void> confirmAppointment(@PathVariable("appointmentId") Integer appointmentId) {
        appointmentService.confirmAppointment(appointmentId);
        return ResponseEntity.ok().build();
    }

    @PutMapping("/admin/{appointmentId}/reject")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<Void> rejectAppointment(@PathVariable("appointmentId") Integer appointmentId) {
        appointmentService.rejectAppointment(appointmentId);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/admin/holidays")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<Holiday> addHoliday(@RequestBody Holiday holiday) {
        return ResponseEntity.ok(holidayService.addHoliday(holiday));
    }

    @DeleteMapping("/admin/holidays/{id}")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<Void> deleteHoliday(@PathVariable("id") Integer id) {
        holidayService.deleteHoliday(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/holidays")
    public ResponseEntity<List<Holiday>> getHolidays() {
        return ResponseEntity.ok(holidayService.getAllHolidays());
    }
}
