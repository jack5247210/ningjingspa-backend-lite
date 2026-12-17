package com.example.ningjingspa.service;

import com.example.ningjingspa.dao.AppointmentDao;
import com.example.ningjingspa.dao.EssentialOilDao;
import com.example.ningjingspa.dao.HolidayDao;
import com.example.ningjingspa.dao.ProductDao;
import com.example.ningjingspa.dao.UserDao;
import com.example.ningjingspa.entity.Appointment;
import com.example.ningjingspa.entity.Product;
import com.example.ningjingspa.entity.User;
import com.example.ningjingspa.req.AppointmentReq;
import com.example.ningjingspa.res.AppointmentRes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@Transactional
public class AppointmentService {

    private static final Logger log = LoggerFactory.getLogger(AppointmentService.class);
    private static final DateTimeFormatter DISPLAY_FMT = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");
    private final Object bookingLock = new Object();

    @Autowired
    private AppointmentDao appointmentdao;

    @Autowired
    private UserDao userdao;

    @Autowired
    private ProductDao productdao;

    @Autowired
    private EssentialOilDao essentialOildao;

    @Autowired
    private HolidayDao holidaydao;

    @Autowired
    private LineMessagingService lineMessagingService;

    @Autowired
    private MailService mailService;

    // 預約（加入同步鎖防併發超賣 + 寄發 Email 待確認通知）
    public AppointmentRes create(AppointmentReq req) {
        if (req.getAppointmentTime() == null || req.getProductId() == null) {
            throw new IllegalArgumentException("請選擇預約日期、時段與療程");
        }
        LocalDateTime appointmentTime = req.getAppointmentTime();
        LocalDate appointmentDate = appointmentTime.toLocalDate();

        if (isHoliday(appointmentDate)) {
            throw new RuntimeException("公休日無法預約");
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime maxTime = now.plusDays(21);
        if (appointmentDate.isBefore(now.toLocalDate()) || appointmentTime.isAfter(maxTime)) {
            throw new RuntimeException("只能預約今天起未來三週內的日期");
        }
        if (appointmentDate.isEqual(now.toLocalDate()) && appointmentTime.isBefore(now)) {
            throw new RuntimeException("不能預約已經過去的時間");
        }

        Appointment saved;
        synchronized (bookingLock) {
            checkTimeSlotConflict(appointmentTime);

            LocalDateTime startOfDay = appointmentDate.atStartOfDay();
            LocalDateTime endOfDay = appointmentDate.atTime(23, 59, 59);
            int count = appointmentdao.countActiveByDateRange(startOfDay, endOfDay);
            if (count >= 2) {
                throw new RuntimeException("此日期預約已滿，請選擇其他日期");
            }

            User user = userdao.findById(req.getUserId())
                    .orElseThrow(() -> new RuntimeException("使用者不存在"));
            Product product = productdao.findById(req.getProductId())
                    .orElseThrow(() -> new RuntimeException("產品不存在"));

            Appointment appointment = new Appointment();
            appointment.setUser(user);
            appointment.setProduct(product);
            appointment.setAppointmentTime(appointmentTime);
            appointment.setStatus("pending");

            if (req.getOilId() != null) {
                appointment.setOilId(req.getOilId());
            }
            if (req.getHealthNotes() != null && !req.getHealthNotes().isBlank()) {
                String notes = req.getHealthNotes().trim();
                appointment.setHealthNotes(notes.length() > 500 ? notes.substring(0, 500) : notes);
            }

            saved = appointmentdao.save(appointment);
        }

        String timeText = saved.getAppointmentTime().format(DISPLAY_FMT);
        mailService.sendAppointmentNotification(
                saved.getUser().getEmail(),
                "【寧境芳療】已收到您的預約申請（待確認）",
                "預約申請已收到",
                "<p>" + saved.getUser().getName() + " 您好，我們已收到您的預約申請，芳療師確認後將再次通知您。</p>"
                        + "<p><strong>療程項目：</strong>" + saved.getProduct().getTitle() + "<br>"
                        + "<strong>預約時間：</strong>" + timeText + "<br>"
                        + "<strong>目前狀態：</strong>待確認</p>"
        );

        return convertToRes(saved);
    }

    // 取得指定日期的各時段即時狀態
    public List<Map<String, Object>> getSlotAvailability(LocalDate date) {
        record SlotDef(String value, String label, LocalTime start, LocalTime end) {}
        List<SlotDef> defs = List.of(
                new SlotDef("09:00", "09:00 – 11:00", LocalTime.of(9, 0), LocalTime.of(11, 0)),
                new SlotDef("14:00", "14:00 – 16:00", LocalTime.of(14, 0), LocalTime.of(16, 0)),
                new SlotDef("16:00", "16:00 – 18:00", LocalTime.of(16, 0), LocalTime.of(18, 0)),
                new SlotDef("18:30", "18:30 – 20:00", LocalTime.of(18, 30), LocalTime.of(20, 0))
        );

        boolean holiday = isHoliday(date);
        LocalDateTime now = LocalDateTime.now();
        boolean outOfRange = date.isBefore(now.toLocalDate()) || date.isAfter(now.toLocalDate().plusDays(21));
        int dailyBooked = holiday || outOfRange ? 2
                : appointmentdao.countActiveByDateRange(date.atStartOfDay(), date.atTime(23, 59, 59));

        List<Map<String, Object>> result = new ArrayList<>();
        for (SlotDef def : defs) {
            boolean available = !holiday && !outOfRange && dailyBooked < 2;
            if (available) {
                LocalDateTime slotStart = date.atTime(def.start());
                LocalDateTime slotEnd = date.atTime(def.end()).minusSeconds(1);
                if (slotStart.isBefore(now)) {
                    available = false;
                } else {
                    List<Appointment> existing = appointmentdao.findActiveBetween(slotStart, slotEnd);
                    if (!existing.isEmpty()) {
                        available = false;
                    }
                }
            }
            Map<String, Object> slot = new LinkedHashMap<>();
            slot.put("value", def.value());
            slot.put("label", def.label());
            slot.put("available", available);
            result.add(slot);
        }
        return result;
    }

    public List<AppointmentRes> getByUser(Integer userId) {
        List<Appointment> pending = appointmentdao.findByUserUserIdAndStatusWithProduct(userId, "pending");
        List<Appointment> confirmed = appointmentdao.findByUserUserIdAndStatusWithProduct(userId, "confirmed");
        List<Appointment> all = new ArrayList<>();
        all.addAll(pending);
        all.addAll(confirmed);
        all.sort((a, b) -> a.getAppointmentTime().compareTo(b.getAppointmentTime()));
        return all.stream().map(this::convertToRes).collect(Collectors.toList());
    }

    // 取消預約（距離預約時間 24 小時內禁止線上自助取消）
    public void cancel(Integer appointmentId, Integer userId) {
        Appointment appointment = appointmentdao.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("預約不存在"));
        if (!Objects.equals(appointment.getUser().getUserId(), userId)) {
            throw new RuntimeException("您沒有權限取消此預約");
        }
        if (!"pending".equals(appointment.getStatus()) && !"confirmed".equals(appointment.getStatus())) {
            throw new RuntimeException("此預約無法取消");
        }
        if (appointment.getAppointmentTime() != null
                && appointment.getAppointmentTime().isBefore(LocalDateTime.now().plusHours(24))) {
            throw new RuntimeException("距離預約時間不足 24 小時，無法線上取消，請透過官方 LINE 聯繫芳療師協助處理");
        }
        appointment.setStatus("cancelled");
        appointmentdao.save(appointment);

        String timeText = appointment.getAppointmentTime().format(DISPLAY_FMT);
        mailService.sendAppointmentNotification(
                appointment.getUser().getEmail(),
                "【寧境芳療】預約取消通知",
                "您的預約已取消",
                "<p>" + appointment.getUser().getName() + " 您好，您已取消以下預約：</p>"
                        + "<p><strong>療程項目：</strong>" + appointment.getProduct().getTitle() + "<br>"
                        + "<strong>原預約時間：</strong>" + timeText + "</p>"
                        + "<p>期待未來再次於寧境與您相見。</p>"
        );
    }

    public Map<LocalDate, Integer> getDailyCounts(LocalDate startDate, LocalDate endDate) {
        LocalDateTime start = startDate.atStartOfDay();
        LocalDateTime end = endDate.atTime(23, 59, 59);
        List<Appointment> appointments = appointmentdao.findActiveBetween(start, end);

        Map<LocalDate, Integer> counts = new HashMap<>();
        for (Appointment a : appointments) {
            LocalDate date = a.getAppointmentTime().toLocalDate();
            counts.put(date, counts.getOrDefault(date, 0) + 1);
        }

        for (LocalDate date = startDate; !date.isAfter(endDate); date = date.plusDays(1)) {
            counts.putIfAbsent(date, 0);
        }
        return counts;
    }

    // 管理者確認預約（LINE + Email 雙軌通知）
    public void confirmAppointment(Integer appointmentId) {
        Appointment appointment = appointmentdao.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("預約不存在"));
        if (!"pending".equals(appointment.getStatus())) {
            throw new RuntimeException("只有待確認的預約可以確認");
        }
        appointment.setStatus("confirmed");
        appointmentdao.save(appointment);

        User user = appointment.getUser();
        String productName = appointment.getProduct().getTitle();
        String timeText = appointment.getAppointmentTime().format(DISPLAY_FMT);

        if (user.getLineUserId() != null && !user.getLineUserId().isEmpty()) {
            String message = String.format(
                "【寧境芳療】預約已確認\n\n療程：%s\n時間：%s\n\n我們期待為您服務！",
                productName, timeText
            );
            try {
                lineMessagingService.pushMessage(user.getLineUserId(), message);
            } catch (Exception e) {
                log.warn("LINE push failed: {}", e.getMessage());
            }
        }

        mailService.sendAppointmentNotification(
                user.getEmail(),
                "【寧境芳療】您的預約已確認",
                "預約確認成功",
                "<p>" + user.getName() + " 您好，芳療師已確認您的預約！</p>"
                        + "<p><strong>療程項目：</strong>" + productName + "<br>"
                        + "<strong>預約時間：</strong>" + timeText + "</p>"
                        + "<p>請於預約時間準時抵達，我們期待為您服務。</p>"
        );
    }

    public void rejectAppointment(Integer appointmentId) {
        Appointment appointment = appointmentdao.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("預約不存在"));
        if (!"pending".equals(appointment.getStatus())) {
            throw new RuntimeException("只有待確認的預約可以拒絕");
        }
        appointment.setStatus("cancelled");
        appointmentdao.save(appointment);

        String timeText = appointment.getAppointmentTime().format(DISPLAY_FMT);
        mailService.sendAppointmentNotification(
                appointment.getUser().getEmail(),
                "【寧境芳療】預約時段調整通知",
                "很抱歉，此時段無法安排",
                "<p>" + appointment.getUser().getName() + " 您好，您申請的「" + appointment.getProduct().getTitle()
                        + "」（" + timeText + "）目前無法安排，歡迎重新選擇其他可預約時段或透過官方 LINE 聯繫我們。</p>"
        );
    }

    public List<AppointmentRes> getAllAppointments() {
        List<Appointment> appointments = appointmentdao.findAllWithUserAndProduct();
        return appointments.stream()
                .map(this::convertToRes)
                .collect(Collectors.toList());
    }

    private void checkTimeSlotConflict(LocalDateTime appointmentTime) {
        LocalDate date = appointmentTime.toLocalDate();
        int hour = appointmentTime.getHour();
        LocalDateTime slotStart, slotEnd;

        if (hour >= 9 && hour < 11) {
            slotStart = date.atTime(9, 0);
            slotEnd = date.atTime(10, 59, 59);
        } else if (hour >= 14 && hour < 16) {
            slotStart = date.atTime(14, 0);
            slotEnd = date.atTime(15, 59, 59);
        } else if (hour >= 16 && hour < 18) {
            slotStart = date.atTime(16, 0);
            slotEnd = date.atTime(17, 59, 59);
        } else if (hour >= 18 && hour < 20) {
            slotStart = date.atTime(18, 30);
            slotEnd = date.atTime(19, 59, 59);
        } else {
            throw new RuntimeException("無效的預約時段");
        }

        List<Appointment> existing = appointmentdao.findActiveBetween(slotStart, slotEnd);
        if (!existing.isEmpty()) {
            throw new RuntimeException("該時段已被預約，請選擇其他時段");
        }
    }

    private AppointmentRes convertToRes(Appointment a) {
        AppointmentRes res = new AppointmentRes();
        res.setAppointmentId(a.getAppointmentId());
        res.setUserId(a.getUser().getUserId());
        res.setUserName(a.getUser().getName());
        res.setAppointmentTime(a.getAppointmentTime());
        res.setStatus(a.getStatus());
        res.setProductName(a.getProduct().getTitle());
        res.setHealthNotes(a.getHealthNotes());

        if (a.getOilId() != null) {
            res.setOilId(a.getOilId());
            essentialOildao.findById(a.getOilId()).ifPresent(oil -> res.setOilName(oil.getName()));
        }
        return res;
    }

    public boolean isHoliday(LocalDate date) {
        if (date.getDayOfWeek() == DayOfWeek.THURSDAY) {
            return true;
        }
        return holidaydao.existsByHolidayDate(date);
    }
}
