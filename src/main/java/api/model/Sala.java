package api.model;

import jakarta.persistence.*;
import java.util.ArrayList;
import java.util.List;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Entidade persistida do sistema de ingressos de cinema. */
@Entity
@Table(name = "sala")
public class Sala {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(nullable = false)
    public String nome;
    @Column(nullable = false)
    public Integer capacidade;
    // Lado inverso do relacionamento; a FK continua na entidade filha.
    @OneToMany(mappedBy = "sala")
    public List<Sessao> sessoes = new ArrayList<>();

    public Sala() {
    }

    public Sala(String nome, Integer capacidade) {
        this.nome = nome;
        this.capacidade = capacidade;
    }
}
