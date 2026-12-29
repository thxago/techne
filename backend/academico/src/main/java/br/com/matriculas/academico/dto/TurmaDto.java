package br.com.matriculas.academico.dto;

import br.com.matriculas.academico.domain.StatusTurma;
import br.com.matriculas.academico.domain.Turma;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class TurmaDto {

    private TurmaDto() {
    }

    @Schema(name = "TurmaEntrada")
    public record Entrada(
            @NotBlank @Size(max = 40) @Schema(example = "ALG-01") String codigo,
            @NotNull @Positive @Schema(example = "1") Long disciplinaId,
            @NotNull @Positive @Schema(example = "30") Integer capacidade,
            @NotNull @Schema(example = "ABERTA") StatusTurma status) {
    }

    @Schema(name = "TurmaSaida")
    public record Saida(long id, String codigo, long disciplinaId, int capacidade, StatusTurma status) {

        public static Saida de(Turma turma) {
            return new Saida(turma.getId(), turma.getCodigo(), turma.getDisciplina().getId(),
                    turma.getCapacidade(), turma.getStatus());
        }
    }
}
