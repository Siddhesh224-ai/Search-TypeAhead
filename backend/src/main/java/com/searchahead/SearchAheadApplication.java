package com.searchahead;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Boot entry point for the Search Ahead service.
 * Scheduling is switched on so the async write buffer can flush on a timer.
 */
@SpringBootApplication
@EnableScheduling
public class SearchAheadApplication {

    public static void main(String[] args) {
        SpringApplication.run(SearchAheadApplication.class, args);
    }

    /** Permissive CORS — the SPA is served from a different origin in dev. */
    @Bean
    public WebMvcConfigurer crossOriginConfig() {
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                registry.addMapping("/**")
                        .allowedOrigins("*")
                        .allowedMethods("*");
            }
        };
    }
}
