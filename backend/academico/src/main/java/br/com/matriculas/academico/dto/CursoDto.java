package br.com.matriculas.academico.dto;

import br.com.matriculas.academico.domain.Curso;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class CursoDto {

    private CursoDto() {
    }

    @Schema(name = "CursoEntrada")
    public record Entrada(@NotBlank @Size(max = 160) @Schema(example = "Engenharia") String nome) {
    }

    @Schema(name = "CursoSaida")
    public record Saida(long id, String nome) {

        public static Saida de(Curso curso) {
            return new Saida(curso.getId(), curso.getNome());
        }
    }
}
