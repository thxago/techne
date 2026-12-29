package br.com.matriculas.academico.dto;

import br.com.matriculas.academico.domain.Disciplina;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class DisciplinaDto {

    private DisciplinaDto() {
    }

    @Schema(name = "DisciplinaEntrada")
    public record Entrada(
            @NotBlank @Size(max = 160) @Schema(example = "Algoritmos") String nome,
            @NotNull @Positive @Schema(example = "1") Long cursoId) {
    }

    @Schema(name = "DisciplinaSaida")
    public record Saida(long id, String nome, long cursoId) {

        public static Saida de(Disciplina disciplina) {
            return new Saida(disciplina.getId(), disciplina.getNome(), disciplina.getCurso().getId());
        }
    }
}
