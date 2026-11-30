package api.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** Entidade persistida do sistema de ingressos de cinema. */
@Entity
@Table(name = "ingresso")
public class Ingresso {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "sessao_id")
    public Sessao sessao;

    @ManyToOne(optional = false)
    @JoinColumn(name = "pedido_id")
    public Pedido pedido;

    @Enumerated(EnumType.STRING)

    @Column(nullable = false)
    public TipoIngresso tipo;

    @Column(nullable = false, precision = 10, scale = 2)
    public BigDecimal valor;
    public Ingresso() {
    }

    public Ingresso(Sessao sessao, Pedido pedido, TipoIngresso tipo, BigDecimal valor) {
        this.sessao = sessao;
        this.pedido = pedido;
        this.tipo = tipo;
        this.valor = valor;
    }
}
