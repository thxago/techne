package br.com.matriculas.academico.dto;

import java.util.List;

public record ProblemaApi(int status, String title, String detail, String instance, String code,
                          List<ErroCampo> fieldErrors) {

    public record ErroCampo(String field, String message) {
    }
}
