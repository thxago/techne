package br.com.matriculas.academico.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

final class RespostasRest {

    private RespostasRest() {
    }

    static <T> ResponseEntity<T> criado(long id, T corpo) {
        var localizacao = ServletUriComponentsBuilder.fromCurrentRequestUri()
                .pathSegment(Long.toString(id)).build().toUri();
        return ResponseEntity.created(localizacao).body(corpo);
    }
}
