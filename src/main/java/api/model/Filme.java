package api.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;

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
