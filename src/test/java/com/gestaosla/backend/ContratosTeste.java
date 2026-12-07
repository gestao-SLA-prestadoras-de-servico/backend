package com.gestaosla.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class ContratosTeste {

    private ContratosTeste() {
    }

    public static void verificar(Path versionado, String conteudo) throws IOException {
        Path gerado = Path.of("target/contratos-gerados").resolve(versionado);
        Files.createDirectories(gerado.getParent());
        Files.writeString(gerado, conteudo);

        if (Boolean.getBoolean("contratos.regenerar")) {
            Files.createDirectories(versionado.getParent());
            Files.copy(gerado, versionado, StandardCopyOption.REPLACE_EXISTING);
        }

        assertThat(versionado)
                .as("Contrato versionado %s. Compare com %s ou execute make regenerar-contratos", versionado, gerado)
                .exists().hasSameTextualContentAs(gerado);
    }
}
