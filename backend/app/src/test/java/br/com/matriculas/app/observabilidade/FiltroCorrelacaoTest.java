package br.com.matriculas.app.observabilidade;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FiltroCorrelacaoTest {

    @Test
    void limpaIdDaRequisicaoMesmoQuandoAExecucaoFalha() {
        var requisicao = new MockHttpServletRequest("POST", "/api/v1/matriculas");
        requisicao.addHeader("X-Correlation-ID", "fluxo-123");
        var resposta = new MockHttpServletResponse();
        var contexto = MDC.getCopyOfContextMap();
        try {
            MDC.clear();
            MDC.put("traceId", "contexto-externo");

            assertThatThrownBy(() -> new FiltroCorrelacao().doFilter(requisicao, resposta, (req, res) -> {
                assertThat(MDC.get("correlationId")).isEqualTo("fluxo-123");
                throw new ServletException("Erro de teste");
            })).isInstanceOf(ServletException.class);

            assertThat(resposta.getHeader("X-Correlation-ID")).isEqualTo("fluxo-123");
            assertThat(MDC.get("correlationId")).isNull();
            assertThat(MDC.get("traceId")).isEqualTo("contexto-externo");
        } finally {
            MDC.setContextMap(contexto);
        }
    }
}
