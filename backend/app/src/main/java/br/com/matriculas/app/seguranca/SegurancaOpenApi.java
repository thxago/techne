package br.com.matriculas.app.seguranca;

import io.swagger.v3.oas.models.PathItem.HttpMethod;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static br.com.matriculas.app.seguranca.SegurancaConfiguration.CSRF;
import static org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON_VALUE;

@Configuration(proxyBeanMethods = false)
class SegurancaOpenApi {

    @Bean
    OpenApiCustomizer descreverSessao() {
        return spec -> {
            spec.getComponents().addSecuritySchemes("Sessao", new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                    .in(SecurityScheme.In.COOKIE).name("JSESSIONID")
                    .description("Entre pelo frontend no mesmo host para obter o cookie de sessao."));
            spec.getComponents().addSecuritySchemes("CSRF", new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                    .in(SecurityScheme.In.HEADER).name("X-XSRF-TOKEN")
                    .description("Valor do cookie XSRF-TOKEN apos GET " + CSRF + " com a sessao autenticada."));
            spec.getPaths().forEach((caminho, item) -> {
                if (!caminho.startsWith("/api/v1/") || caminho.equals(CSRF)) {
                    return;
                }
                item.readOperationsMap().forEach((metodo, operacao) -> {
                    var requisitos = new SecurityRequirement().addList("Sessao");
                    operacao.getResponses().addApiResponse("401", problema("Sessao ausente ou expirada"));
                    if (metodo != HttpMethod.GET && metodo != HttpMethod.HEAD) {
                        requisitos.addList("CSRF");
                        operacao.getResponses().addApiResponse("403",
                                problema("Permissao insuficiente ou token CSRF invalido"));
                    }
                    operacao.addSecurityItem(requisitos);
                });
            });
        };
    }

    private static ApiResponse problema(String descricao) {
        return new ApiResponse().description(descricao).content(new Content().addMediaType(
                APPLICATION_PROBLEM_JSON_VALUE, new MediaType()
                        .schema(new Schema<>().$ref("#/components/schemas/ProblemaApi"))));
    }
}
