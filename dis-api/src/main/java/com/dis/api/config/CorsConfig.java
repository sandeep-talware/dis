package com.dis.api.config;
import org.springframework.context.annotation.*;
import org.springframework.web.servlet.config.annotation.*;
/** CORS config — allows React dev server (port 3000) to call the backend. */
@Configuration
public class CorsConfig implements WebMvcConfigurer {
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
            .allowedOriginPatterns("http://localhost:3000", "http://localhost:8080")
            .allowedMethods("GET","POST","PUT","DELETE","PATCH","OPTIONS")
            .allowedHeaders("*").allowCredentials(true).maxAge(3600);
    }
}
