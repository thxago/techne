package br.com.matriculas.academico.domain;

import java.util.Objects;

public class Curso {

    private Long id;
    private String nome;

    protected Curso() {
    }

    public Curso(String nome) {
        this.nome = Objects.requireNonNull(nome, "nome");
    }

    public void atualizar(String nome) {
        this.nome = Objects.requireNonNull(nome, "nome");
    }

    public Long getId() {
        return id;
    }

    public String getNome() {
        return nome;
    }
}
