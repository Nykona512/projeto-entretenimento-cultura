package api.mensageria;

import api.config.RabbitMqConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** Consome mensagens em thread própria; ACK automático somente após o commit. */
@Component
public class EventoConsumer {
    public static final String ID_LISTENER = "estatisticasCinema";
    private static final Logger log = LoggerFactory.getLogger(EventoConsumer.class);
    private final ObjectMapper json;
    private final ProcessamentoEvento processamento;

    public EventoConsumer(ObjectMapper json, ProcessamentoEvento processamento) {
        this.json = json;
        this.processamento = processamento;
    }

    // O inicializador inicia este listener em segundo plano quando a topologia existe.
    @RabbitListener(id = ID_LISTENER, queues = RabbitMqConfig.FILA_ESTATISTICAS, autoStartup = "false")
    public void consumir(Message mensagem) {
        EventoSessao evento;
        try {
            evento = json.readValue(mensagem.getBody(), EventoSessao.class);
            if (evento == null) {
                throw new IllegalArgumentException("Mensagem vazia.");
            }
        } catch (IOException | IllegalArgumentException e) {
            throw new AmqpRejectAndDontRequeueException("JSON de evento inválido.", e);
        }
        if (processamento.processar(evento)) {
            log.info("Consumer: evento {} processado para sessão {}.", evento.eventoId(), evento.sessaoId());
        } else {
            log.info("Consumer: evento {} duplicado ignorado.", evento.eventoId());
        }
    }
}
