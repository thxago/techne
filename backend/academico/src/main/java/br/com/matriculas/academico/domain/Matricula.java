package br.com.matriculas.academico.domain;

import java.util.Objects;

import static br.com.matriculas.academico.domain.RegraMatriculaException.Motivo.MATRICULA_DUPLICADA;
import static br.com.matriculas.academico.domain.RegraMatriculaException.Motivo.SEM_VAGAS;
import static br.com.matriculas.academico.domain.RegraMatriculaException.Motivo.TRANSICAO_INVALIDA;
import static br.com.matriculas.academico.domain.RegraMatriculaException.Motivo.TURMA_FECHADA;

public class Matricula {

    private Long id;
    private Aluno aluno;
    private Turma turma;
    private StatusMatricula status;

    protected Matricula() {
    }

    private Matricula(Aluno aluno, Turma turma) {
        this.aluno = Objects.requireNonNull(aluno, "aluno");
        this.turma = Objects.requireNonNull(turma, "turma");
        exigirTurmaAberta(turma);
        this.status = StatusMatricula.PENDENTE;
    }

    public static Matricula criar(Aluno aluno, Turma turma, boolean parJaCadastrado) {
        if (parJaCadastrado) {
            throw new RegraMatriculaException(MATRICULA_DUPLICADA);
        }
        return new Matricula(aluno, turma);
    }

    public boolean confirmar(long ocupadas) {
        return switch (status) {
            case CONFIRMADA -> false;
            case CANCELADA -> throw new RegraMatriculaException(TRANSICAO_INVALIDA);
            case PENDENTE -> {
                exigirTurmaAberta(turma);
                if (ocupadas >= turma.getCapacidade()) {
                    throw new RegraMatriculaException(SEM_VAGAS);
                }
                status = StatusMatricula.CONFIRMADA;
                yield true;
            }
        };
    }

    public boolean cancelar() {
        if (status == StatusMatricula.CANCELADA) {
            return false;
        }
        status = StatusMatricula.CANCELADA;
        return true;
    }

    private static void exigirTurmaAberta(Turma turma) {
        if (turma.getStatus() != StatusTurma.ABERTA) {
            throw new RegraMatriculaException(TURMA_FECHADA);
        }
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
