# Services

Cada entidade tem Service próprio. As regras R1, R2 e R3, as transações e as verificações de integridade ficam aqui. `EscritaCinema` serializa as escritas; `Paginacao` valida a ordenação; `SessaoEstatisticasService` consulta a projeção assíncrona sem autorizar compras.
