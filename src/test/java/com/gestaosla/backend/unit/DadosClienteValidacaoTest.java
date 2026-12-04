package com.gestaosla.backend.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.gestaosla.backend.cadastro.internal.DadosCliente;
import com.gestaosla.backend.cadastro.internal.Endereco;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

class DadosClienteValidacaoTest {

    private static final Validator validador = Validation.buildDefaultValidatorFactory().getValidator();
    private static final Endereco ENDERECO = new Endereco("Av. Santos Dumont", "1500", null, "Aldeota", "Fortaleza", "CE", "60150160");

    @Test
    void shouldAcceptCompleteClient() {
        assertThat(invalidos(new DadosCliente("Refrigeração Norte Ltda", "contato@norte.com.br", ENDERECO))).isEmpty();
    }

    static Stream<Arguments> dadosInvalidos() {
        Endereco enderecoInvalido = new Endereco("Rua A", "10", null, "Centro", "Fortaleza", "ce", "60150-160");
        return Stream.of(
                Arguments.of(new DadosCliente("Cliente", "contato.norte.com.br", ENDERECO), Set.of("emailContato")),
                Arguments.of(new DadosCliente(" ", "contato@norte.com.br", null), Set.of("razaoSocial", "endereco")),
                Arguments.of(new DadosCliente("Cliente", "a@b.com", enderecoInvalido), Set.of("endereco.uf", "endereco.cep")));
    }

    @ParameterizedTest
    @MethodSource("dadosInvalidos")
    void shouldReportInvalidClientFields(DadosCliente dados, Set<String> campos) {
        assertThat(invalidos(dados)).containsExactlyInAnyOrderElementsOf(campos);
    }

    private static Set<String> invalidos(DadosCliente dados) {
        return validador.validate(dados).stream().map(ConstraintViolation::getPropertyPath).map(Object::toString)
                .collect(java.util.stream.Collectors.toSet());
    }
}
