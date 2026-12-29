package br.com.matriculas.academico.dto;

import br.com.matriculas.academico.domain.Aluno;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AlunoDto {

    private AlunoDto() {
    }

    @Schema(name = "AlunoEntrada")
    public record Entrada(
            @NotBlank @Size(max = 160) @Schema(example = "Ana Silva") String nome,
            @NotBlank @Email @Size(max = 254) @Schema(format = "email", example = "ana@example.test") String email) {
    }

    @Schema(name = "AlunoSaida")
    public record Saida(long id, String nome, String email) {

        public static Saida de(Aluno aluno) {
            return new Saida(aluno.getId(), aluno.getNome(), aluno.getEmail());
        }
    }
}
