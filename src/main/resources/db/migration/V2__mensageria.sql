-- Tabelas técnicas, sem alterar as cinco entidades de negócio ou a migration V1.
-- Sem FK de sessão no outbox: eventos devem sobreviver a exclusões de sessões.
CREATE TABLE evento_outbox (
    id BIGSERIAL PRIMARY KEY,
    sessao_id BIGINT NOT NULL,
    criado_em TIMESTAMPTZ NOT NULL DEFAULT now(),
    publicado_em TIMESTAMPTZ,
    tentativas BIGINT NOT NULL DEFAULT 0,
    tentar_apos TIMESTAMPTZ NOT NULL DEFAULT now(),
    ultimo_erro VARCHAR(500)
);
CREATE INDEX evento_outbox_pendente_idx ON evento_outbox (tentar_apos, id)
    WHERE publicado_em IS NULL;

-- Recibo do consumer: uma mensagem só é processada uma vez com efeito persistido.
CREATE TABLE evento_processado (
    evento_id BIGINT PRIMARY KEY REFERENCES evento_outbox(id),
    processado_em TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Projeção assíncrona. A exclusão da sessão remove sua projeção automaticamente.
CREATE TABLE sessao_estatisticas (
    sessao_id BIGINT PRIMARY KEY REFERENCES sessao(id) ON DELETE CASCADE,
    capacidade INTEGER NOT NULL,
    ingressos_vendidos BIGINT NOT NULL,
    ingressos_inteira BIGINT NOT NULL,
    ingressos_meia BIGINT NOT NULL,
    receita_total NUMERIC NOT NULL,
    atualizado_em TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ingresso_sessao_idx ON ingresso(sessao_id);

-- Inicializa assincronamente também as sessões existentes antes da N3.
INSERT INTO evento_outbox (sessao_id) SELECT id FROM sessao ORDER BY id;
