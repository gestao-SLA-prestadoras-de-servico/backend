package com.gestaosla.backend.evidencia.internal;

import java.util.EnumMap;
import java.util.Map;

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
 * Evidências por estado (RF-64). No Prometheus: {@code evidencias{estado="FALHA"}} etc. A contagem é agendada, fora da
 * coleta, como em MetricasOutbox: com o banco fora, o scrape não espera o pool e os gauges valem NaN.
 */
@Component
@RequiredArgsConstructor
class MetricasEvidencias implements MeterBinder {

    private static final Logger log = LoggerFactory.getLogger(MetricasEvidencias.class);
    private final JdbcClient jdbc;
    private volatile Map<EstadoEvidencia, Double> porEstado = Map.of();

    @Override
    public void bindTo(MeterRegistry registro) {
        for (EstadoEvidencia estado : EstadoEvidencia.values()) {
            Gauge.builder("evidencias", this, m -> m.porEstado.getOrDefault(estado, Double.NaN))
                    .tag("estado", estado.name())
                    .description("Evidências no estado indicado")
                    .register(registro);
        }
    }

    @Scheduled(fixedDelayString = "${app.metricas.atualizacao}")
    void atualizar() {
        try {
            var contagem = new EnumMap<EstadoEvidencia, Double>(EstadoEvidencia.class);
            for (EstadoEvidencia estado : EstadoEvidencia.values()) {
                contagem.put(estado, 0.0);
            }
            jdbc.sql("select estado, count(*) from evidencia group by estado")
                    .query((rs, i) -> contagem.put(EstadoEvidencia.valueOf(rs.getString(1)), rs.getDouble(2))).list();
            porEstado = contagem;
        } catch (RuntimeException e) {
            porEstado = Map.of();
            log.warn("Métricas das evidências sem leitura do banco: {}", e.getMessage());
        }
    }
}
