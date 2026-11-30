package api.model;

import jakarta.persistence.*;
import java.util.ArrayList;
import java.util.List;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Entidade persistida do sistema de ingressos de cinema. */
@Entity
@Table(name = "filme")
public class Filme {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(nullable = false)
    public String titulo;
    @Column(name = "duracao_minutos", nullable = false)
    public Integer duracaoMinutos;
    // Lado inverso do relacionamento; a FK continua na entidade filha.
    @OneToMany(mappedBy = "filme")
    public List<Sessao> sessoes = new ArrayList<>();

    public Filme() {
    }

    public Filme(String titulo, Integer duracao) {
        this.titulo = titulo;
        this.duracaoMinutos = duracao;
    }
}
