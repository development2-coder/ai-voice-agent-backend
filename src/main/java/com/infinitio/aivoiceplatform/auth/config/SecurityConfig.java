package com.infinitio.aivoiceplatform.auth.config;

import com.infinitio.aivoiceplatform.auth.jwt.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.beans.factory.annotation.Value;
import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.List;

/**
 * Security Configuration.
 *
 * Configures JWT-based stateless authentication.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    private final PasswordEncoder passwordEncoder;

    @Value("${cors.allowed-origins}")
    private String allowedOrigins;

    @Value("${cors.allowed-methods}")
    private String allowedMethods;

    @Value("${cors.allowed-headers}")
    private String allowedHeaders;

    @Value("${cors.exposed-headers}")
    private String exposedHeaders;

    @Value("${cors.allow-credentials:true}")
    private boolean allowCredentials;

    @Value("${cors.max-age:3600}")
    private long maxAge;


    // =========================================================
    // SECURITY FILTER CHAIN
    // =========================================================

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http) throws Exception {

        log.info("Configuring Spring Security.");

        http

                // =================================================
                // CSRF
                // =================================================

                .csrf(csrf ->
                        csrf.disable()
                )

                // =================================================
                // CORS
                // =================================================

                .cors(cors ->
                        cors.configurationSource(
                                corsConfigurationSource()
                        )
                )

                // =================================================
                // STATELESS SESSION
                // =================================================

                .sessionManagement(session ->
                        session.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                // =================================================
                // EXCEPTION HANDLING
                // =================================================

                .exceptionHandling(exception -> exception

                        .authenticationEntryPoint(
                                authenticationEntryPoint()
                        )

                        .accessDeniedHandler(
                                accessDeniedHandler()
                        )
                )

                // =================================================
                // AUTHORIZATION
                // =================================================

                .authorizeHttpRequests(auth -> auth

                        // -------------------------------------------------
                        // PUBLIC AUTH APIs
                        // -------------------------------------------------

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/auth/login",
                                "/api/v1/auth/refresh",
                                "/api/v1/auth/forgot-password",
                                "/api/v1/auth/reset-password"
                        ).permitAll()

                        // -------------------------------------------------
                        // VOICE GATEWAY WEBSOCKET
                        // -------------------------------------------------

                                .requestMatchers(
                                "/voice-gateway/ws",
                                        "/voice-gateway/ws/**"
                                ).permitAll()

                        // -------------------------------------------------
                        // FIRST USER CREATION
                        // -------------------------------------------------

                        /*
                         * This endpoint must remain public because
                         * the database initially contains no user.
                         *
                         * UserServiceImpl is responsible for ensuring:
                         *
                         * 1. First user is SUPER_ADMIN.
                         * 2. Only one initial SUPER_ADMIN can exist.
                         * 3. Subsequent users require authentication.
                         */

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/users"
                        ).permitAll()

                        // -------------------------------------------------
                        // SWAGGER
                        // -------------------------------------------------

                        .requestMatchers(
                                "/api-docs/**",
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html"
                        ).permitAll()

                                // -------------------------------------------------
                                // ACTUATOR MONITORING
                                // -------------------------------------------------

                                .requestMatchers(
                                        "/actuator/health",
                                        "/actuator/info",
                                        "/actuator/prometheus"
                                ).permitAll()

                        // -------------------------------------------------
                        // TTS AUDIO
                        // -------------------------------------------------

                        /*
                         * Generated TTS audio files are stored by the
                         * backend and exposed through /tts-audio/**.
                         *
                         * The returned audioUrl can therefore be opened
                         * directly by the browser/frontend without sending
                         * a JWT Authorization header.
                         */

                        .requestMatchers(
                                HttpMethod.GET,
                                "/tts-audio/**"
                        ).permitAll()

                        // =================================================
                        // EXOTEL WEBHOOKS
                        // =================================================

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/telephony/webhooks/**"
                        ).permitAll()

                        // =================================================
                        // EXOTEL REALTIME WEBSOCKET
                        // =================================================

                        .requestMatchers(
                                "/ws/telephony/exotel/**"
                        ).permitAll()

                        // Existing CORS preflight
                        .requestMatchers(
                                HttpMethod.OPTIONS,
                                "/**"
                        ).permitAll()

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/telephony/exotel/transfer-check",
                                "/api/v1/telephony/exotel/transfer",
                                "/api/v1/telephony/exotel/transfer-announcement"
                        ).permitAll()

                        // -------------------------------------------------
                        // EVERYTHING ELSE
                        // -------------------------------------------------

                        .anyRequest()
                        .authenticated()
                )

                // =================================================
                // JWT FILTER
                // =================================================

                .addFilterBefore(
                        jwtAuthenticationFilter,
                        UsernamePasswordAuthenticationFilter.class
                );

        log.info(
                "Spring Security configured successfully."
        );

        return http.build();
    }


    // =========================================================
    // CORS
    // =========================================================

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOrigins(parseCorsValues(allowedOrigins));

        configuration.setAllowedMethods(parseCorsValues(allowedMethods));

        configuration.setAllowedHeaders(parseCorsValues(allowedHeaders));

        configuration.setExposedHeaders(parseCorsValues(exposedHeaders));

        configuration.setAllowCredentials(allowCredentials);

        configuration.setMaxAge(maxAge);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", configuration);

        log.info("CORS configuration loaded successfully.");
        log.info("Allowed Origins: {}", configuration.getAllowedOrigins());

        return source;
    }

    private List<String> parseCorsValues(String values) {

        return Arrays.stream(values.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .collect(Collectors.toList());
    }


    // =========================================================
    // 401
    // =========================================================

    @Bean
    public AuthenticationEntryPoint authenticationEntryPoint() {

        return (request, response, exception) -> {

            log.warn(
                    "Unauthorized request. method={}, uri={}",
                    request.getMethod(),
                    request.getRequestURI()
            );

            response.setStatus(401);
            response.setContentType("application/json");

            response.getWriter().write(
                    """
                    {
                      "status": 401,
                      "error": "Unauthorized",
                      "message": "Authentication is required."
                    }
                    """
            );
        };
    }


    // =========================================================
    // 403
    // =========================================================

    @Bean
    public AccessDeniedHandler accessDeniedHandler() {

        return (request, response, exception) -> {

            log.warn(
                    "Access denied. method={}, uri={}",
                    request.getMethod(),
                    request.getRequestURI()
            );

            response.setStatus(403);
            response.setContentType("application/json");

            response.getWriter().write(
                    """
                    {
                      "status": 403,
                      "error": "Forbidden",
                      "message": "You do not have permission to access this resource."
                    }
                    """
            );
        };
    }
}