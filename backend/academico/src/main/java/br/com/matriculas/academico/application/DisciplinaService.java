package br.com.matriculas.academico.application;

import br.com.matriculas.academico.domain.Curso;
import br.com.matriculas.academico.domain.Disciplina;
import br.com.matriculas.academico.dto.DisciplinaDto;
import br.com.matriculas.academico.persistence.CursoRepository;
import br.com.matriculas.academico.persistence.DisciplinaRepository;
import br.com.matriculas.academico.persistence.TurmaRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class DisciplinaService {

    private final DisciplinaRepository disciplinas;
    private final CursoRepository cursos;
    private final TurmaRepository turmas;

    public DisciplinaService(DisciplinaRepository disciplinas, CursoRepository cursos, TurmaRepository turmas) {
        this.disciplinas = disciplinas;
        this.cursos = cursos;
        this.turmas = turmas;
    }

    @Transactional
    public DisciplinaDto.Saida cadastrar(DisciplinaDto.Entrada entrada) {
        var curso = encontrarCurso(entrada.cursoId());
        return DisciplinaDto.Saida.de(disciplinas.save(new Disciplina(entrada.nome(), curso)));
    }

    public List<DisciplinaDto.Saida> listar() {
        return disciplinas.findAll(Sort.by("id")).stream().map(DisciplinaDto.Saida::de).toList();
    }

    public DisciplinaDto.Saida consultar(long id) {
        return DisciplinaDto.Saida.de(encontrar(id));
    }

    @Transactional
    public DisciplinaDto.Saida editar(long id, DisciplinaDto.Entrada entrada) {
        var disciplina = encontrar(id);
        disciplina.atualizar(entrada.nome(), encontrarCurso(entrada.cursoId()));
        return DisciplinaDto.Saida.de(disciplina);
    }

    @Transactional
    public void excluir(long id) {
        var disciplina = encontrar(id);
        if (turmas.existsByDisciplinaId(id)) {
            throw ConflitoAcademicoException.exclusaoBloqueada();
        }
        disciplinas.delete(disciplina);
    }

    private Disciplina encontrar(long id) {
        return disciplinas.findById(id).orElseThrow(() -> new RecursoNaoEncontradoException("Disciplina", id));
    }

    private Curso encontrarCurso(long id) {
        return cursos.findById(id).orElseThrow(() -> new RecursoNaoEncontradoException("Curso", id));
    }
}
