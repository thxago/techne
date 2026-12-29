package br.com.matriculas.academico.domain;

import java.util.Objects;

public class Turma {

    private Long id;
    private String codigo;
    private Disciplina disciplina;
    private int capacidade;
    private StatusTurma status;

    protected Turma() {
    }

    public Turma(String codigo, Disciplina disciplina, int capacidade, StatusTurma status) {
        definirDados(codigo, disciplina, capacidade, status);
    }

    public void atualizar(String codigo, Disciplina disciplina, int capacidade, StatusTurma status) {
        definirDados(codigo, disciplina, capacidade, status);
    }

    private void definirDados(String codigo, Disciplina disciplina, int capacidade, StatusTurma status) {
        if (capacidade <= 0) {
            throw new IllegalArgumentException("A capacidade deve ser positiva");
        }
        Objects.requireNonNull(codigo, "codigo");
        Objects.requireNonNull(disciplina, "disciplina");
        Objects.requireNonNull(status, "status");
        this.codigo = codigo;
        this.disciplina = disciplina;
        this.capacidade = capacidade;
        this.status = status;
    }

    public Long getId() {
        return id;
    }

    public String getCodigo() {
        return codigo;
    }

    public Disciplina getDisciplina() {
        return disciplina;
    }

    public int getCapacidade() {
        return capacidade;
    }

    public StatusTurma getStatus() {
        return status;
    }
}
