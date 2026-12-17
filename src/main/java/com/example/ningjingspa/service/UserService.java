package com.example.ningjingspa.service;

import com.example.ningjingspa.constants.ReplyMessage;
import com.example.ningjingspa.dao.UserDao;
import com.example.ningjingspa.entity.User;
import com.example.ningjingspa.req.LoginReq;
import com.example.ningjingspa.req.RegisterReq;
import com.example.ningjingspa.res.BasicRes;
import com.example.ningjingspa.res.LoginRes;
import jakarta.mail.MessagingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.regex.Pattern;

@Service
@Transactional
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$");
    private static final Pattern PASSWORD_LETTER = Pattern.compile("[A-Za-z]");
    private static final Pattern PASSWORD_DIGIT = Pattern.compile("\\d");

    @Autowired
    private BCryptPasswordEncoder encoder;

    @Autowired
    private UserDao userDao;

    @Autowired
    private MailService mailService;

    @Value("${app.frontend-url:https://ningjing-spa-1ys6-a2b4m4fx5-wei-95e9.vercel.app}")
    private String frontendUrl;

    public boolean isStrongPassword(String password) {
        if (password == null || password.length() < 8 || password.length() > 72) {
            return false;
        }
        return PASSWORD_LETTER.matcher(password).find() && PASSWORD_DIGIT.matcher(password).find();
    }

    public BasicRes register(RegisterReq req) {
        String rawEmail = req.getEmail();
        if (!StringUtils.hasText(rawEmail)) {
            return new BasicRes(ReplyMessage.PARAM_ERROR.getCode(), "請填寫電子郵件");
        }
        String normalizedEmail = rawEmail.trim().toLowerCase();
        if (!EMAIL_PATTERN.matcher(normalizedEmail).matches()) {
            return new BasicRes(ReplyMessage.PARAM_ERROR.getCode(), "電子郵件格式不正確");
        }

        if (!StringUtils.hasText(req.getName()) || req.getName().trim().length() > 50) {
            return new BasicRes(ReplyMessage.PARAM_ERROR.getCode(), "請填寫有效的暱稱（最多 50 字）");
        }

        if (!isStrongPassword(req.getPassword())) {
            return new BasicRes(ReplyMessage.PARAM_ERROR.getCode(), "密碼長度至少需 8 碼，並包含英文字母與數字");
        }

        if (req.getAge() < 0 || req.getAge() > 120) {
            return new BasicRes(ReplyMessage.PARAM_ERROR.getCode(), "請填寫合理的年齡");
        }

        if (!Boolean.TRUE.equals(req.getPrivacyConsent())) {
            return new BasicRes(ReplyMessage.PARAM_ERROR.getCode(), "請先閱讀並同意《隱私權政策（個資法第 8 條告知事項）》與《服務條款》");
        }

        if (userDao.getEmailCount(normalizedEmail) > 0) {
            return new BasicRes(ReplyMessage.EMAIL_DUPLICATED.getCode(), ReplyMessage.EMAIL_DUPLICATED.getMessage());
        }

        User user = new User();
        user.setName(req.getName().trim());
        user.setAge(req.getAge());
        user.setEmail(normalizedEmail);
        user.setPassword(encoder.encode(req.getPassword()));
        user.setIsAdmin(false);
        user.setPrivacyConsentAt(LocalDateTime.now());
        user.setConsentVersion(StringUtils.hasText(req.getConsentVersion()) ? req.getConsentVersion().trim() : "2026-04-v1");
        user.setMarketingConsent(Boolean.TRUE.equals(req.getMarketingConsent()));
        userDao.save(user);
        return new BasicRes(ReplyMessage.SUCCESS.getCode(), "註冊成功");
    }

    public LoginRes login(LoginReq req) {
        String rawEmail = req.getEmail();
        if (!StringUtils.hasText(rawEmail) || !StringUtils.hasText(req.getPassword())) {
            return new LoginRes(ReplyMessage.LOGIN_FAILED.getCode(), "請輸入帳號與密碼");
        }
        String normalizedEmail = rawEmail.trim().toLowerCase();

        // Unified error message prevents account enumeration
        User user = userDao.getByEmail(normalizedEmail);
        if (user == null || user.getPassword() == null || !encoder.matches(req.getPassword(), user.getPassword())) {
            return new LoginRes(ReplyMessage.LOGIN_FAILED.getCode(), "帳號或密碼錯誤");
        }

        return new LoginRes(ReplyMessage.SUCCESS.getCode(),
                ReplyMessage.SUCCESS.getMessage(),
                Boolean.TRUE.equals(user.getIsAdmin()),
                user.getEmail(),
                user.getName(),
                user.getUserId());
    }

    public BasicRes forgotPassword(String email) {
        String normalizedEmail = email.trim().toLowerCase();
        User user = userDao.getByEmail(normalizedEmail);
        // Always return the same generic success message to prevent email enumeration
        if (user == null) {
            return new BasicRes(200, "若此信箱已註冊，重設密碼連結已寄到您的信箱");
        }

        String token = java.util.UUID.randomUUID().toString();
        user.setResetToken(token);
        user.setResetTokenExpiry(LocalDateTime.now().plusMinutes(30));
        userDao.save(user);

        String base = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
        String resetLink = base + "/reset-password?token=" + token;
        try {
            mailService.sendResetPasswordEmail(user.getEmail(), resetLink);
        } catch (MessagingException e) {
            log.error("Failed to send reset password email", e);
            return new BasicRes(500, "郵件發送失敗，請稍後再試");
        }

        return new BasicRes(200, "若此信箱已註冊，重設密碼連結已寄到您的信箱");
    }

    public BasicRes resetPassword(String token, String newPassword) {
        User user = userDao.findByResetToken(token);
        if (user == null) {
            return new BasicRes(400, "無效的重設連結");
        }

        if (user.getResetTokenExpiry() == null || user.getResetTokenExpiry().isBefore(LocalDateTime.now())) {
            return new BasicRes(400, "重設連結已過期，請重新申請");
        }

        if (!isStrongPassword(newPassword)) {
            return new BasicRes(400, "密碼長度至少需 8 碼，並包含英文字母與數字");
        }

        user.setPassword(encoder.encode(newPassword));
        user.setResetToken(null);
        user.setResetTokenExpiry(null);
        userDao.save(user);

        return new BasicRes(200, "密碼重設成功，請使用新密碼登入");
    }
}
