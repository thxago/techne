package br.com.matriculas.academico.dto;

import br.com.matriculas.academico.domain.Matricula;
import br.com.matriculas.academico.domain.StatusMatricula;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public final class MatriculaDto {

    private MatriculaDto() {
    }

    @Schema(name = "MatriculaEntrada")
    public record Entrada(
            @NotNull @Positive @Schema(example = "1") Long alunoId,
            @NotNull @Positive @Schema(example = "2") Long turmaId) {
    }

    @Schema(name = "MatriculaSaida")
    public record Saida(
            @Schema(example = "3") long id,
            @Schema(example = "1") long alunoId,
            @Schema(example = "2") long turmaId,
            @Schema(description = "Apenas CONFIRMADA ocupa vaga", example = "PENDENTE") StatusMatricula status) {

        public static Saida de(Matricula matricula) {
            return new Saida(matricula.getId(), matricula.getAluno().getId(), matricula.getTurma().getId(),
                    matricula.getStatus());
        }
    }
}
