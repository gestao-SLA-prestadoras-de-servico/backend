package com.gestaosla.backend.chamado.internal;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.gestaosla.backend.auditoria.api.ReferenciasDeChamados;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class ReferenciasDeChamadosService implements ReferenciasDeChamados {

    private final ChamadoRepository chamados;

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, ReferenciaChamado> referencias(Collection<UUID> ids) {
        if (ids.isEmpty()) return Map.of();
        return chamados.findAllById(ids).stream()
                .collect(Collectors.toMap(Chamado::getId, c -> new ReferenciaChamado(c.getNumero(), c.getTitulo())));
    }
}
