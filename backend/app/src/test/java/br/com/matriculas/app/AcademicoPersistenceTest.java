package br.com.matriculas.app;

import br.com.matriculas.academico.domain.Aluno;
import br.com.matriculas.academico.domain.Curso;
import br.com.matriculas.academico.domain.Disciplina;
import br.com.matriculas.academico.domain.Matricula;
import br.com.matriculas.academico.domain.StatusMatricula;
import br.com.matriculas.academico.domain.StatusTurma;
import br.com.matriculas.academico.domain.Turma;
import br.com.matriculas.academico.persistence.AlunoRepository;
import br.com.matriculas.academico.persistence.CursoRepository;
import br.com.matriculas.academico.persistence.DisciplinaRepository;
import br.com.matriculas.academico.persistence.MatriculaRepository;
import br.com.matriculas.academico.persistence.TurmaRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestConfiguration.class)
@ActiveProfiles("sem-broker")
@Transactional
class AcademicoPersistenceTest {

    @Autowired
    private AlunoRepository alunos;
    @Autowired
    private CursoRepository cursos;
    @Autowired
    private DisciplinaRepository disciplinas;
    @Autowired
    private TurmaRepository turmas;
    @Autowired
    private MatriculaRepository matriculas;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @PersistenceContext
    private EntityManager entityManager;

    @Test
    void persisteOsVinculosEConsultaAsMatriculasPorAlunoTurmaEStatus() {
        var turma = cadastrarTurma();
        var fechada = turmas.save(new Turma("MAT-02", turma.getDisciplina(), 2, StatusTurma.FECHADA));
        var ana = cadastrarAluno("Ana");
        var pendenteId = matriculas.saveAndFlush(Matricula.criar(ana, turma, false)).getId();
        inserirMatricula(cadastrarAluno("Bia"), turma, "CONFIRMADA");
        inserirMatricula(cadastrarAluno("Caio"), turma, "CANCELADA");
        inserirMatricula(ana, fechada, "CONFIRMADA");
        entityManager.clear();

        var pendente = matriculas.findById(pendenteId).orElseThrow();
        assertThat(pendente.getAluno().getNome()).isEqualTo("Ana");
        assertThat(pendente.getAluno().getEmail()).isEqualTo("Ana@example.test");
        assertThat(pendente.getTurma().getCodigo()).isEqualTo("MAT-01");
        assertThat(pendente.getTurma().getCapacidade()).isEqualTo(3);
        assertThat(pendente.getTurma().getStatus()).isEqualTo(StatusTurma.ABERTA);
        assertThat(pendente.getTurma().getDisciplina().getNome()).isEqualTo("Matematica");
        assertThat(pendente.getTurma().getDisciplina().getCurso().getNome()).isEqualTo("Engenharia");
        assertThat(turmas.findById(fechada.getId()).orElseThrow().getStatus()).isEqualTo(StatusTurma.FECHADA);
        assertThat(matriculas.findByAlunoIdOrderByIdAsc(ana.getId(), Pageable.unpaged()))
                .extracting(Matricula::getStatus)
                .containsExactlyInAnyOrder(StatusMatricula.PENDENTE, StatusMatricula.CONFIRMADA);
        assertThat(matriculas.findByTurmaIdOrderByIdAsc(turma.getId(), Pageable.unpaged()))
                .extracting(Matricula::getStatus)
                .containsExactlyInAnyOrder(
                        StatusMatricula.PENDENTE, StatusMatricula.CONFIRMADA, StatusMatricula.CANCELADA);
        assertThat(matriculas.countConfirmadasPorTurma(turma.getId())).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(StatusMatricula.class)
    void rejeitaMatriculaDuplicadaMesmoAposCancelamento(StatusMatricula statusExistente) {
        var aluno = cadastrarAluno("Ana");
        var turma = cadastrarTurma();
        inserirMatricula(aluno, turma, statusExistente.name());

        verificaSqlState("23505", () -> inserirMatricula(aluno, turma, "PENDENTE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"aluno", "turma", "disciplina", "curso"})
    void impedeExclusaoDeRegistroReferenciado(String entidade) {
        var aluno = cadastrarAluno("Ana");
        var turma = cadastrarTurma();
        inserirMatricula(aluno, turma, "CONFIRMADA");

        verificaSqlState("23503", () -> {
            switch (entidade) {
                case "aluno" -> jdbc.update("delete from academico.alunos where id = ?", aluno.getId());
                case "turma" -> jdbc.update("delete from academico.turmas where id = ?", turma.getId());
                case "disciplina" -> jdbc.update("delete from academico.disciplinas where id = ?",
                        turma.getDisciplina().getId());
                case "curso" -> jdbc.update("delete from academico.cursos where id = ?",
                        turma.getDisciplina().getCurso().getId());
                default -> throw new IllegalArgumentException(entidade);
            }
        });
    }

    @ParameterizedTest
    @CsvSource({"0, ABERTA", "1, INVALIDO"})
    void rejeitaTurmaComCapacidadeOuStatusInvalido(int capacidade, String status) {
        var disciplina = cadastrarDisciplina();

        verificaSqlState("23514", () -> jdbc.update("""
                insert into academico.turmas (codigo, disciplina_id, capacidade, status)
                values (?, ?, ?, ?)
                """, "MAT-01", disciplina.getId(), capacidade, status));
    }

    @Test
    void rejeitaMatriculaComStatusInvalido() {
        var aluno = cadastrarAluno("Ana");
        var turma = cadastrarTurma();

        verificaSqlState("23514", () -> inserirMatricula(aluno, turma, "INVALIDA"));
    }

    @Test
    void rejeitaAlunoSemEmail() {
        verificaSqlState("23502", () ->
                jdbc.update("insert into academico.alunos (nome, email) values (?, ?)", "Ana", null));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void mantemBloqueioDaTurmaAteOFimDaTransacao() {
        var transacao = new TransactionTemplate(transactionManager);
        var turma = Objects.requireNonNull(transacao.execute(status -> cadastrarTurma()));
        var concorrente = new TransactionTemplate(transactionManager);
        concorrente.setPropagationBehavior(Propagation.REQUIRES_NEW.value());
        try {
            assertThatThrownBy(() -> turmas.findByIdForUpdate(turma.getId()))
                    .isInstanceOf(IllegalTransactionStateException.class);

            transacao.executeWithoutResult(status -> {
                assertThat(turmas.findByIdForUpdate(turma.getId())).isPresent();
                verificaSqlState("55P03", () -> concorrente.executeWithoutResult(outraTransacao ->
                        jdbc.queryForObject("select id from academico.turmas where id = ? for update nowait",
                                Long.class, turma.getId())));
            });
        } finally {
            transacao.executeWithoutResult(status -> {
                turmas.deleteById(turma.getId());
                turmas.flush();
                disciplinas.deleteById(turma.getDisciplina().getId());
                disciplinas.flush();
                cursos.deleteById(turma.getDisciplina().getCurso().getId());
            });
        }
    }

    private Aluno cadastrarAluno(String nome) {
        return alunos.save(new Aluno(nome, nome + "@example.test"));
    }

    private Disciplina cadastrarDisciplina() {
        return disciplinas.save(new Disciplina("Matematica", cursos.save(new Curso("Engenharia"))));
    }

    private Turma cadastrarTurma() {
        return turmas.save(new Turma("MAT-01", cadastrarDisciplina(), 3, StatusTurma.ABERTA));
    }

    private void inserirMatricula(Aluno aluno, Turma turma, String status) {
        jdbc.update("""
                insert into academico.matriculas (aluno_id, turma_id, status)
                values (?, ?, ?)
                """, aluno.getId(), turma.getId(), status);
    }

    private static void verificaSqlState(String sqlState, ThrowingCallable operacao) {
        assertThatThrownBy(operacao)
                .isInstanceOf(DataAccessException.class)
                .rootCause().isInstanceOfSatisfying(SQLException.class,
                        erro -> assertThat(erro.getSQLState()).isEqualTo(sqlState));
    }
}
