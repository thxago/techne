package br.com.matriculas.app.seguranca;

import br.com.matriculas.academico.dto.ProblemaApi;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotBlank;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.CsrfConfigurer;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.validation.annotation.Validated;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.List;

import static org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON_VALUE;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(SegurancaConfiguration.Credenciais.class)
class SegurancaConfiguration {

    static final String SESSAO = "/api/v1/sessao";
    static final String CSRF = SESSAO + "/csrf";
    static final String LOGIN = SESSAO + "/login";
    static final String LOGOUT = SESSAO + "/logout";
    static final String GESTOR = "GESTOR";
    static final String CONSULTA = "CONSULTA";

    @Bean
    UserDetailsService usuarios(Credenciais credenciais) {
        var encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
        return new InMemoryUserDetailsManager(
                User.withUsername("gestor").password(encoder.encode(credenciais.gestor())).roles(GESTOR).build(),
                User.withUsername("consulta").password(encoder.encode(credenciais.consulta())).roles(CONSULTA).build());
    }

    @Bean
    SecurityFilterChain cadeia(HttpSecurity http, JsonMapper json) {
        var confianca = new AuthenticationTrustResolverImpl();
        return http
                .requestCache(AbstractHttpConfigurer::disable)
                .csrf(CsrfConfigurer::spa)
                .authorizeHttpRequests(autorizar -> autorizar
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, CSRF).permitAll()
                        .requestMatchers(HttpMethod.POST, LOGIN).permitAll()
                        .requestMatchers(SESSAO, LOGOUT).authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/**").hasAnyRole(GESTOR, CONSULTA)
                        .requestMatchers(HttpMethod.HEAD, "/api/v1/**").hasAnyRole(GESTOR, CONSULTA)
                        .requestMatchers("/api/v1/**").hasRole(GESTOR)
                        .requestMatchers(HttpMethod.GET, "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs",
                                "/v3/api-docs/**", "/actuator/health", "/actuator/health/**",
                                "/actuator/metrics", "/actuator/metrics/**").permitAll()
                        .anyRequest().denyAll())
                .exceptionHandling(erros -> erros
                        .authenticationEntryPoint((req, resp, falha) -> naoAutenticado(json, req, resp))
                        .accessDeniedHandler((req, resp, falha) -> {
                            var usuario = SecurityContextHolder.getContext().getAuthentication();
                            if (!confianca.isAuthenticated(usuario) && !LOGIN.equals(req.getServletPath())) {
                                naoAutenticado(json, req, resp);
                            } else {
                                problema(json, req, resp, 403, "ACESSO_NEGADO",
                                        "A operacao exige permissao e um token CSRF valido.");
                            }
                        }))
                .formLogin(form -> form.loginPage(LOGIN).loginProcessingUrl(LOGIN)
                        .usernameParameter("usuario").passwordParameter("senha")
                        .successHandler((req, resp, usuario) -> resp.setStatus(HttpServletResponse.SC_NO_CONTENT))
                        .failureHandler((req, resp, falha) -> problema(json, req, resp, 401, "CREDENCIAIS_INVALIDAS",
                                "Usuario ou senha invalidos.")))
                .logout(logout -> logout.logoutUrl(LOGOUT).deleteCookies("JSESSIONID")
                        .logoutSuccessHandler((req, resp, usuario) -> resp.setStatus(HttpServletResponse.SC_NO_CONTENT)))
                .build();
    }

    private static void naoAutenticado(JsonMapper json, HttpServletRequest req, HttpServletResponse resp)
            throws IOException {
        problema(json, req, resp, 401, "AUTENTICACAO_NECESSARIA", "Entre para acessar a secretaria.");
    }

    private static void problema(JsonMapper json, HttpServletRequest req, HttpServletResponse resp,
                                 int status, String codigo, String detalhe) throws IOException {
        resp.setStatus(status);
        resp.setContentType(APPLICATION_PROBLEM_JSON_VALUE);
        resp.setHeader("Cache-Control", "no-store");
        json.writeValue(resp.getOutputStream(), new ProblemaApi(status,
                status == 401 ? "Autenticacao necessaria" : "Acesso negado", detalhe, req.getRequestURI(),
                codigo, MDC.get("correlationId"), List.of()));
    }

    @Validated
    @ConfigurationProperties("matriculas.acesso")
    record Credenciais(@NotBlank String gestor, @NotBlank String consulta) {
    }
}
