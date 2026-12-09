package com.gestaosla.backend.identidade.api;

import java.util.List;
import java.util.UUID;

/** Técnicos ativos (cópia local do perfil), em ordem de nome. Serve para consulta, nunca para autorizar (RN-130). */
public interface TecnicosAtivosConsulta {

    List<TecnicoAtivo> listarAtivos();

    /** {@code sub} é o do Keycloak, o mesmo de {@code chamado.tecnico_sub}. */
    record TecnicoAtivo(UUID sub, String nome) {
    }
}
