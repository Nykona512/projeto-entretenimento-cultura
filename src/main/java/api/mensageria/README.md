# Mensageria

`Outbox` registra eventos na transação de negócio. `EventoProducer` publica e espera confirmação fora da requisição HTTP. `EventoConsumer` recebe e valida o evento; `ProcessamentoEvento` grava recibo e projeção atomicamente. `EventoSessao` define o contrato da mensagem.
