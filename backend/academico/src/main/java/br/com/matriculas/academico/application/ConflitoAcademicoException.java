package br.com.matriculas.academico.application;

public class ConflitoAcademicoException extends RuntimeException {

    private final String code;

    public ConflitoAcademicoException(String code, String detalhe) {
        super(detalhe);
        this.code = code;
    }

    static ConflitoAcademicoException exclusaoBloqueada() {
        return new ConflitoAcademicoException("CONFLITO_INTEGRIDADE",
                "Remova os registros vinculados antes de excluir este cadastro.");
    }

    public String getCode() {
        return code;
    }
}
