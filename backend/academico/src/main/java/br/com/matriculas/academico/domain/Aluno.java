package br.com.matriculas.academico.domain;

import java.util.Objects;

public class Aluno {

    private Long id;
    private String nome;
    private String email;

    protected Aluno() {
    }

    public Aluno(String nome, String email) {
        definirDados(nome, email);
    }

    public void atualizar(String nome, String email) {
        definirDados(nome, email);
    }

    private void definirDados(String nome, String email) {
        Objects.requireNonNull(nome, "nome");
        Objects.requireNonNull(email, "email");
        this.nome = nome;
        this.email = email;
    }

    public Long getId() {
        return id;
    }

    public String getNome() {
        return nome;
    }

    public String getEmail() {
        return email;
    }
}
