package com.example.ningjingspa.controller;

import com.example.ningjingspa.dao.AppointmentDao;
import com.example.ningjingspa.dao.UserDao;
import com.example.ningjingspa.entity.Appointment;
import com.example.ningjingspa.entity.User;
import com.example.ningjingspa.security.LineBindCodeStore;
import com.example.ningjingspa.service.LineMessagingService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linecorp.bot.webhook.model.CallbackRequest;
import com.linecorp.bot.webhook.model.Event;
import com.linecorp.bot.webhook.model.FollowEvent;
import com.linecorp.bot.webhook.model.MessageEvent;
import com.linecorp.bot.webhook.model.TextMessageContent;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;

@RestController
@RequestMapping("/webhook")
public class LineWebhookController {

    private static final Logger log = LoggerFactory.getLogger(LineWebhookController.class);

    @Value("${line.bot.channel-secret}")
    private String channelSecret;

    @Autowired
    private UserDao userDao;

    @Autowired
    private LineMessagingService lineMessagingService;

    @Autowired
    private AppointmentDao appointmentDao;

    @Autowired
    private LineBindCodeStore lineBindCodeStore;

    private final ObjectMapper objectMapper;

    public LineWebhookController(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @PostMapping
    public ResponseEntity<String> handleCallback(
            @RequestBody String rawBody,
            HttpServletRequest request) {

        String signature = request.getHeader("x-line-signature");
        if (signature == null || !isValidSignature(rawBody, signature)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Invalid signature");
        }

        try {
            CallbackRequest callbackRequest = objectMapper.readValue(rawBody, CallbackRequest.class);

            for (Event event : callbackRequest.events()) {
                if (event instanceof MessageEvent messageEvent) {
                    if (messageEvent.message() instanceof TextMessageContent textContent) {
                        String lineUserId = messageEvent.source().userId();
                        String text = textContent.text().trim();

                        // Require 6-digit one-time binding code generated from authenticated member page
                        if (text.matches("^\\d{6}$")) {
                            Integer userId = lineBindCodeStore.consumeCode(text);
                            if (userId != null) {
                                User user = userDao.findById(userId).orElse(null);
                                if (user != null) {
                                    user.setLineUserId(lineUserId);
                                    userDao.save(user);
                                    lineMessagingService.pushMessage(lineUserId, "✅ 綁定成功！您將會在預約前一天收到 LINE 提醒。");
                                    sendFutureAppointmentReminders(user, lineUserId);
                                } else {
                                    lineMessagingService.pushMessage(lineUserId, "❌ 驗證碼無效或已過期，請至會員中心重新取得 6 碼綁定驗證碼。");
                                }
                            } else {
                                lineMessagingService.pushMessage(lineUserId, "❌ 驗證碼無效或已過期，請至會員中心重新取得 6 碼綁定驗證碼。");
                            }
                        } else if (text.contains("@")) {
                            lineMessagingService.pushMessage(lineUserId,
                                "🔒 為保障您的帳號與個資安全，已升級為一次性驗證碼綁定。\n" +
                                "請登入寧境芳療「會員中心」點擊「產生 6 碼 LINE 綁定驗證碼」，再將 6 位數字傳送至此對話框即可完成綁定。");
                        }
                    }
                } else if (event instanceof FollowEvent followEvent) {
                    String lineUserId = followEvent.source().userId();
                    lineMessagingService.pushMessage(lineUserId,
                        "🌸 歡迎關注寧境芳療！\n" +
                        "如需開啟預約提醒，請登入網站「會員中心」取得 6 位數綁定驗證碼，\n" +
                        "並直接於此對話框傳送該 6 碼數字即可完成綁定。");
                }
            }
        } catch (Exception e) {
            log.error("Failed to process LINE webhook", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Parse error");
        }

        return ResponseEntity.ok("OK");
    }

    private void sendFutureAppointmentReminders(User user, String lineUserId) {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        LocalDateTime start = tomorrow.atStartOfDay();
        LocalDateTime end = tomorrow.plusDays(3).atStartOfDay();

        List<Appointment> confirmedAppointments = appointmentDao
                .findByUserUserIdAndStatusWithProduct(user.getUserId(), "confirmed");

        for (Appointment apt : confirmedAppointments) {
            if (apt.getAppointmentTime().isAfter(start) && apt.getAppointmentTime().isBefore(end)) {
                String reminder = String.format(
                    "【寧境 · 預約提醒】\n" +
                    "%s 您好，\n" +
                    "您已預約的「%s」療程將於 %s 進行，\n" +
                    "請準時抵達工作室，期待為您服務。",
                    user.getName(),
                    apt.getProduct().getTitle(),
                    apt.getAppointmentTime().toLocalDate() + " " + apt.getAppointmentTime().toLocalTime()
                );
                lineMessagingService.pushMessage(lineUserId, reminder);
            }
        }
    }

    private boolean isValidSignature(String body, String signature) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec keySpec = new SecretKeySpec(channelSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            mac.init(keySpec);
            byte[] hash = mac.doFinal(body.getBytes(StandardCharsets.UTF_8));
            byte[] expected = Base64.getEncoder().encode(hash);
            byte[] actual = signature.getBytes(StandardCharsets.UTF_8);
            return MessageDigest.isEqual(expected, actual);
        } catch (Exception e) {
            log.warn("LINE signature verification error", e);
            return false;
        }
    }
}
