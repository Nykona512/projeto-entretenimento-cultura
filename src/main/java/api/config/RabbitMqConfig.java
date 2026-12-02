package api.config;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Topologia da carta secreta: eventos que pedem a atualização das estatísticas. */
@Configuration
@EnableScheduling
public class RabbitMqConfig {
    public static final String EXCHANGE = "cinema.eventos";
    public static final String FILA_ESTATISTICAS = "cinema.sessoes.estatisticas";
    public static final String CHAVE_ESTATISTICAS = "sessao.estatisticas.atualizar";
    public static final String EXCHANGE_ERROS = "cinema.eventos.erros";
    public static final String FILA_ERROS = "cinema.sessoes.estatisticas.erros";
    public static final String CHAVE_ERROS = "sessao.estatisticas.erro";

    @Bean
    public Declarables topologiaCinema() {
        // Exchanges diretas: encaminham a mensagem pela correspondência exata da routing key.
        DirectExchange eventos = new DirectExchange(EXCHANGE, true, false);
        DirectExchange erros = new DirectExchange(EXCHANGE_ERROS, true, false);

        // Filas duráveis, sem exclusão automática. A fila principal já possui destino de erro
        // para que mensagens rejeitadas sem requeue possam ser inspecionadas posteriormente.
        Queue estatisticas = QueueBuilder.durable(FILA_ESTATISTICAS)
                .deadLetterExchange(EXCHANGE_ERROS)
                .deadLetterRoutingKey(CHAVE_ERROS)
                .build();
        Queue falhas = QueueBuilder.durable(FILA_ERROS).build();

        // O RabbitAdmin do Spring Boot cria estas definições no broker real.
        return new Declarables(eventos, erros, estatisticas, falhas,
                BindingBuilder.bind(estatisticas).to(eventos).with(CHAVE_ESTATISTICAS),
                BindingBuilder.bind(falhas).to(erros).with(CHAVE_ERROS));
    }
}
