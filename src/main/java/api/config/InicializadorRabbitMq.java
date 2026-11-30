package api.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Verifica a topologia fora do startup síncrono e das requisições HTTP. */
@Component
public class InicializadorRabbitMq {
    private static final Logger log = LoggerFactory.getLogger(InicializadorRabbitMq.class);
    private final AmqpAdmin admin;
    private boolean disponivel;
    private boolean avisouFalha;

    public InicializadorRabbitMq(AmqpAdmin admin) {
        this.admin = admin;
    }

    // Enquanto não há producer/consumer, esta tarefa estabelece a conexão.
    // Após a primeira declaração, verifica as filas e força a reconexão se necessário.
    @Scheduled(initialDelay = 1000, fixedDelay = 10000)
    public void inicializar() {
        try {
            if (!disponivel || !filasDisponiveis()) {
                admin.initialize();
                if (!filasDisponiveis()) {
                    registrarFalha("Uma ou mais filas não foram declaradas.");
                    return;
                }
                log.info("Topologia RabbitMQ do cinema disponível.");
            }
            disponivel = true;
            avisouFalha = false;
        } catch (AmqpException e) {
            registrarFalha(e.getMessage());
        }
    }

    private boolean filasDisponiveis() {
        return admin.getQueueInfo(RabbitMqConfig.FILA_ESTATISTICAS) != null
                && admin.getQueueInfo(RabbitMqConfig.FILA_ERROS) != null;
    }

    private void registrarFalha(String motivo) {
        disponivel = false;
        if (!avisouFalha) {
            log.warn("RabbitMQ indisponível ou topologia incompleta; a API continua ativa. "
                    + "Novas tentativas em segundo plano: {}", motivo);
            avisouFalha = true;
        }
    }
}
