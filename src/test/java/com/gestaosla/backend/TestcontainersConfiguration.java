package com.gestaosla.backend;

import java.sql.SQLException;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    // O Flyway usa o mesmo DataSource, incluindo o fuso aplicado pelo Hikari.
    @Bean
    DynamicPropertyRegistrar bancoPorContexto() throws SQLException {
        var banco = PostgresTeste.provisionar();
        return registro -> {
            registro.add("spring.datasource.url", banco::url);
            registro.add("spring.datasource.username", banco::usuario);
            registro.add("spring.datasource.password", banco::senha);
        };
    }

    // O JWKS do TokenTeste no lugar do Keycloak.
    @Bean
    DynamicPropertyRegistrar jwkSetUri() {
        return registro -> registro.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", () -> TokenTeste.JWK_SET_URI);
    }

    // Todo contexto tem storage válido: o bucket é criado na subida.
    @Bean
    DynamicPropertyRegistrar minio() {
        return registro -> {
            registro.add("app.armazenamento.endpoint", MinioTeste.CONTAINER::getS3URL);
            registro.add("app.armazenamento.access-key", () -> MinioTeste.USUARIO);
            registro.add("app.armazenamento.secret-key", () -> MinioTeste.SENHA);
        };
    }
}
