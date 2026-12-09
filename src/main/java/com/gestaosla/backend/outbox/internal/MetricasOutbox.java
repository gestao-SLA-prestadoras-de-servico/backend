package com.gestaosla.backend.outbox.internal;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import lombok.RequiredArgsConstructor;

/**
 * Métricas da tabela de saída (RF-64), lidas no banco (pelo índice parcial dos pendentes): ficam corretas mesmo se o
 * publicador travar. No Prometheus: {@code outbox_eventos_pendentes} e {@code outbox_pendente_mais_antigo_idade_seconds}.
 * A leitura é agendada, fora da coleta: com o banco fora, o scrape não espera o pool (e não perde as demais métricas) e
 * os dois gauges valem NaN, que dispara o alerta BackendSemBanco.
 */
@Component
@RequiredArgsConstructor
class MetricasOutbox implements MeterBinder {

    private static final Logger log = LoggerFactory.getLogger(MetricasOutbox.class);
    private final JdbcClient jdbc;
    private final Clock clock;
    private volatile double pendentes = Double.NaN;
    private volatile double idadeMaisAntigo = Double.NaN;

    @Override
    public void bindTo(MeterRegistry registro) {
        Gauge.builder("outbox.eventos.pendentes", this, m -> m.pendentes)
                .description("Eventos da tabela de saída ainda não publicados")
                .register(registro);
        Gauge.builder("outbox.pendente.mais.antigo.idade", this, m -> m.idadeMaisAntigo)
                .description("Idade do evento pendente mais antigo; 0 sem pendentes, NaN sem acesso ao banco")
                .baseUnit("seconds")
                .register(registro);
    }

    @Scheduled(fixedDelayString = "${app.metricas.atualizacao}")
    void atualizar() {
        try {
            pendentes = jdbc.sql("select count(*) from outbox_eventos where publicado_em is null").query(Long.class).single();
            idadeMaisAntigo = jdbc.sql("""
                    select coalesce(extract(epoch from (? - min(criado_em))), 0)
                    from outbox_eventos where publicado_em is null""")
                    .param(OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC))
                    .query(Double.class).single();
        } catch (RuntimeException e) {
            pendentes = Double.NaN;
            idadeMaisAntigo = Double.NaN;
            log.warn("Métricas da outbox sem leitura do banco: {}", e.getMessage());
        }
    }
}
