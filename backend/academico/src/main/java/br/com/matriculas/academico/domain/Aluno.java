package br.com.matriculas.academico.domain;

import java.util.Objects;

public class Aluno {

    private Long id;
    private String nome;
    private String email;

    protected Aluno() {
    }

    public Aluno(String nome, String email) {
        this.nome = Objects.requireNonNull(nome, "nome");
        this.email = Objects.requireNonNull(email, "email");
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
