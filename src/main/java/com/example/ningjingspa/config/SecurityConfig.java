package com.example.ningjingspa.config;

import com.example.ningjingspa.dao.UserDao;
import com.example.ningjingspa.entity.User;
import com.example.ningjingspa.security.AuthTokenExchangeStore;
import com.example.ningjingspa.security.JwtAuthenticationFilter;
import com.example.ningjingspa.security.RateLimitFilter;
import com.example.ningjingspa.service.CustomOAuth2UserService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Autowired
    private CustomOAuth2UserService customOAuth2UserService;

    @Autowired
    private UserDao userDao;

    @Autowired
    private JwtAuthenticationFilter jwtAuthFilter;

    @Autowired
    private RateLimitFilter rateLimitFilter;

    @Autowired
    private AuthTokenExchangeStore authTokenExchangeStore;

    @Value("${jwt.secret}")
    private String jwtSecret;

    @Value("${app.frontend-url:https://ningjing-spa-1ys6-a2b4m4fx5-wei-95e9.vercel.app}")
    private String frontendUrl;

    @Value("${app.cors.allowed-origins:http://localhost:4200,http://localhost:5500,http://127.0.0.1:5500,https://*.vercel.app,https://*.netlify.app,https://ningjing-spa-1ys6-a2b4m4fx5-wei-95e9.vercel.app}")
    private String allowedOriginsRaw;

    @Bean
    public BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(csrf -> csrf.disable())
            .headers(headers -> headers
                .contentTypeOptions(opt -> {})
                .frameOptions(frame -> frame.deny())
                .referrerPolicy(ref -> ref.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
            )
            .authorizeHttpRequests(auth -> auth
                // 1. OAuth2 authentication endpoints
                .requestMatchers(
                    "/oauth2/**",
                    "/login/oauth2/**"
                ).permitAll()

                // 2. Public authentication endpoints (explicitly excluding authenticated actions)
                .requestMatchers(HttpMethod.POST,
                    "/api/auth/login",
                    "/api/auth/register",
                    "/api/auth/forgot-password",
                    "/api/auth/reset-password",
                    "/api/auth/oauth2/exchange"
                ).permitAll()
                .requestMatchers(HttpMethod.GET, "/api/auth/logout").permitAll()

                // 3. Public read-only catalog, articles, comments, holidays, availability & uploads
                .requestMatchers(HttpMethod.GET,
                    "/api/articles",
                    "/api/articles/*",
                    "/api/articles/latest",
                    "/api/articles/categories",
                    "/api/comments/article/*",
                    "/api/products",
                    "/api/products/*",
                    "/api/oil-shop/categories",
                    "/api/oil-shop/oils",
                    "/api/oil-shop/oils/*",
                    "/api/holidays",
                    "/api/appointments/holidays",
                    "/api/appointments/availability",
                    "/api/appointments/slots",
                    "/uploads/**"
                ).permitAll()

                // 4. LINE webhook (verified via HMAC signature in controller) & Spring error endpoint
                .requestMatchers("/webhook", "/error").permitAll()

                // 5. Admin-only APIs
                .requestMatchers(
                    "/api/admin/**",
                    "/api/appointments/admin/**",
                    "/api/holidays/admin/**"
                ).hasAuthority("ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/products", "/api/products/**", "/api/articles", "/api/articles/**").hasAuthority("ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/products/**", "/api/articles/**").hasAuthority("ADMIN")
                .requestMatchers(HttpMethod.DELETE, "/api/products/**", "/api/articles/**").hasAuthority("ADMIN")

                // 6. All other endpoints require authentication (appointments, orders, comments, account settings)
                .anyRequest().authenticated()
            )
            .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((request, response, authException) -> {
                    response.setContentType("application/json;charset=UTF-8");
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.getWriter().write("{\"code\":401,\"message\":\"未登入或權限不足\"}");
                })
                .accessDeniedHandler((request, response, accessDeniedException) -> {
                    response.setContentType("application/json;charset=UTF-8");
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.getWriter().write("{\"code\":403,\"message\":\"沒有權限執行此操作\"}");
                })
            )
            .oauth2Login(oauth2 -> oauth2
                .userInfoEndpoint(userInfo -> userInfo.userService(customOAuth2UserService))
                .successHandler((request, response, authentication) -> {
                    String email = null;
                    Object principal = authentication.getPrincipal();
                    if (principal instanceof OAuth2User oauth2User) {
                        email = (String) oauth2User.getAttributes().get("email");
                    }
                    if (email == null) {
                        email = authentication.getName();
                    }

                    User user = userDao.getByEmail(email);
                    if (user == null) {
                        log.warn("OAuth2 login succeeded but user record not found");
                        response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "使用者不存在");
                        return;
                    }

                    Integer userId = user.getUserId();
                    boolean isAdmin = Boolean.TRUE.equals(user.getIsAdmin());
                    String userName = user.getName();

                    SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
                    String jwtToken = Jwts.builder()
                            .setSubject(email)
                            .claim("userId", userId)
                            .claim("isAdmin", isAdmin)
                            .claim("userName", userName)
                            .setIssuedAt(new Date())
                            .setExpiration(new Date(System.currentTimeMillis() + 86400000L))
                            .signWith(key)
                            .compact();

                    // Issue short-lived single-use code instead of exposing JWT in URL query string
                    String exchangeCode = authTokenExchangeStore.createCode(jwtToken, userId, email, userName, isAdmin);
                    String base = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
                    response.sendRedirect(base + "/login-success?code=" + exchangeCode);
                })
            );

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> originPatterns = Arrays.stream(allowedOriginsRaw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
        configuration.setAllowedOriginPatterns(originPatterns);
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(Arrays.asList("Authorization", "Content-Type", "X-Requested-With"));
        configuration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
