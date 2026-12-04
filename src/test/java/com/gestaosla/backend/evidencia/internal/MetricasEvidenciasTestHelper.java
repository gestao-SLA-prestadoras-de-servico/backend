package com.gestaosla.backend.evidencia.internal;

import org.springframework.context.ApplicationContext;

/** Lê o banco para os gauges de {@link MetricasEvidencias} a partir de {@code integration/}; nos testes o agendamento roda a cada 1 h. */
public final class MetricasEvidenciasTestHelper {

    private MetricasEvidenciasTestHelper() {
    }

    public static void atualizar(ApplicationContext contexto) {
        contexto.getBean(MetricasEvidencias.class).atualizar();
    }
}
