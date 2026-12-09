package com.gestaosla.backend.auditoria.internal;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.gestaosla.backend.auditoria.api.EntidadeAuditada;
import com.gestaosla.backend.auditoria.api.OperacaoAuditada;
import com.gestaosla.backend.auditoria.internal.RegistroAuditoria.TipoAtor;
import com.gestaosla.backend.shared.api.Papel;

import lombok.RequiredArgsConstructor;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Leitura da trilha. Fica separada do {@link RegistroAuditoriaRepository}, que só insere (RN-124): aqui nada altera nem
 * remove. A ordem é fixa, do mais recente ao mais antigo, com o id desempatando registros do mesmo instante.
 */
@Component
@RequiredArgsConstructor
class ConsultaAuditoria {

    /** Filtros opcionais da RF-40; {@code de} e {@code ate} são inclusivos. */
    record Filtro(UUID ator, TipoAtor atorTipo, EntidadeAuditada entidade, OperacaoAuditada operacao, Instant de,
            Instant ate) {
    }

    record Linha(UUID id, Instant ocorridoEm, TipoAtor atorTipo, UUID atorSub, Papel perfil, OperacaoAuditada operacao,
            EntidadeAuditada entidadeTipo, UUID entidadeId, UUID chamadoId, Map<String, Object> dados) {
    }

    private static final TypeReference<Map<String, Object>> MAPA = new TypeReference<>() {
    };

    private final JdbcClient jdbc;
    private final JsonMapper json;

    @Transactional(readOnly = true)
    public Page<Linha> buscar(Filtro filtro, Pageable pagina) {
        StringBuilder onde = new StringBuilder(" where true");
        Map<String, Object> parametros = new java.util.HashMap<>();
        if (filtro.ator() != null) {
            onde.append(" and ator_sub = :ator");
            parametros.put("ator", filtro.ator());
        }
        if (filtro.atorTipo() != null) {
            onde.append(" and ator_tipo = :atorTipo");
            parametros.put("atorTipo", filtro.atorTipo().name());
        }
        if (filtro.entidade() != null) {
            onde.append(" and entidade_tipo = :entidade");
            parametros.put("entidade", filtro.entidade().name());
        }
        if (filtro.operacao() != null) {
            onde.append(" and operacao = :operacao");
            parametros.put("operacao", filtro.operacao().name());
        }
        if (filtro.de() != null) {
            onde.append(" and ocorrido_em >= :de");
            parametros.put("de", filtro.de().atOffset(ZoneOffset.UTC));
        }
        if (filtro.ate() != null) {
            onde.append(" and ocorrido_em <= :ate");
            parametros.put("ate", filtro.ate().atOffset(ZoneOffset.UTC));
        }

        Long total = jdbc.sql("select count(*) from auditoria" + onde).params(parametros).query(Long.class).single();
        List<Linha> linhas = jdbc.sql("""
                select id, ocorrido_em, ator_tipo, ator_sub, perfil, operacao, entidade_tipo, entidade_id, chamado_id,
                       dados::text as dados
                from auditoria""" + onde + " order by ocorrido_em desc, id desc limit :limite offset :inicio")
                .params(parametros).param("limite", pagina.getPageSize()).param("inicio", pagina.getOffset())
                .query((rs, n) -> new Linha(rs.getObject("id", UUID.class),
                        rs.getObject("ocorrido_em", OffsetDateTime.class).toInstant(),
                        TipoAtor.valueOf(rs.getString("ator_tipo")), rs.getObject("ator_sub", UUID.class),
                        rs.getString("perfil") == null ? null : Papel.valueOf(rs.getString("perfil")),
                        OperacaoAuditada.valueOf(rs.getString("operacao")),
                        EntidadeAuditada.valueOf(rs.getString("entidade_tipo")), rs.getObject("entidade_id", UUID.class),
                        rs.getObject("chamado_id", UUID.class), json.readValue(rs.getString("dados"), MAPA)))
                .list();
        return new PageImpl<>(linhas, pagina, total);
    }
}
