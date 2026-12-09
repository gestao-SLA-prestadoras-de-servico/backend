package com.gestaosla.backend.auditoria.internal;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.gestaosla.backend.auditoria.api.EntidadeAuditada;
import com.gestaosla.backend.auditoria.api.OperacaoAuditada;
import com.gestaosla.backend.auditoria.api.ReferenciasDeChamados.ReferenciaChamado;
import com.gestaosla.backend.auditoria.internal.ConsultaAuditoria.Linha;
import com.gestaosla.backend.auditoria.internal.RegistroAuditoria.TipoAtor;
import com.gestaosla.backend.shared.api.Papel;

import io.swagger.v3.oas.annotations.media.Schema;

/** Registro da trilha como a API o devolve. {@code dados} é o que a operação gravou, sem tradução. */
record AuditoriaResponse(UUID id, Instant ocorridoEm, Ator ator, OperacaoAuditada operacao, Entidade entidade,
        Chamado chamado, Map<String, Object> dados) {

    /** {@code sub}, {@code nome} e {@code perfil} são nulos no sistema; {@code nome} também se o usuário já não existe. */
    record Ator(TipoAtor tipo, UUID sub, String nome, Papel perfil) {
    }

    /** {@code rotulo}: "#número" do chamado ou nome do usuário afetado; nulo nas demais entidades. */
    record Entidade(EntidadeAuditada tipo, UUID id, @Schema(nullable = true) String rotulo) {
    }

    record Chamado(UUID id, long numero, String titulo) {
    }

    static AuditoriaResponse de(Linha l, String nomeAtor, String rotuloEntidade, ReferenciaChamado referencia) {
        return new AuditoriaResponse(l.id(), l.ocorridoEm(), new Ator(l.atorTipo(), l.atorSub(), nomeAtor, l.perfil()),
                l.operacao(), new Entidade(l.entidadeTipo(), l.entidadeId(), rotuloEntidade),
                referencia == null ? null : new Chamado(l.chamadoId(), referencia.numero(), referencia.titulo()), l.dados());
    }
}
