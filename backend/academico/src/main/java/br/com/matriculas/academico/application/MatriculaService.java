package br.com.matriculas.academico.application;

import br.com.matriculas.academico.domain.Matricula;
import br.com.matriculas.academico.domain.StatusMatricula;
import br.com.matriculas.academico.domain.RegraMatriculaException;
import br.com.matriculas.academico.domain.Turma;
import br.com.matriculas.academico.dto.MatriculaDto;
import br.com.matriculas.academico.eventos.RegistroOutbox;
import br.com.matriculas.academico.persistence.AlunoRepository;
import br.com.matriculas.academico.persistence.MatriculaRepository;
import br.com.matriculas.academico.persistence.TurmaRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static br.com.matriculas.academico.domain.RegraMatriculaException.Motivo.MATRICULA_DUPLICADA;
import static br.com.matriculas.academico.eventos.TipoEventoMatricula.CANCELADA;
import static br.com.matriculas.academico.eventos.TipoEventoMatricula.CONFIRMADA;
import static br.com.matriculas.academico.eventos.TipoEventoMatricula.CRIADA;

@Service
@Transactional(readOnly = true)
public class MatriculaService {

    private final MatriculaRepository matriculas;
    private final TurmaRepository turmas;
    private final AlunoRepository alunos;
    private final RegistroOutbox outbox;

    public MatriculaService(MatriculaRepository matriculas, TurmaRepository turmas, AlunoRepository alunos,
                            RegistroOutbox outbox) {
        this.matriculas = matriculas;
        this.turmas = turmas;
        this.alunos = alunos;
        this.outbox = outbox;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public MatriculaDto.Saida criar(MatriculaDto.Entrada entrada) {
        var turma = bloquearTurma(entrada.turmaId());
        var aluno = alunos.findById(entrada.alunoId())
                .orElseThrow(() -> new RecursoNaoEncontradoException("Aluno", entrada.alunoId()));
        boolean parJaCadastrado = matriculas.existsByAlunoIdAndTurmaId(aluno.getId(), turma.getId());
        var matricula = Matricula.criar(aluno, turma, parJaCadastrado);
        try {
            matriculas.saveAndFlush(matricula);
        } catch (DataIntegrityViolationException erro) {
            if (MatriculaRepository.violaUnicidadeDoPar(erro)) {
                throw new RegraMatriculaException(MATRICULA_DUPLICADA, erro);
            }
            throw erro;
        }
        outbox.registrar(CRIADA, matricula);
        return MatriculaDto.Saida.de(matricula);
    }

    public MatriculaDto.Saida consultar(long id) {
        return MatriculaDto.Saida.de(encontrar(id));
    }

    public Slice<MatriculaDto.Saida> listarPorAluno(long alunoId, @Nullable StatusMatricula status, Pageable pagina) {
        if (!alunos.existsById(alunoId)) {
            throw new RecursoNaoEncontradoException("Aluno", alunoId);
        }
        var consulta = status == null ? matriculas.findByAlunoIdOrderByIdAsc(alunoId, pagina)
                : matriculas.findByAlunoIdAndStatusOrderByIdAsc(alunoId, status, pagina);
        return consulta.map(MatriculaDto.Saida::de);
    }

    public Slice<MatriculaDto.Saida> listarPorTurma(long turmaId, @Nullable StatusMatricula status, Pageable pagina) {
        if (!turmas.existsById(turmaId)) {
            throw new RecursoNaoEncontradoException("Turma", turmaId);
        }
        var consulta = status == null ? matriculas.findByTurmaIdOrderByIdAsc(turmaId, pagina)
                : matriculas.findByTurmaIdAndStatusOrderByIdAsc(turmaId, status, pagina);
        return consulta.map(MatriculaDto.Saida::de);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public MatriculaDto.Saida confirmar(long id) {
        var matricula = carregarSobBloqueioDaTurma(id);
        long ocupadas = matriculas.countConfirmadasPorTurma(matricula.getTurma().getId());
        if (matricula.confirmar(ocupadas)) {
            outbox.registrar(CONFIRMADA, matricula);
        }
        return MatriculaDto.Saida.de(matricula);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public MatriculaDto.Saida cancelar(long id) {
        var matricula = carregarSobBloqueioDaTurma(id);
        if (matricula.cancelar()) {
            outbox.registrar(CANCELADA, matricula);
        }
        return MatriculaDto.Saida.de(matricula);
    }

    private Matricula carregarSobBloqueioDaTurma(long id) {
        // Consultar apenas o ID evita carregar um estado anterior ao bloqueio.
        long turmaId = matriculas.findTurmaIdById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Matricula", id));
        bloquearTurma(turmaId);
        return encontrar(id);
    }

    private Turma bloquearTurma(long id) {
        return turmas.findByIdForUpdate(id).orElseThrow(() -> new RecursoNaoEncontradoException("Turma", id));
    }

    private Matricula encontrar(long id) {
        return matriculas.findById(id).orElseThrow(() -> new RecursoNaoEncontradoException("Matricula", id));
    }
}
