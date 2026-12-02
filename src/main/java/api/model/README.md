# Modelo de domínio

`Filme`, `Sala`, `Sessao`, `Pedido` e `Ingresso` são as entidades JPA. `TipoIngresso` distingue inteira e meia. As relações são mapeadas por `@ManyToOne` e `@OneToMany`; o Service controla as exclusões.
