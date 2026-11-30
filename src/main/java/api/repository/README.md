# repository: a conversa com o banco (Aula 08)

É a única camada que lê e grava no banco. Cada Repository é uma interface: quem escreve a implementação é o Spring.

**Na N3:** os cinco Repositories estendem `JpaRepository` e `JpaSpecificationExecutor` para permitir CRUD e filtros combináveis. Exemplo:

```java
public interface LivroRepository extends JpaRepository<Livro, Long>, JpaSpecificationExecutor<Livro> { }
```

Com isso a interface já tem `save`, `findById`, `findAll` e `deleteById`. Só o Service chama o Repository. O componente técnico `EscritaCinema` usa JDBC para adquirir o lock transacional do PostgreSQL.

**Para consultar:** `TarefaRepository` em `Aula 09/exemplo_tarefas_resolvido`.
