package com.gestaosla.backend.relatorio.internal;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/painel")
@Tag(name = "Painel")
class PainelController {

    private final PainelService service;

    PainelController(PainelService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasRole('GESTOR')")
    @Operation(summary = "Consultar painel do gestor", description = "Somente GESTOR. Chamados não finalizados por estado, "
            + "violações de SLA em andamento, carga por técnico ativo, cumprimento de SLA dos últimos 30 dias e chamados "
            + "recebidos e resolvidos por dia nos últimos 7 dias.")
    PainelService.PainelResposta painel() {
        return service.gerar();
    }
}
