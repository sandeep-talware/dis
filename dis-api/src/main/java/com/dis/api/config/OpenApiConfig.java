package com.dis.api.config;
import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.*;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.*;
@Configuration
public class OpenApiConfig {
    @Bean
    public OpenAPI disOpenApi() {
        return new OpenAPI()
            .info(new Info().title("Database Intelligence System API")
                .description("AI-powered, database-agnostic intelligence platform — Gemini 1.5 Flash + LangChain4j")
                .version("1.0.0")
                .contact(new Contact().name("DIS Team")))
            .addServersItem(new Server().url("http://localhost:8080").description("Local Dev"));
    }
}
