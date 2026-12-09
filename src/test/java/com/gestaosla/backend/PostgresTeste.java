package com.gestaosla.backend;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;

import org.testcontainers.postgresql.PostgreSQLContainer;

final class PostgresTeste {

    private static final PostgreSQLContainer CONTAINER = iniciar();
    private static final AtomicInteger BANCOS = new AtomicInteger();

    private PostgresTeste() {
    }

    private static PostgreSQLContainer iniciar() {
        var postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");
        postgres.start();
        return postgres;
    }

    static Banco provisionar() throws SQLException {
        String nome = "flowsla_it_" + BANCOS.incrementAndGet();
        try (var conexao = DriverManager.getConnection(CONTAINER.getJdbcUrl(), CONTAINER.getUsername(), CONTAINER.getPassword());
                var comando = conexao.createStatement()) {
            comando.executeUpdate("CREATE DATABASE " + nome);
        }
        return new Banco(CONTAINER.getJdbcUrl().replace("/" + CONTAINER.getDatabaseName(), "/" + nome),
                CONTAINER.getUsername(), CONTAINER.getPassword());
    }

    record Banco(String url, String usuario, String senha) {
    }
}
