package com.campusbook.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Two separate configurations: the API (HTTP Basic, no session) and the web pages (form, session).
 * The role rules are also on the services (@PreAuthorize), so the pages share them.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /** No account is needed for these addresses. */
    private static final String[] PUBLIC_FILES = {"/actuator/health", "/css/**", "/js/**", "/icon.svg"};

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * CSRF is disabled only here: the API ignores the session cookie, so another site cannot
     * reuse the login of the browser.
     */
    @Bean
    @Order(1)
    SecurityFilterChain apiSecurity(HttpSecurity http) throws Exception {
        AuthenticationEntryPoint unauthorized = (request, response, ex) -> {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"CampusBook\"");
            writeProblem(response, HttpStatus.UNAUTHORIZED, "Un email et un mot de passe valides sont obligatoires.");
        };
        AccessDeniedHandler forbidden = (request, response, ex) ->
                writeProblem(response, HttpStatus.FORBIDDEN, "Votre rôle ne permet pas cette action.");

        return http
                .securityMatcher("/api/**")
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.GET, "/api/rooms/**", "/api/equipments/**").authenticated()
                        .requestMatchers("/api/rooms/**", "/api/equipments/**", "/api/users/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/bookings").authenticated()
                        .requestMatchers("/api/bookings", "/api/bookings/*/approve", "/api/bookings/*/reject")
                                .hasRole("ADMIN")
                        // Cancelling depends on the owner, so BookingService decides.
                        .anyRequest().authenticated())
                .httpBasic(basic -> basic.authenticationEntryPoint(unauthorized))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.disable())
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain webSecurity(HttpSecurity http, DatabaseUserDetailsService accounts) throws Exception {
        return http
                .authorizeHttpRequests(requests -> requests
                        // Internal forward to /error: without this, an API error becomes a redirect to /login.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(PUBLIC_FILES).permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .formLogin(form -> form.loginPage("/login").permitAll())
                .logout(logout -> logout.permitAll())
                // Before the anonymous filter, so a refused session becomes a visitor like any other.
                .addFilterBefore(new SessionAccountFilter(accounts, publicFiles()), AnonymousAuthenticationFilter.class)
                // Only our own files: the browser refuses any script or style coming from elsewhere.
                .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(
                        "default-src 'self'; form-action 'self'; base-uri 'self'; frame-ancestors 'none'")))
                .build();
    }

    private static RequestMatcher publicFiles() {
        PathPatternRequestMatcher.Builder paths = PathPatternRequestMatcher.withDefaults();
        return new OrRequestMatcher(Arrays.stream(PUBLIC_FILES)
                .<RequestMatcher>map(paths::matcher)
                .toList());
    }

    /** Same format as GlobalExceptionHandler. The details are constants, so no JSON escaping is needed. */
    private static void writeProblem(HttpServletResponse response, HttpStatus status, String detail)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        // Without this, the servlet container writes ISO-8859-1 and breaks the accents.
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"title\":\"%s\",\"status\":%d,\"detail\":\"%s\"}"
                .formatted(status.getReasonPhrase(), status.value(), detail));
    }
}
