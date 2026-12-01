package com.codice.sra.config;

import com.codice.sra.security.JwtAuthenticationFilter;
import com.codice.sra.security.RateLimitFilter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.http.HttpMethod;
import jakarta.servlet.http.HttpServletResponse;

import java.util.Arrays;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthFilter;
    private final RateLimitFilter rateLimitFilter;

    @Value("${cors.allowed-origin}")
    private String allowedOrigin;

    @Autowired
    public SecurityConfig(JwtAuthenticationFilter jwtAuthFilter, RateLimitFilter rateLimitFilter) {
        this.jwtAuthFilter = jwtAuthFilter;
        this.rateLimitFilter = rateLimitFilter;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOriginPatterns(Arrays.asList(
                "http://localhost:5173",
                "http://192.168.1.144:5173",
                "http://192.168.40.30:5173",
                "http://localhost:5174",
                "http://localhost:5500",
                "http://127.0.0.1:5500",
                "http://localhost:3000",
                allowedOrigin != null && !allowedOrigin.isBlank() ? allowedOrigin : "http://localhost:5173"
        ));

        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        // AJUSTE 1: Añadido "Idempotency-Key" para soportar el pago en línea sin bloqueo del navegador
        configuration.setAllowedHeaders(Arrays.asList("Authorization", "Content-Type", "Accept", "Origin", "X-Requested-With", "Idempotency-Key", "X-Admision-Token"));
        configuration.setAllowCredentials(true);
        configuration.setExposedHeaders(Arrays.asList("Authorization", "Location", "Content-Disposition"));
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // 1. Manejo explícito de Preflight CORS del navegador
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/catalogos/**",
                                "/api/v1/oferta-academica/**",
                                "/api/v1/personas/buscar-por-documento",
                                "/api/v1/ciclos/operativo-oferta"
                        ).permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/admin/usuarios/*/reset-password").hasAnyRole("ADMINISTRADOR", "EMPLEADO")
                        .requestMatchers("/api/v1/gestion-evaluaciones/**").hasAnyRole("ADMINISTRADOR", "REGISTRO_ACADEMICO")
                        .requestMatchers("/api/v1/auditoria/**").hasRole("ADMINISTRADOR")
                        .requestMatchers("/api/v1/docente/**").hasRole("DOCENTE")
                        .requestMatchers("/api/v1/docente/notas/solicitudes-modificacion").hasRole("DOCENTE")
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/refresh").authenticated()
                        .requestMatchers(
                                "/",
                                "/error",
                                "/api/v1/auth/**",
                                "/api/v1/public/admision-online/**", // AJUSTE 2: Ruta pública del módulo online
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**",
                                "/actuator/health",
                                "/api/v1/archivos/fotos/**"
                        ).permitAll()
                        .anyRequest().authenticated()
                )
                .exceptionHandling(ex -> ex.authenticationEntryPoint((request, response, exception) ->
                        response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Autenticación requerida o sesión expirada")))
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
