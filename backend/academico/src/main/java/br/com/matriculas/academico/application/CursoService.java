package br.com.matriculas.academico.application;

import br.com.matriculas.academico.domain.Curso;
import br.com.matriculas.academico.dto.CursoDto;
import br.com.matriculas.academico.persistence.CursoRepository;
import br.com.matriculas.academico.persistence.DisciplinaRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class CursoService {

    private final CursoRepository cursos;
    private final DisciplinaRepository disciplinas;

    public CursoService(CursoRepository cursos, DisciplinaRepository disciplinas) {
        this.cursos = cursos;
        this.disciplinas = disciplinas;
    }

    @Transactional
    public CursoDto.Saida cadastrar(CursoDto.Entrada entrada) {
        return CursoDto.Saida.de(cursos.save(new Curso(entrada.nome())));
    }

    public List<CursoDto.Saida> listar() {
        return cursos.findAll(Sort.by("id")).stream().map(CursoDto.Saida::de).toList();
    }

    public CursoDto.Saida consultar(long id) {
        return CursoDto.Saida.de(encontrar(id));
    }

    @Transactional
    public CursoDto.Saida editar(long id, CursoDto.Entrada entrada) {
        var curso = encontrar(id);
        curso.atualizar(entrada.nome());
        return CursoDto.Saida.de(curso);
    }

    @Transactional
    public void excluir(long id) {
        var curso = encontrar(id);
        if (disciplinas.existsByCursoId(id)) {
            throw ConflitoAcademicoException.exclusaoBloqueada();
        }
        cursos.delete(curso);
    }

    private Curso encontrar(long id) {
        return cursos.findById(id).orElseThrow(() -> new RecursoNaoEncontradoException("Curso", id));
    }
}
