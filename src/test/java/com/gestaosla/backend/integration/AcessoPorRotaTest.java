package com.gestaosla.backend.integration;

import static com.gestaosla.backend.TokenTeste.SUB_GESTOR;
import static com.gestaosla.backend.TokenTeste.token;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.gestaosla.backend.TestcontainersConfiguration;
import com.gestaosla.backend.shared.api.Papel;

/**
 * As regras de papel por rota (RegrasAcesso de cada módulo) respondem antes da validação do corpo.
 * Um papel sem acesso recebe 403 mesmo com corpo malformado (D1 do teste manual).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class AcessoPorRotaTest {

    private static final String ID = UUID.randomUUID().toString();
    private static final List<Rota> SO_GESTOR = List.of(
            new Rota(HttpMethod.POST, "/api/usuarios"),
            new Rota(HttpMethod.GET, "/api/usuarios"),
            new Rota(HttpMethod.POST, "/api/usuarios/" + ID + "/inativacao"),
            new Rota(HttpMethod.GET, "/api/usuarios/" + ID + "/chamados-a-transferir"),
            new Rota(HttpMethod.GET, "/api/tecnicos"),
            new Rota(HttpMethod.GET, "/api/painel"),
            new Rota(HttpMethod.GET, "/api/auditoria"),
            new Rota(HttpMethod.GET, "/api/relatorios/sla?inicio=2026-11-01T00:00:00Z&fim=2026-11-30T23:59:59Z"),
            new Rota(HttpMethod.GET, "/api/relatorios/sla.csv?inicio=2026-11-01T00:00:00Z&fim=2026-11-30T23:59:59Z"),
            new Rota(HttpMethod.GET, "/api/relatorios/sla.pdf?inicio=2026-11-01T00:00:00Z&fim=2026-11-30T23:59:59Z"),
            new Rota(HttpMethod.POST, "/api/clientes"),
            new Rota(HttpMethod.PUT, "/api/clientes/" + ID),
            new Rota(HttpMethod.GET, "/api/clientes"),
            new Rota(HttpMethod.POST, "/api/clientes/" + ID + "/inativacao"),
            new Rota(HttpMethod.POST, "/api/contratos"),
            new Rota(HttpMethod.GET, "/api/contratos"),
            new Rota(HttpMethod.PUT, "/api/contratos/" + ID + "/politica"),
            new Rota(HttpMethod.POST, "/api/politicas"),
            new Rota(HttpMethod.GET, "/api/politicas"),
            new Rota(HttpMethod.POST, "/api/politicas/" + ID + "/versoes"),
            new Rota(HttpMethod.GET, "/api/politicas/" + ID + "/versoes"),
            new Rota(HttpMethod.PUT, "/api/chamados/" + ID + "/prioridade"),
            new Rota(HttpMethod.POST, "/api/chamados/" + ID + "/posicionamento"),
            new Rota(HttpMethod.POST, "/api/chamados/" + ID + "/atribuicao"),
            new Rota(HttpMethod.POST, "/api/chamados/" + ID + "/cancelamento"),
            new Rota(HttpMethod.PUT, "/api/chamados/" + ID + "/preferencia-notificacao"),
            new Rota(HttpMethod.DELETE, "/api/chamados/" + ID + "/preferencia-notificacao"));

    record Rota(HttpMethod metodo, String caminho) {
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    static Stream<Arguments> rotasRestritas() {
        List<Rota> soTecnico = List.of(
                new Rota(HttpMethod.POST, "/api/chamados/" + ID + "/atendimento/inicio"),
                new Rota(HttpMethod.PUT, "/api/chamados/" + ID + "/atendimento/descricao"),
                new Rota(HttpMethod.POST, "/api/chamados/" + ID + "/atendimento/conclusao"),
                new Rota(HttpMethod.POST, "/api/chamados/" + ID + "/evidencias"));
        List<Rota> soCliente = List.of(
                new Rota(HttpMethod.GET, "/api/me/contratos"),
                new Rota(HttpMethod.POST, "/api/chamados"),
                new Rota(HttpMethod.POST, "/api/chamados/" + ID + "/validacao"),
                new Rota(HttpMethod.POST, "/api/chamados/" + ID + "/reabertura"));
        return Stream.of(Arguments.of(Papel.GESTOR, SO_GESTOR),
                Arguments.of(Papel.TECNICO, soTecnico), Arguments.of(Papel.CLIENTE, soCliente));
    }

    @ParameterizedTest(name = "Rotas exclusivas de {0}")
    @MethodSource("rotasRestritas")
    void shouldDenyOtherRolesBeforeValidatingBody(Papel permitido, List<Rota> rotas) throws Exception {
        for (Papel papel : Papel.values()) {
            if (papel == permitido) {
                continue;
            }
            String credencial = token(usuario(papel.name()), papel.name());
            for (Rota rota : rotas) {
                mvc.perform(request(rota.metodo(), rota.caminho()).header(HttpHeaders.AUTHORIZATION, credencial)
                                .contentType(MediaType.APPLICATION_JSON).content("{"))
                        .andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.codigo").value("ACESSO_NEGADO"));
            }
        }
    }

    @Test
    void shouldStillValidateBodyForManager() throws Exception {
        mvc.perform(request(HttpMethod.POST, "/api/usuarios").header(HttpHeaders.AUTHORIZATION, token(SUB_GESTOR, "GESTOR"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("VALIDACAO"));
    }

    // O painel é só do gestor: 200 para ele, 401 sem token (TECNICO e CLIENTE recebem 403 em SO_GESTOR).
    @Test
    void shouldServePanelToManagerAndRequireAuthentication() throws Exception {
        mvc.perform(get("/api/painel").header(HttpHeaders.AUTHORIZATION, token(SUB_GESTOR, "GESTOR")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/painel")).andExpect(status().isUnauthorized());
    }

    // As consultas de chamado aceitam os três perfis; quem não tem nenhum deles recebe 403.
    @Test
    void shouldDenyChamadoQueriesToTokenWithoutKnownRole() throws Exception {
        for (String caminho : List.of("/api/chamados", "/api/chamados/contagem", "/api/chamados/" + ID,
                "/api/chamados/" + ID + "/historico", "/api/chamados/" + ID + "/sla")) {
            mvc.perform(get(caminho).header(HttpHeaders.AUTHORIZATION, token(SUB_GESTOR))).andExpect(status().isForbidden());
        }
    }

    @ParameterizedTest
    @EnumSource(Papel.class)
    void shouldKeepCurrentUserOpenToAnyProfile(Papel papel) throws Exception {
        mvc.perform(get("/api/usuarios/me").header(HttpHeaders.AUTHORIZATION, token(usuario(papel.name()), papel.name())))
                .andExpect(status().isOk());
    }

    private String usuario(String papel) {
        UUID sub = UUID.randomUUID();
        jdbc.update("""
                insert into usuario (id, created_at, updated_at, sub, nome, email, perfil, ativo)
                values (?, now(), now(), ?, 'Teste', ?, ?, true)""", UUID.randomUUID(), sub, sub + "@x.local", papel);
        return sub.toString();
    }
}
