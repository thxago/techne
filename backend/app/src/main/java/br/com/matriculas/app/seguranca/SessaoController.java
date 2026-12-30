package br.com.matriculas.app.seguranca;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import static br.com.matriculas.app.seguranca.SegurancaConfiguration.CONSULTA;
import static br.com.matriculas.app.seguranca.SegurancaConfiguration.CSRF;
import static br.com.matriculas.app.seguranca.SegurancaConfiguration.GESTOR;
import static br.com.matriculas.app.seguranca.SegurancaConfiguration.SESSAO;

@RestController
class SessaoController {

    @GetMapping(SESSAO)
    @Operation(summary = "Consulta o papel da sessao autenticada")
    Usuario sessao(@AuthenticationPrincipal UserDetails usuario) {
        boolean gestor = usuario.getAuthorities().stream()
                .anyMatch(autoridade -> {
                    String authority = autoridade.getAuthority();
                    assert authority != null;
                    return authority.equals("ROLE_" + GESTOR);
                });
        return new Usuario(gestor ? GESTOR : CONSULTA);
    }

    @GetMapping(CSRF)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Emite o cookie XSRF-TOKEN para requisicoes de escrita")
    void csrf() {
    }

    record Usuario(String papel) {
    }
}
