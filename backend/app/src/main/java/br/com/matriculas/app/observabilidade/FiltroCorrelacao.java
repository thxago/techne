package br.com.matriculas.app.observabilidade;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class FiltroCorrelacao extends OncePerRequestFilter {

    private static final Logger LOG = LoggerFactory.getLogger(FiltroCorrelacao.class);
    private static final String CABECALHO = "X-Correlation-ID";
    private static final Pattern ID_VALIDO = Pattern.compile("[A-Za-z0-9._-]{1,128}");

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        var valores = request.getHeaders(CABECALHO);
        var recebido = valores.hasMoreElements() ? valores.nextElement() : "";
        var id = !valores.hasMoreElements() && ID_VALIDO.matcher(recebido).matches()
                ? recebido : UUID.randomUUID().toString();
        response.setHeader(CABECALHO, id);

        var contexto = MDC.getCopyOfContextMap();
        MDC.put("correlationId", id);
        try {
            chain.doFilter(request, response);
            if (request.getServletPath().startsWith("/api/v1/")) {
                var rota = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
                LOG.atInfo().addKeyValue("route", rota).addKeyValue("httpStatus", response.getStatus())
                        .log("Requisicao da API concluida");
            }
        } finally {
            MDC.setContextMap(contexto);
        }
    }
}
