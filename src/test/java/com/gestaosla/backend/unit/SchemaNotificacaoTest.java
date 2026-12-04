package com.gestaosla.backend.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.github.victools.jsonschema.generator.CustomDefinition;
import com.github.victools.jsonschema.generator.Option;
import com.github.victools.jsonschema.generator.OptionPreset;
import com.github.victools.jsonschema.generator.SchemaGenerator;
import com.github.victools.jsonschema.generator.SchemaGeneratorConfigBuilder;
import com.github.victools.jsonschema.generator.SchemaVersion;
import com.github.victools.jsonschema.module.jackson.JacksonSchemaModule;
import com.gestaosla.backend.ContratosTeste;
import com.gestaosla.backend.outbox.api.DestinatarioEmail;
import com.gestaosla.backend.outbox.api.DestinatariosInternos;
import com.gestaosla.backend.outbox.api.EventoNotificacao.Tipo;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

class SchemaNotificacaoTest {

    private static final Path PASTA = Path.of("contratos/notificacoes");
    private final JsonMapper json = JsonMapper.builder().build();

    @ParameterizedTest
    @EnumSource(Tipo.class)
    void shouldMatchVersionedSchema(Tipo tipo) throws Exception {
        String gerado = json.writerWithDefaultPrettyPrinter().writeValueAsString(gerarSchema(tipo)) + "\n";
        ContratosTeste.verificar(PASTA.resolve(nome(tipo)), gerado);
    }

    @Test
    void shouldVersionOnlySchemasForCurrentEventTypes() throws Exception {
        try (var arquivos = Files.list(PASTA)) {
            assertThat(arquivos.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".schema.json")))
                    .containsExactlyInAnyOrderElementsOf(Arrays.stream(Tipo.values()).map(SchemaNotificacaoTest::nome).toList());
        }
    }

    private static String nome(Tipo tipo) {
        return tipo.name().toLowerCase(Locale.ROOT).replace('_', '-') + ".schema.json";
    }

    /**
     * Schema do payload como a outbox o grava: os campos do record, {@code tipo} fixo e o {@code eventoId} acrescentado.
     * Todos obrigatórios e nenhum campo a mais (additionalProperties false).
     */
    private ObjectNode gerarSchema(Tipo tipo) {
        var config = new SchemaGeneratorConfigBuilder(json, SchemaVersion.DRAFT_2020_12, OptionPreset.PLAIN_JSON)
                .with(new JacksonSchemaModule())
                .with(Option.EXTRA_OPEN_API_FORMAT_VALUES, Option.FORBIDDEN_ADDITIONAL_PROPERTIES_BY_DEFAULT);
        config.forFields().withRequiredCheck(campo -> true)
                .withStringMinLengthResolver(campo -> campo.getDeclaredType().getErasedType() == String.class ? 1 : null);
        config.forTypesInGeneral().withCustomDefinitionProvider((tipoJava, contexto) -> {
            Class<?> classe = tipoJava.getErasedType();
            if (classe != DestinatariosInternos.class && classe != DestinatarioEmail.class) {
                return null;
            }
            ObjectNode lista = contexto.getGeneratorConfig().createObjectNode().put("type", "array").put("minItems", 1);
            ObjectNode item = lista.putObject("items").put("type", "string");
            if (classe == DestinatariosInternos.class) {
                item.put("format", "uuid");
                lista.put("description", "Subs do Keycloak de técnicos e gestores (RN-41)");
            } else {
                item.put("format", "email");
                lista.put("maxItems", 1).put("description", "E-mail de contato do cliente (RN-08, RN-41)");
            }
            return new CustomDefinition(lista, CustomDefinition.DefinitionType.INLINE,
                    CustomDefinition.AttributeInclusion.NO);
        });
        ObjectNode schema = new SchemaGenerator(config.build()).generateSchema(tipo.record());
        schema.put("title", tipo.name());
        ObjectNode propriedades = (ObjectNode) schema.get("properties");
        propriedades.putObject("eventoId").put("type", "string").put("format", "uuid")
                .put("description", "Identificador do evento; os consumidores descartam repetições por ele (RN-55)");
        propriedades.putObject("tipo").put("const", tipo.name());
        var obrigatorios = schema.putArray("required");
        propriedades.propertyNames().forEach(obrigatorios::add);
        return schema;
    }
}
