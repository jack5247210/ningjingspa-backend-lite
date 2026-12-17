package com.example.ningjingspa.service;

import com.example.ningjingspa.dao.AppointmentDao;
import com.example.ningjingspa.entity.Appointment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class ReminderService {

    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);

    @Autowired
    private AppointmentDao appointmentDao;

    @Autowired
    private LineMessagingService lineMessagingService;

    /**
     * 每天早上 10:00 執行：查詢未來 3 天內已確認預約並發送 LINE 提醒
     */
    @Scheduled(cron = "0 0 10 * * ?")
    public void sendAppointmentReminders() {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        LocalDateTime start = tomorrow.atStartOfDay();
        LocalDateTime end = tomorrow.plusDays(3).atStartOfDay();

        List<Appointment> confirmedAppointments = appointmentDao.findByStatusAndAppointmentTimeBetween(
                "confirmed", start, end);
        log.info("Scheduled reminder task found {} confirmed appointments between {} and {}",
                confirmedAppointments.size(), tomorrow, tomorrow.plusDays(2));

        for (Appointment apt : confirmedAppointments) {
            String lineUserId = apt.getUser().getLineUserId();
            if (lineUserId != null && !lineUserId.isEmpty()) {
                try {
                    String message = buildReminderMessage(apt);
                    lineMessagingService.pushMessage(lineUserId, message);
                } catch (Exception e) {
                    log.warn("Failed to push LINE reminder for appointmentId={}: {}", apt.getAppointmentId(), e.getMessage());
                }
            }
        }
    }

    private String buildReminderMessage(Appointment apt) {
        return String.format(
            "【寧境 · 預約提醒】\n" +
            "%s 您好，\n" +
            "您預約的「%s」療程將於 %s 進行，\n" +
            "請準時抵達工作室，期待為您服務。\n" +
            "若有任何問題，請透過官方 LINE 洽詢。",
            apt.getUser().getName(),
            apt.getProduct().getTitle(),
            apt.getAppointmentTime().toLocalDate() + " " + apt.getAppointmentTime().toLocalTime()
        );
    }
}
