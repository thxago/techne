package br.com.matriculas.academico.domain;

import java.util.Objects;

public class Matricula {

    private Long id;
    private Aluno aluno;
    private Turma turma;
    private StatusMatricula status;

    protected Matricula() {
    }

    public Matricula(Aluno aluno, Turma turma) {
        this.aluno = Objects.requireNonNull(aluno, "aluno");
        this.turma = Objects.requireNonNull(turma, "turma");
        this.status = StatusMatricula.PENDENTE;
    }

    public Long getId() {
        return id;
    }

    public Aluno getAluno() {
        return aluno;
    }

    public Turma getTurma() {
        return turma;
    }

    public StatusMatricula getStatus() {
        return status;
    }
}
