package br.com.matriculas.academico.persistence;

import br.com.matriculas.academico.domain.Matricula;
import br.com.matriculas.academico.domain.StatusMatricula;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface MatriculaRepository extends JpaRepository<Matricula, Long> {

    Slice<Matricula> findByAlunoIdOrderByIdAsc(Long alunoId, Pageable pagina);

    Slice<Matricula> findByTurmaIdOrderByIdAsc(Long turmaId, Pageable pagina);

    Slice<Matricula> findByAlunoIdAndStatusOrderByIdAsc(Long alunoId, StatusMatricula status, Pageable pagina);

    Slice<Matricula> findByTurmaIdAndStatusOrderByIdAsc(Long turmaId, StatusMatricula status, Pageable pagina);

    boolean existsByAlunoIdAndTurmaId(Long alunoId, Long turmaId);

    boolean existsByAlunoId(Long alunoId);

    boolean existsByTurmaId(Long turmaId);

    @Query("select m.turma.id from Matricula m where m.id = :id")
    Optional<Long> findTurmaIdById(@Param("id") Long id);

    @Query("""
            select count(m)
            from Matricula m
            where m.turma.id = :turmaId
              and m.status = br.com.matriculas.academico.domain.StatusMatricula.CONFIRMADA
            """)
    long countConfirmadasPorTurma(@Param("turmaId") Long turmaId);

    static boolean violaUnicidadeDoPar(DataIntegrityViolationException erro) {
        return erro.getCause() instanceof ConstraintViolationException violacao
                && "uk_matriculas_aluno_turma".equals(violacao.getConstraintName());
    }
}
