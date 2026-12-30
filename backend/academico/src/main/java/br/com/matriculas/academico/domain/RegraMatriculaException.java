package br.com.matriculas.academico.domain;

public class RegraMatriculaException extends RuntimeException {

    private final Motivo motivo;

    public RegraMatriculaException(Motivo motivo) {
        this(motivo, null);
    }

    public RegraMatriculaException(Motivo motivo, Throwable causa) {
        super(motivo.detalhe, causa);
        this.motivo = motivo;
    }

    public Motivo getMotivo() {
        return motivo;
    }

    public enum Motivo {
        TURMA_FECHADA("A turma precisa estar aberta para criar ou confirmar uma matricula."),
        SEM_VAGAS("Todas as vagas da turma estao ocupadas por matriculas confirmadas."),
        MATRICULA_DUPLICADA("Ja existe uma matricula para este aluno e esta turma, mesmo que cancelada."),
        TRANSICAO_INVALIDA("Uma matricula cancelada nao pode ser confirmada.");

        private final String detalhe;

        Motivo(String detalhe) {
            this.detalhe = detalhe;
        }
    }
}
