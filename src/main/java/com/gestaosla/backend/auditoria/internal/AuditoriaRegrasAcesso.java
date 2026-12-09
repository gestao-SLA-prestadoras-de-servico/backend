package com.gestaosla.backend.auditoria.internal;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.gestaosla.backend.shared.api.RegrasAcesso;

@Configuration(proxyBeanMethods = false)
class AuditoriaRegrasAcesso {

    @Bean
    RegrasAcesso regrasAuditoria() {
        return rotas -> rotas.requestMatchers("/api/auditoria", "/api/auditoria/**").hasRole("GESTOR");
    }
}
