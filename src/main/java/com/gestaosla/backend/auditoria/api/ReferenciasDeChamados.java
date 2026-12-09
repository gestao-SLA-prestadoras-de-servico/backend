package com.gestaosla.backend.auditoria.api;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Número e título dos chamados para a consulta da trilha (RF-40). Porta do auditoria implementada pelo chamado. */
public interface ReferenciasDeChamados {

    record ReferenciaChamado(long numero, String titulo) {
    }

    /** Referência de cada chamado existente; id sem chamado fica fora do mapa. */
    Map<UUID, ReferenciaChamado> referencias(Collection<UUID> ids);
}
