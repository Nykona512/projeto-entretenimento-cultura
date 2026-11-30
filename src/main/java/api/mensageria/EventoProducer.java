package api.mensageria;

import api.config.RabbitMqConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Publica fora da requisição HTTP, com confirmação e detecção de mensagem sem rota. */
@Component
public class EventoProducer {
    private static final Logger log = LoggerFactory.getLogger(EventoProducer.class);
    private final Outbox outbox;
    private final RabbitTemplate rabbit;
    private final ObjectMapper json;

    public EventoProducer(Outbox outbox, RabbitTemplate rabbit, ObjectMapper json) {
        this.outbox = outbox;
        this.rabbit = rabbit;
        this.json = json;
    }

    @Scheduled(initialDelay = 2000, fixedDelay = 2000)
    public void publicarPendentes() {
        for (EventoSessao evento : outbox.pendentes()) {
            try {
                publicar(evento);
                outbox.confirmar(evento.eventoId());
                log.info("Outbox: evento {} publicado para sessão {}.", evento.eventoId(), evento.sessaoId());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return; // O evento permanece pendente.
            } catch (Exception e) {
                // Inclusive timeout ou falha após o ACK: pode haver reentrega.
                // O consumer é idempotente, e o evento só sai da lista após ACK sem retorno.
                outbox.adiar(evento.eventoId(), e.toString());
                log.warn("Outbox: evento {} continua pendente: {}", evento.eventoId(), e.toString());
                return; // Evita muitas tentativas consecutivas quando o broker está fora.
            }
        }
    }

    private void publicar(EventoSessao evento) throws Exception {
        MessageProperties props = new MessageProperties();
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        props.setContentEncoding("UTF-8");
        props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        props.setMessageId(Long.toString(evento.eventoId()));
        Message mensagem = new Message(json.writeValueAsBytes(evento), props);
        // ID de correlação único por tentativa, mesmo quando o mesmo evento é reenviado.
        CorrelationData correlacao = new CorrelationData(UUID.randomUUID().toString());
        rabbit.send(RabbitMqConfig.EXCHANGE, RabbitMqConfig.CHAVE_ESTATISTICAS, mensagem, correlacao);
        CorrelationData.Confirm confirmacao = correlacao.getFuture().get(5, TimeUnit.SECONDS);
        if (!confirmacao.isAck() || correlacao.getReturned() != null) {
            throw new IllegalStateException("Broker não confirmou o roteamento: " + confirmacao.getReason());
        }
    }
}
