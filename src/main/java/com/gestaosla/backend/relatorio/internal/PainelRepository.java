package com.gestaosla.backend.relatorio.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Contagens do painel do gestor: SQL agregado direto em {@code chamado} e {@code relogio_sla}, sem carregar entidades. */
@Repository
class PainelRepository {

    private final NamedParameterJdbcTemplate jdbc;

    PainelRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Chamados por estado, só dos estados informados; estado sem chamado fica fora do mapa. */
    Map<String, Long> contarPorEstado(List<String> estados) {
        Map<String, Long> contagem = new HashMap<>();
        jdbc.query("""
                select estado, count(*) as quantidade
                  from chamado
                 where estado in (:estados)
                 group by estado
                """, new MapSqlParameterSource("estados", estados),
                (RowCallbackHandler) rs -> {
                    contagem.put(rs.getString("estado"), rs.getLong("quantidade"));
                });
        return contagem;
    }

    /** Chamados distintos, entre os dos estados informados, com ao menos um relógio ativo violado. */
    long contarChamadosComViolacao(List<String> estados) {
        Long total = jdbc.queryForObject("""
                select count(distinct r.chamado_id)
                  from relogio_sla r
                  join chamado c on c.id = r.chamado_id
                 where r.ativo and r.violado_em is not null
                   and c.estado in (:estados)
                """, new MapSqlParameterSource("estados", estados), Long.class);
        return total == null ? 0 : total;
    }

    /** Relógios ativos violados por tipo, só de chamados nos estados informados; tipo sem violação fica fora do mapa. */
    Map<String, Long> contarViolacoesPorRelogio(List<String> estados) {
        Map<String, Long> contagem = new HashMap<>();
        jdbc.query("""
                select r.tipo, count(*) as quantidade
                  from relogio_sla r
                  join chamado c on c.id = r.chamado_id
                 where r.ativo and r.violado_em is not null
                   and c.estado in (:estados)
                 group by r.tipo
                """, new MapSqlParameterSource("estados", estados),
                (RowCallbackHandler) rs -> {
                    contagem.put(rs.getString("tipo"), rs.getLong("quantidade"));
                });
        return contagem;
    }

    /** Chamados abertos por dia (no fuso informado), com {@code aberto_em} em [inicio, fim). */
    Map<LocalDate, Long> contarAberturasPorDia(Instant inicio, Instant fim, ZoneId fuso) {
        return contarPorDia("""
                select cast(aberto_em at time zone :fuso as date) as dia, count(*) as quantidade
                  from chamado
                 where aberto_em >= :inicio and aberto_em < :fim
                 group by 1
                """, inicio, fim, fuso);
    }

    /**
     * Resoluções por dia (no fuso informado): cada mudança de estado para RESOLVIDO no histórico, que é imutável.
     * Chamado reaberto e resolvido de novo conta duas vezes.
     */
    Map<LocalDate, Long> contarResolucoesPorDia(Instant inicio, Instant fim, ZoneId fuso) {
        return contarPorDia("""
                select cast(ocorrido_em at time zone :fuso as date) as dia, count(*) as quantidade
                  from chamado_historico
                 where evento = 'MUDANCA_ESTADO' and dados ->> 'para' = 'RESOLVIDO'
                   and ocorrido_em >= :inicio and ocorrido_em < :fim
                 group by 1
                """, inicio, fim, fuso);
    }

    private Map<LocalDate, Long> contarPorDia(String sql, Instant inicio, Instant fim, ZoneId fuso) {
        var params = new MapSqlParameterSource().addValue("inicio", inicio.atOffset(ZoneOffset.UTC))
                .addValue("fim", fim.atOffset(ZoneOffset.UTC)).addValue("fuso", fuso.getId());
        Map<LocalDate, Long> contagem = new HashMap<>();
        jdbc.query(sql, params, (RowCallbackHandler) rs -> {
            contagem.put(rs.getObject("dia", LocalDate.class), rs.getLong("quantidade"));
        });
        return contagem;
    }
}
