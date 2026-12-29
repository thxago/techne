package br.com.matriculas.academico.application;

import br.com.matriculas.academico.domain.Aluno;
import br.com.matriculas.academico.dto.AlunoDto;
import br.com.matriculas.academico.persistence.AlunoRepository;
import br.com.matriculas.academico.persistence.MatriculaRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class AlunoService {

    private final AlunoRepository alunos;
    private final MatriculaRepository matriculas;

    public AlunoService(AlunoRepository alunos, MatriculaRepository matriculas) {
        this.alunos = alunos;
        this.matriculas = matriculas;
    }

    @Transactional
    public AlunoDto.Saida cadastrar(AlunoDto.Entrada entrada) {
        return AlunoDto.Saida.de(alunos.save(new Aluno(entrada.nome(), entrada.email())));
    }

    public List<AlunoDto.Saida> listar() {
        return alunos.findAll(Sort.by("id")).stream().map(AlunoDto.Saida::de).toList();
    }

    public AlunoDto.Saida consultar(long id) {
        return AlunoDto.Saida.de(encontrar(id));
    }

    @Transactional
    public AlunoDto.Saida editar(long id, AlunoDto.Entrada entrada) {
        var aluno = encontrar(id);
        aluno.atualizar(entrada.nome(), entrada.email());
        return AlunoDto.Saida.de(aluno);
    }

    @Transactional
    public void excluir(long id) {
        var aluno = encontrar(id);
        if (matriculas.existsByAlunoId(id)) {
            throw ConflitoAcademicoException.exclusaoBloqueada();
        }
        alunos.delete(aluno);
    }

    private Aluno encontrar(long id) {
        return alunos.findById(id).orElseThrow(() -> new RecursoNaoEncontradoException("Aluno", id));
    }
}
