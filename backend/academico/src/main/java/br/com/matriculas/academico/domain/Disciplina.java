package br.com.matriculas.academico.domain;

import java.util.Objects;

public class Disciplina {

    private Long id;
    private String nome;
    private Curso curso;

    protected Disciplina() {
    }

    public Disciplina(String nome, Curso curso) {
        definirDados(nome, curso);
    }

    public void atualizar(String nome, Curso curso) {
        definirDados(nome, curso);
    }

    private void definirDados(String nome, Curso curso) {
        Objects.requireNonNull(nome, "nome");
        Objects.requireNonNull(curso, "curso");
        this.nome = nome;
        this.curso = curso;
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
