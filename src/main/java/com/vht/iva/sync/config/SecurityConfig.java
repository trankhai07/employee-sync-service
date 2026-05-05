package com.vht.iva.sync.config;

import com.vht.iva.sync.filter.SessionAuthFilter;
import com.vht.iva.sync.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    private final AuthService authService;

    @Bean
    public FilterRegistrationBean<SessionAuthFilter> sessionAuthFilter() {
        FilterRegistrationBean<SessionAuthFilter> bean = new FilterRegistrationBean<>();
        bean.setFilter(new SessionAuthFilter(authService));
        bean.addUrlPatterns("/api/*", "/sync-status.html");
        bean.setOrder(1);
        return bean;
    }
}
