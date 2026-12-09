package com.gestaosla.backend.auditoria.internal;

import java.time.Instant;
import java.util.UUID;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.web.PagedModel;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.gestaosla.backend.auditoria.api.EntidadeAuditada;
import com.gestaosla.backend.auditoria.api.OperacaoAuditada;
import com.gestaosla.backend.auditoria.internal.ConsultaAuditoria.Filtro;
import com.gestaosla.backend.auditoria.internal.RegistroAuditoria.TipoAtor;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lombok.RequiredArgsConstructor;

@RestController
@Tag(name = "Auditoria")
@RequestMapping("/api/auditoria")
@PreAuthorize("hasRole('GESTOR')")
@RequiredArgsConstructor
class AuditoriaController {

    private static final int TAMANHO_MAXIMO = 100;

    private final ConsultaAuditoriaService consulta;

    @Operation(summary = "Consultar a trilha de auditoria", description = "Somente GESTOR (RN-125). Só leitura. Paginado "
            + "(`page`, `size`, 20 por página, máximo 100), sempre do registro mais recente ao mais antigo; não aceita `sort`. "
            + "Filtros opcionais e combináveis: `ator` (sub do usuário), `atorTipo` (`SISTEMA` para as rotinas), `entidade`, "
            + "`operacao` e o período `de`/`ate`, inclusivos, em data e hora ISO com fuso. `dados` traz o que a operação "
            + "gravou, sem tradução.")
    @GetMapping
    PagedModel<AuditoriaResponse> consultarTrilha(@RequestParam(required = false) UUID ator,
            @RequestParam(required = false) TipoAtor atorTipo, @RequestParam(required = false) EntidadeAuditada entidade,
            @RequestParam(required = false) OperacaoAuditada operacao,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant de,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant ate,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        if (de != null && ate != null && de.isAfter(ate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "de deve ser anterior ou igual a ate.");
        }
        if (page < 0 || size < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "page deve ser >= 0 e size >= 1.");
        }
        return new PagedModel<>(consulta.consultar(new Filtro(ator, atorTipo, entidade, operacao, de, ate),
                PageRequest.of(page, Math.min(size, TAMANHO_MAXIMO))));
    }
}
