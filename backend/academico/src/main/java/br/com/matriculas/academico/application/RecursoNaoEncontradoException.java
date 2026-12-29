package br.com.matriculas.academico.application;

public class RecursoNaoEncontradoException extends RuntimeException {

    public RecursoNaoEncontradoException(String recurso, long id) {
        super("%s de ID %d inexistente.".formatted(recurso, id));
    }
}
