# Mensageria

`Outbox` registra eventos na transação de negócio. `EventoProducer` publica e espera confirmação fora da requisição HTTP. `EventoConsumer` recebe e valida o evento; `ProcessamentoEvento` grava recibo e projeção atomicamente. `EventoSessao` define o contrato da mensagem.

O tamanho do lote e o intervalo do producer são configuráveis por `CINEMA_OUTBOX_LOTE` (padrão 100) e `CINEMA_OUTBOX_INTERVALO_MS` (padrão 500). Consulte [o benchmark](../../../../../docs/benchmark-n3.md).
