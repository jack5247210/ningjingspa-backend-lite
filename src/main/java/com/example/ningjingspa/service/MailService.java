package com.example.ningjingspa.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    @Autowired
    private JavaMailSender mailSender;

    public void sendResetPasswordEmail(String to, String resetLink) throws MessagingException {
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

        helper.setTo(to);
        helper.setSubject("寧境芳療 - 重設密碼通知");

        String content = "<div style='font-family: sans-serif; max-width: 480px; margin: auto;'>"
                + "<h2 style='color: #5D3A2E;'>寧境芳療 · 密碼重置</h2>"
                + "<p>請點擊下方按鈕重設您的密碼（30 分鐘內有效）：</p>"
                + "<a href='" + resetLink + "' style='display: inline-block; padding: 12px 24px; background-color: #5D3A2E; color: white; text-decoration: none; border-radius: 30px;'>重設密碼</a>"
                + "<p style='margin-top: 24px; color: #888;'>若您未要求此郵件，請忽略。</p>"
                + "</div>";

        helper.setText(content, true);
        mailSender.send(message);
    }

    public void sendAppointmentNotification(String to, String subject, String heading, String detailsHtml) {
        if (to == null || to.isBlank()) {
            return;
        }
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setTo(to);
            helper.setSubject(subject);

            String content = "<div style='font-family: \"Noto Sans TC\", sans-serif; max-width: 520px; margin: auto; color: #3E2A1E; line-height: 1.8;'>"
                    + "<h2 style='color: #5D3A2E; border-bottom: 1px solid #E8DACB; padding-bottom: 12px;'>" + heading + "</h2>"
                    + detailsHtml
                    + "<p style='margin-top: 20px; padding: 12px 16px; background: #FEF8F0; border-radius: 8px; font-size: 13px; color: #6E5A4E;'>"
                    + "提醒：如需取消或改期，請於預約時段前 <strong>24 小時以前</strong> 透過會員中心或官方 LINE (@544djezl) 聯繫。<br>"
                    + "工作室地址：高雄市新興區五福一街 2 號 2 樓"
                    + "</p>"
                    + "<p style='font-size: 12px; color: #9C8576;'>寧境｜愛與療癒心空間</p>"
                    + "</div>";

            helper.setText(content, true);
            mailSender.send(message);
        } catch (Exception e) {
            log.warn("Appointment email notification failed: {}", e.getMessage());
        }
    }
}
