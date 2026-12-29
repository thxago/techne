package br.com.matriculas.academico.application;

import br.com.matriculas.academico.domain.Disciplina;
import br.com.matriculas.academico.domain.Turma;
import br.com.matriculas.academico.dto.TurmaDto;
import br.com.matriculas.academico.persistence.DisciplinaRepository;
import br.com.matriculas.academico.persistence.MatriculaRepository;
import br.com.matriculas.academico.persistence.TurmaRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class TurmaService {

    private final TurmaRepository turmas;
    private final DisciplinaRepository disciplinas;
    private final MatriculaRepository matriculas;

    public TurmaService(TurmaRepository turmas, DisciplinaRepository disciplinas, MatriculaRepository matriculas) {
        this.turmas = turmas;
        this.disciplinas = disciplinas;
        this.matriculas = matriculas;
    }

    @Transactional
    public TurmaDto.Saida cadastrar(TurmaDto.Entrada entrada) {
        var disciplina = encontrarDisciplina(entrada.disciplinaId());
        var turma = new Turma(entrada.codigo(), disciplina, entrada.capacidade(), entrada.status());
        return TurmaDto.Saida.de(turmas.save(turma));
    }

    public List<TurmaDto.Saida> listar() {
        return turmas.findAll(Sort.by("id")).stream().map(TurmaDto.Saida::de).toList();
    }

    public TurmaDto.Saida consultar(long id) {
        var turma = turmas.findById(id).orElseThrow(() -> new RecursoNaoEncontradoException("Turma", id));
        return TurmaDto.Saida.de(turma);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TurmaDto.Saida editar(long id, TurmaDto.Entrada entrada) {
        var turma = bloquear(id);
        var disciplina = encontrarDisciplina(entrada.disciplinaId());
        if (entrada.capacidade() < turma.getCapacidade()) {
            long ocupadas = matriculas.countConfirmadasPorTurma(id);
            if (entrada.capacidade() < ocupadas) {
                throw new ConflitoAcademicoException("CAPACIDADE_INSUFICIENTE",
                        "A capacidade precisa acomodar as %d vagas ocupadas.".formatted(ocupadas));
            }
        }
        turma.atualizar(entrada.codigo(), disciplina, entrada.capacidade(), entrada.status());
        return TurmaDto.Saida.de(turma);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void excluir(long id) {
        var turma = bloquear(id);
        if (matriculas.existsByTurmaId(id)) {
            throw ConflitoAcademicoException.exclusaoBloqueada();
        }
        turmas.delete(turma);
    }

    private Turma bloquear(long id) {
        return turmas.findByIdForUpdate(id).orElseThrow(() -> new RecursoNaoEncontradoException("Turma", id));
    }

    private Disciplina encontrarDisciplina(long id) {
        return disciplinas.findById(id).orElseThrow(() -> new RecursoNaoEncontradoException("Disciplina", id));
    }
}
