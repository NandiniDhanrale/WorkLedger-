package com.workledger.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final RoleBasedAuthenticationSuccessHandler successHandler;
    private final ApiSecurityHandlers apiSecurityHandlers;

    public SecurityConfig(RoleBasedAuthenticationSuccessHandler successHandler,
                          ApiSecurityHandlers apiSecurityHandlers) {
        this.successHandler = successHandler;
        this.apiSecurityHandlers = apiSecurityHandlers;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf
                // Cookie repository lets API clients (Postman, curl) read the XSRF-TOKEN cookie;
                // CsrfTokenRequestAttributeHandler validates the raw token value sent back as a header/param.
                .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/login", "/error", "/access-denied",
                        "/css/**", "/js/**", "/images/**", "/favicon.ico").permitAll()
                .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
                .requestMatchers("/actuator/health").permitAll()
                // Admin-only areas
                .requestMatchers("/admin/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/employees/me").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/employees").hasRole("ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/employees").hasRole("ADMIN")
                .requestMatchers(HttpMethod.PATCH, "/api/employees/**").hasRole("ADMIN")
                .requestMatchers("/api/reports/**").hasRole("ADMIN")
                .requestMatchers("/api/audit-logs/**").hasRole("ADMIN")
                // Manager areas
                .requestMatchers("/manager/**").hasRole("MANAGER")
                .requestMatchers("/api/attendance/team").hasRole("MANAGER")
                .requestMatchers("/api/timesheets/pending").hasRole("MANAGER")
                .requestMatchers(HttpMethod.POST, "/api/timesheets/*/approve").hasRole("MANAGER")
                .requestMatchers(HttpMethod.POST, "/api/timesheets/*/reject").hasRole("MANAGER")
                .requestMatchers("/api/leaves/pending").hasRole("MANAGER")
                .requestMatchers(HttpMethod.POST, "/api/leaves/*/approve").hasRole("MANAGER")
                .requestMatchers(HttpMethod.POST, "/api/leaves/*/reject").hasRole("MANAGER")
                .anyRequest().authenticated()
            )
            .formLogin(form -> form
                .loginPage("/login")
                .loginProcessingUrl("/login")
                .successHandler(successHandler)
                .failureUrl("/login?error")
                .permitAll()
            )
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/login?logout")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID")
            )
            .sessionManagement(session -> session
                .sessionFixation().changeSessionId()
            )
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint(apiSecurityHandlers.authenticationEntryPoint())
                .accessDeniedHandler(apiSecurityHandlers.accessDeniedHandler())
            );
        return http.build();
    }
}
