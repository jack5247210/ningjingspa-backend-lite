package com.example.ningjingspa.controller;

import com.example.ningjingspa.constants.ReplyMessage;
import com.example.ningjingspa.dao.UserDao;
import com.example.ningjingspa.entity.User;
import com.example.ningjingspa.req.LoginReq;
import com.example.ningjingspa.req.RegisterReq;
import com.example.ningjingspa.res.BasicRes;
import com.example.ningjingspa.res.LoginRes;
import com.example.ningjingspa.security.AuthTokenExchangeStore;
import com.example.ningjingspa.security.LineBindCodeStore;
import com.example.ningjingspa.service.UserService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class UserController {

    private static final Logger log = LoggerFactory.getLogger(UserController.class);

    @Autowired
    private UserService userservice;

    @Autowired
    private UserDao userDao;

    @Autowired
    private BCryptPasswordEncoder passwordEncoder;

    @Autowired
    private AuthTokenExchangeStore authTokenExchangeStore;

    @Autowired
    private LineBindCodeStore lineBindCodeStore;

    @Value("${jwt.secret}")
    private String jwtSecret;

    private final String SESSION_USER_EMAIL = "user_email";

    @PostMapping("/register")
    public BasicRes register(@RequestBody RegisterReq req) {
        try {
            return userservice.register(req);
        } catch (IllegalArgumentException e) {
            return new BasicRes(400, e.getMessage());
        } catch (Exception e) {
            log.error("Registration failed", e);
            return new BasicRes(500, "註冊處理失敗，請稍後再試");
        }
    }

    @PostMapping("/login")
    public LoginRes login(@RequestBody LoginReq req, HttpSession session) {
        LoginRes res = userservice.login(req);
        if (res.getCode() == ReplyMessage.SUCCESS.getCode()) {
            String normalizedEmail = req.getEmail().trim().toLowerCase();
            String jwtToken = generateJwtToken(normalizedEmail);
            res.setToken(jwtToken);
            session.setAttribute(SESSION_USER_EMAIL, normalizedEmail);
        }
        return res;
    }

    // OAuth2 一次性授權碼換取 JWT（避免 JWT 出現在瀏覽器 URL Query String）
    @PostMapping("/oauth2/exchange")
    public ResponseEntity<Map<String, Object>> exchangeOAuth2Code(@RequestBody Map<String, String> body) {
        String code = body.get("code");
        AuthTokenExchangeStore.Entry entry = authTokenExchangeStore.consumeCode(code);
        if (entry == null) {
            return ResponseEntity.status(401).body(Map.of("message", "登入授權已失效，請重新登入"));
        }
        Map<String, Object> result = new HashMap<>();
        result.put("token", entry.jwtToken());
        result.put("userId", entry.userId());
        result.put("email", entry.email());
        result.put("userName", entry.userName());
        result.put("isAdmin", entry.isAdmin());
        return ResponseEntity.ok(result);
    }

    private String generateJwtToken(String email) {
        User user = userDao.getByEmail(email);
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .setSubject(email)
                .claim("userId", user.getUserId())
                .claim("isAdmin", Boolean.TRUE.equals(user.getIsAdmin()))
                .claim("userName", user.getName())
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 86400000L))
                .signWith(key)
                .compact();
    }

    @GetMapping("/logout")
    public BasicRes logout(HttpSession session) {
        session.invalidate();
        return new BasicRes(ReplyMessage.SUCCESS.getCode(), ReplyMessage.SUCCESS.getMessage());
    }

    // 檢查 LINE 綁定狀態（僅回傳是否已綁定，不暴露敏感 lineUserId 明文）
    @GetMapping("/line-status")
    public ResponseEntity<Map<String, Object>> getLineStatus(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User user)) {
            return ResponseEntity.status(401).body(Map.of("message", "請先登入"));
        }
        boolean bound = user.getLineUserId() != null && !user.getLineUserId().isEmpty();
        Map<String, Object> body = new HashMap<>();
        body.put("bound", bound);
        body.put("lineUserId", bound ? "BOUND" : null);
        return ResponseEntity.ok(body);
    }

    // 產生 6 碼一次性 LINE 綁定驗證碼（5 分鐘內有效）
    @PostMapping("/line-bind-code")
    public ResponseEntity<Map<String, Object>> generateLineBindCode(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User user)) {
            return ResponseEntity.status(401).body(Map.of("message", "請先登入"));
        }
        String code = lineBindCodeStore.generateCode(user.getUserId());
        return ResponseEntity.ok(Map.of("code", code, "expiresInSeconds", 300));
    }

    // 解綁 LINE
    @PostMapping("/unbind-line")
    public ResponseEntity<Map<String, String>> unbindLine(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User user)) {
            return ResponseEntity.status(401).body(Map.of("message", "請先登入"));
        }
        user.setLineUserId(null);
        userDao.save(user);
        return ResponseEntity.ok(Map.of("message", "已取消綁定"));
    }

    @PostMapping("/change-password")
    public ResponseEntity<BasicRes> changePassword(@RequestBody Map<String, String> req, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User user)) {
            return ResponseEntity.status(401).body(new BasicRes(401, "請先登入"));
        }
        String oldPassword = req.get("oldPassword");
        String newPassword = req.get("newPassword");
        if (oldPassword == null || !userservice.isStrongPassword(newPassword)) {
            return ResponseEntity.badRequest().body(new BasicRes(400, "新密碼長度至少需 8 碼，並包含英文字母與數字"));
        }
        if (!passwordEncoder.matches(oldPassword, user.getPassword())) {
            return ResponseEntity.badRequest().body(new BasicRes(400, "舊密碼錯誤"));
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        userDao.save(user);
        return ResponseEntity.ok(new BasicRes(200, "密碼修改成功"));
    }

    // 忘記密碼 - 發送重設連結
    @PostMapping("/forgot-password")
    public ResponseEntity<BasicRes> forgotPassword(@RequestBody Map<String, String> body) {
        String email = body.get("email");
        if (email == null || email.isBlank()) {
            return ResponseEntity.badRequest().body(new BasicRes(400, "請輸入信箱"));
        }
        BasicRes res = userservice.forgotPassword(email);
        return ResponseEntity.status(res.getCode()).body(res);
    }

    // 重設密碼
    @PostMapping("/reset-password")
    public ResponseEntity<BasicRes> resetPassword(@RequestBody Map<String, String> body) {
        String token = body.get("token");
        String newPassword = body.get("newPassword");
        if (token == null || token.isBlank() || newPassword == null || newPassword.isBlank()) {
            return ResponseEntity.badRequest().body(new BasicRes(400, "參數錯誤"));
        }
        BasicRes res = userservice.resetPassword(token, newPassword);
        return ResponseEntity.status(res.getCode()).body(res);
    }
}
