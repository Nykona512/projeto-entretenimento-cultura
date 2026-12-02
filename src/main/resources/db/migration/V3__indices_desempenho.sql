-- Índices das consultas mais frequentes; não modifica registros nem constraints.
CREATE INDEX evento_outbox_sessao_idx ON evento_outbox (sessao_id, id);
CREATE INDEX ingresso_pedido_idx ON ingresso (pedido_id, id);
CREATE INDEX sessao_sala_idx ON sessao (sala_id, inicio);
CREATE INDEX sessao_filme_idx ON sessao (filme_id);
