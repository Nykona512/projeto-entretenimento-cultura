package api.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Metadados do contrato OpenAPI gerado pelo springdoc. */
@Configuration
public class OpenApiConfig {
    @Bean
    public OpenAPI apiDoProjeto() {
        return new OpenAPI().info(new Info()
                .title("Sistema de Ingressos de Cinema")
                .version("N3")
                .description("API REST do Projeto Final de Backend (SATC). "
                        + "Cadastro de filmes, salas, sessões, pedidos e ingressos, "
                        + "com estatísticas assíncronas via RabbitMQ."));
    }
}
