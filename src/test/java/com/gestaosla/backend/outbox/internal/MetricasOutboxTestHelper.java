package com.gestaosla.backend.outbox.internal;

import org.springframework.context.ApplicationContext;

/** Lê o banco para os gauges de {@link MetricasOutbox} a partir de {@code integration/}; nos testes o agendamento roda a cada 1 h. */
public final class MetricasOutboxTestHelper {

    private MetricasOutboxTestHelper() {
    }

    public static void atualizar(ApplicationContext contexto) {
        contexto.getBean(MetricasOutbox.class).atualizar();
    }
}
