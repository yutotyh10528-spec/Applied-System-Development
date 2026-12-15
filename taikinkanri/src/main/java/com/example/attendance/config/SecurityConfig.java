package com.example.attendance.config;

import com.example.attendance.security.AppAccessDeniedHandler;
import com.example.attendance.security.AppAuthenticationEntryPoint;
import com.example.attendance.security.AppSessionExpiredStrategy;
import com.example.attendance.security.LoginFailureHandler;
import com.example.attendance.security.LoginSuccessHandler;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HeaderWriterLogoutHandler;
import org.springframework.security.web.header.writers.ClearSiteDataHeaderWriter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.session.HttpSessionEventPublisher;

/**
 * 認証・認可・セッション・CSRF・セキュリティヘッダー（詳細設計 8. S-02〜S-14）。
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /** S-08: スクリプト・スタイルは自サイトのファイルだけ（インラインは使わない）。 */
    static final String CONTENT_SECURITY_POLICY = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self'",
            "img-src 'self'",
            "media-src 'self'",
            "connect-src 'self'",
            "font-src 'self'",
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self'",
            "frame-ancestors 'none'");

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   LoginSuccessHandler loginSuccessHandler,
                                                   LoginFailureHandler loginFailureHandler,
                                                   AppAuthenticationEntryPoint authenticationEntryPoint,
                                                   AppAccessDeniedHandler accessDeniedHandler,
                                                   AppSessionExpiredStrategy sessionExpiredStrategy,
                                                   SessionRegistry sessionRegistry) throws Exception {
        http
                // S-05: 公開はログイン・パスワード忘れ（案内）・静的資源だけ。管理者機能は ROLE_ADMIN のみ
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.FORWARD).permitAll()
                        .requestMatchers("/login", "/password-reset", "/error",
                                "/css/**", "/js/**", "/audio/**", "/img/**", "/favicon.ico",
                                "/actuator/health").permitAll()
                        .requestMatchers("/admin/**", "/api/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                // S-02: フォームログイン
                .formLogin(form -> form
                        .loginPage("/login")
                        .loginProcessingUrl("/login")
                        .usernameParameter("username")
                        .passwordParameter("password")
                        .successHandler(loginSuccessHandler)
                        .failureHandler(loginFailureHandler)
                        .permitAll())
                // API-03: ログアウトしセッションを破棄する
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("JSESSIONID")
                        .addLogoutHandler(new HeaderWriterLogoutHandler(
                                new ClearSiteDataHeaderWriter(ClearSiteDataHeaderWriter.Directive.CACHE))))
                // S-04・S-14: ログイン時にセッションIDを再発行。管理者の操作でセッションを失効できるよう登録する
                .sessionManagement(session -> session
                        .sessionFixation(fixation -> fixation.changeSessionId())
                        .maximumSessions(-1)
                        .sessionRegistry(sessionRegistry)
                        .expiredSessionStrategy(sessionExpiredStrategy))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                // S-07: 状態変更（POST/PUT）は CSRF トークンを検証（AJAX は X-CSRF-TOKEN ヘッダー）
                .csrf(Customizer.withDefaults())
                // S-08・S-13: セキュリティヘッダー
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.SAME_ORIGIN))
                        .frameOptions(frame -> frame.deny()));
        return http.build();
    }

    /** S-01: BCrypt（強度10）。 */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }

    @Bean
    public SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    /** セッションの破棄を SessionRegistry に知らせる。 */
    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }
}
