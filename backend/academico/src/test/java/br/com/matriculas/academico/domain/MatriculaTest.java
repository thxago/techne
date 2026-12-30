package br.com.matriculas.academico.domain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static br.com.matriculas.academico.domain.RegraMatriculaException.Motivo.MATRICULA_DUPLICADA;
import static br.com.matriculas.academico.domain.RegraMatriculaException.Motivo.SEM_VAGAS;
import static br.com.matriculas.academico.domain.RegraMatriculaException.Motivo.TRANSICAO_INVALIDA;
import static br.com.matriculas.academico.domain.RegraMatriculaException.Motivo.TURMA_FECHADA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class MatriculaTest {

    private final Aluno aluno = new Aluno("Ana", "ana@example.test");
    private final Turma turma = new Turma("ALG-01", new Disciplina("Algoritmos", new Curso("Engenharia")),
            1, StatusTurma.ABERTA);

    @Test
    void confirmaSomenteSeHouverVagaECancelamentoLiberaAConfirmacaoParaOutroAluno() {
        var primeira = Matricula.criar(aluno, turma, false);
        var segunda = Matricula.criar(new Aluno("Bia", "bia@example.test"), turma, false);
        var matriculas = List.of(primeira, segunda);
        assertThat(primeira.getStatus()).isEqualTo(StatusMatricula.PENDENTE);
        assertThat(primeira.confirmar(ocupadas(matriculas))).isTrue();
        assertThat(primeira.getStatus()).isEqualTo(StatusMatricula.CONFIRMADA);

        assertThatExceptionOfType(RegraMatriculaException.class)
                .isThrownBy(() -> segunda.confirmar(ocupadas(matriculas)))
                .satisfies(erro -> assertThat(erro.getMotivo()).isEqualTo(SEM_VAGAS));
        assertThat(segunda.getStatus()).isEqualTo(StatusMatricula.PENDENTE);

        assertThat(primeira.cancelar()).isTrue();
        assertThat(primeira.getStatus()).isEqualTo(StatusMatricula.CANCELADA);
        assertThat(segunda.confirmar(ocupadas(matriculas))).isTrue();
        assertThat(segunda.getStatus()).isEqualTo(StatusMatricula.CONFIRMADA);
    }

    @Test
    void turmaFechadaImpedeCriacaoEConfirmacaoMasNaoCancelamento() {
        var matricula = Matricula.criar(aluno, turma, false);
        fecharTurma();

        assertThatExceptionOfType(RegraMatriculaException.class)
                .isThrownBy(() -> Matricula.criar(aluno, turma, false))
                .satisfies(erro -> assertThat(erro.getMotivo()).isEqualTo(TURMA_FECHADA));
        assertThatExceptionOfType(RegraMatriculaException.class)
                .isThrownBy(() -> matricula.confirmar(0))
                .satisfies(erro -> assertThat(erro.getMotivo()).isEqualTo(TURMA_FECHADA));
        assertThat(matricula.getStatus()).isEqualTo(StatusMatricula.PENDENTE);
        assertThat(matricula.cancelar()).isTrue();
        assertThat(matricula.getStatus()).isEqualTo(StatusMatricula.CANCELADA);
    }

    @Test
    void repeticoesNaoSaoTransicoesMesmoEmTurmaFechadaELotada() {
        var matricula = Matricula.criar(aluno, turma, false);
        assertThat(matricula.confirmar(0)).isTrue();
        fecharTurma();

        assertThat(matricula.confirmar(1)).isFalse();
        assertThat(matricula.getStatus()).isEqualTo(StatusMatricula.CONFIRMADA);
        assertThat(matricula.cancelar()).isTrue();
        assertThat(matricula.cancelar()).isFalse();
        assertThat(matricula.getStatus()).isEqualTo(StatusMatricula.CANCELADA);
    }

    @Test
    void cancelamentoNaoPermiteConfirmacaoNemRematricula() {
        var matricula = Matricula.criar(aluno, turma, false);
        matricula.cancelar();

        assertThatExceptionOfType(RegraMatriculaException.class)
                .isThrownBy(() -> matricula.confirmar(0))
                .satisfies(erro -> assertThat(erro.getMotivo()).isEqualTo(TRANSICAO_INVALIDA));
        assertThat(matricula.getStatus()).isEqualTo(StatusMatricula.CANCELADA);
        assertThatExceptionOfType(RegraMatriculaException.class)
                .isThrownBy(() -> {
                    //noinspection DataFlowIssue ja que eh a inspecao que sinaliza a falha esperada
                    Matricula.criar(aluno, turma, true);
                })
                .satisfies(erro -> assertThat(erro.getMotivo()).isEqualTo(MATRICULA_DUPLICADA));
    }

    private void fecharTurma() {
        turma.atualizar(turma.getCodigo(), turma.getDisciplina(), turma.getCapacidade(), StatusTurma.FECHADA);
    }

    private static long ocupadas(List<Matricula> matriculas) {
        return matriculas.stream().filter(matricula -> matricula.getStatus() == StatusMatricula.CONFIRMADA).count();
    }
}
