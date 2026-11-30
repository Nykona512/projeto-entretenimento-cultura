package api.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Entidade persistida do sistema de ingressos de cinema. */
@Entity
@Table(name = "pedido")
public class Pedido {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "data_hora", nullable = false)
    public LocalDateTime dataHora;

    @Column(name = "valor_total", nullable = false, precision = 10, scale = 2)
    public BigDecimal valorTotal;
    // Lado inverso do relacionamento; a FK continua na entidade filha.
    @OneToMany(mappedBy = "pedido")
    public List<Ingresso> ingressos = new ArrayList<>();

    public Pedido() {
    }

    public Pedido(LocalDateTime dataHora, BigDecimal total) {
        this.dataHora = dataHora;
        this.valorTotal = total;
    }
}
