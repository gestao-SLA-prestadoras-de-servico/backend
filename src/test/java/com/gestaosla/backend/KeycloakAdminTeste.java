package com.gestaosla.backend;

import java.time.Duration;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

/** Infraestrutura da Admin API, iniciada apenas pelas integrações que a usam. */
public final class KeycloakAdminTeste {

    public static final String SEGREDO = "s3gredo-teste";
    private static final Network rede = Network.newNetwork();

    private static final GenericContainer<?> mailpit = new GenericContainer<>("axllent/mailpit:v1.27")
            .withNetwork(rede)
            .withNetworkAliases("mailpit")
            .withExposedPorts(8025);

    private static final GenericContainer<?> keycloak = new GenericContainer<>("quay.io/keycloak/keycloak:26.4")
            .withNetwork(rede)
            .withCommand("start-dev", "--import-realm")
            .withEnv("KEYCLOAK_ADMIN_CLIENT_SECRET", SEGREDO)
            .withEnv("KEYCLOAK_METRICS_CLIENT_SECRET", "metricas-teste")
            .withEnv("KEYCLOAK_GESTOR_PASSWORD", "gestor-teste")
            .withEnv("FRONTEND_URL", "http://localhost:5173")
            .withEnv("SWAGGER_URL", "http://localhost:8080")
            .withEnv("SMTP_HOST", "mailpit")
            .withEnv("SMTP_PORT", "1025")
            .withCopyFileToContainer(MountableFile.forHostPath("infra/keycloak/realm-flowsla.json"),
                    "/opt/keycloak/data/import/realm-flowsla.json")
            .withExposedPorts(8080)
            .waitingFor(Wait.forHttp("/realms/flowsla/.well-known/openid-configuration").forStatusCode(200))
            .withStartupTimeout(Duration.ofMinutes(3))
            .dependsOn(mailpit);

    static {
        keycloak.start();
    }

    private KeycloakAdminTeste() {
    }

    public static void registrar(DynamicPropertyRegistry registro) {
        registro.add("app.keycloak.admin.server-url", KeycloakAdminTeste::urlKeycloak);
        registro.add("app.keycloak.admin.client-secret", () -> SEGREDO);
        registro.add("app.keycloak.admin.read-timeout", () -> "5s");
    }

    public static String urlKeycloak() {
        return "http://" + keycloak.getHost() + ":" + keycloak.getMappedPort(8080);
    }

    public static String urlMailpit() {
        return "http://" + mailpit.getHost() + ":" + mailpit.getMappedPort(8025);
    }
}
