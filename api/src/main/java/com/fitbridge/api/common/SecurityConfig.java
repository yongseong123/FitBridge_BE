package com.fitbridge.api.common;

import jakarta.servlet.DispatcherType;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            AuthenticationEntryPoint entryPoint,
            Converter<Jwt, AbstractAuthenticationToken> loginUserConverter,
            ObjectProvider<ClientRegistrationRepository> googleClient,
            AuthenticationSuccessHandler loginSuccess,
            AuthenticationFailureHandler loginFailure) throws Exception {
        http
                // 접근 토큰을 쿠키가 아니라 Authorization 헤더로 받으므로 CSRF 토큰이 필요 없다.
                // 쿠키를 읽는 갱신과 로그아웃은 POST만 받고, 쿠키는 SameSite=Lax다.
                .csrf(csrf -> csrf.disable())
                .logout(logout -> logout.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(entryPoint))
                .authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health/**").permitAll()
                        // 기본 설정에서는 이 주소가 없다. 부하 시험에서만 켠다.
                        .requestMatchers("/actuator/prometheus").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/imports/preview").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(server -> server
                        .authenticationEntryPoint(entryPoint)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(loginUserConverter)));
        // Google 설정이 없어도 서버가 시작되어 로그인 없이 쓰는 기능과 API 문서를 볼 수 있게 한다.
        if (googleClient.getIfAvailable() == null) {
            log.warn("Google 로그인 설정이 없어 로그인할 수 없습니다. google 프로필과 README의 환경 변수를 확인하세요.");
        } else {
            http.oauth2Login(login -> login
                    .authorizationEndpoint(endpoint -> endpoint.baseUri("/api/v1/auth/login"))
                    .redirectionEndpoint(endpoint -> endpoint.baseUri("/api/v1/auth/callback/*"))
                    .authorizedClientRepository(new DiscardingAuthorizedClientRepository())
                    .successHandler(loginSuccess)
                    .failureHandler(loginFailure));
        }
        return http.build();
    }
}
