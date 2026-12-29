package br.com.matriculas.academico.domain;

import java.util.Objects;

public class Disciplina {

    private Long id;
    private String nome;
    private Curso curso;

    protected Disciplina() {
    }

    public Disciplina(String nome, Curso curso) {
        this.nome = Objects.requireNonNull(nome, "nome");
        this.curso = Objects.requireNonNull(curso, "curso");
    }

    public Long getId() {
        return id;
    }

    public String getNome() {
        return nome;
    }

    public Curso getCurso() {
        return curso;
    }
}
