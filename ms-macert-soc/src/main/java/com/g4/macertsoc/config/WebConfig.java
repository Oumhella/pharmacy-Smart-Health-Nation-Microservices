package com.g4.macertsoc.config;

import com.g4.macertsoc.idempotence.IntercepteurIdempotence;
import com.g4.macertsoc.securite.ResolveurUtilisateurCourant;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

@Configuration(proxyBeanMethods = false)
public class WebConfig implements WebMvcConfigurer {

    private final IntercepteurIdempotence intercepteurIdempotence;

    public WebConfig(IntercepteurIdempotence intercepteurIdempotence) {
        this.intercepteurIdempotence = intercepteurIdempotence;
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new ResolveurUtilisateurCourant());
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(intercepteurIdempotence).addPathPatterns("/api/v1/macert/**");
    }
}
