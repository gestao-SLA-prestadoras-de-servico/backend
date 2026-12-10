package com.gestaosla.backend.integration;

import static com.gestaosla.backend.TokenTeste.SUB_GESTOR;
import static com.gestaosla.backend.TokenTeste.token;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.gestaosla.backend.ChamadoTeste;
import com.gestaosla.backend.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;

/**
 * Consulta da trilha (auditoria - 02). O banco é compartilhado entre as classes de teste: cada teste usa a sua janela de
 * datas, em anos distintos, ou um ator próprio, e só olha para o que inseriu.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ConsultaAuditoriaTest {

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void shouldReturnNewestFirstAndNotRepeatOrSkipRecordsWithTheSameInstant() throws Exception {
        Instant t = Instant.parse("2031-03-01T10:00:00Z");
        UUID ator = UUID.randomUUID();
        UUID a = inserir(t.minusSeconds(60), "USUARIO", ator, "GESTOR", "CADASTRO_USUARIO", "USUARIO", UUID.randomUUID(), null);
        UUID b = inserir(t, "USUARIO", ator, "GESTOR", "CADASTRO_USUARIO", "USUARIO", UUID.randomUUID(), null);
        UUID c = inserir(t, "USUARIO", ator, "GESTOR", "CADASTRO_USUARIO", "USUARIO", UUID.randomUUID(), null);
        UUID d = inserir(t, "USUARIO", ator, "GESTOR", "CADASTRO_USUARIO", "USUARIO", UUID.randomUUID(), null);

        String pagina0 = consultar("ator=" + ator + "&size=2&page=0").andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(4)).andExpect(jsonPath("$.page.totalPages").value(2))
                .andReturn().getResponse().getContentAsString();
        String pagina1 = consultar("ator=" + ator + "&size=2&page=1").andReturn().getResponse().getContentAsString();

        List<String> ids = new java.util.ArrayList<>(JsonPath.<List<String>>read(pagina0, "$.content[*].id"));
        ids.addAll(JsonPath.<List<String>>read(pagina1, "$.content[*].id"));
        assertThat(ids).doesNotHaveDuplicates().containsExactlyInAnyOrder(a.toString(), b.toString(), c.toString(), d.toString());
        assertThat(ids.getLast()).isEqualTo(a.toString()); // o mais antigo fecha a última página
        assertThat(ids.subList(0, 3)).isSortedAccordingTo(java.util.Comparator.reverseOrder()); // empate: id decrescente
    }

    @Test
    void shouldFilterByActorSystemEntityAndOperation() throws Exception {
        Instant t = Instant.parse("2032-05-10T12:00:00Z");
        String janela = "de=" + t.minusSeconds(10) + "&ate=" + t.plusSeconds(10);
        UUID ana = UUID.randomUUID();
        UUID chamado = UUID.randomUUID();
        UUID doAtorChamado = inserir(t, "USUARIO", ana, "TECNICO", "MUDANCA_ESTADO", "CHAMADO", chamado, chamado);
        UUID doAtorEvidencia = inserir(t, "USUARIO", ana, "TECNICO", "ENVIO_EVIDENCIA", "EVIDENCIA", UUID.randomUUID(), chamado);
        UUID doSistema = inserir(t, "SISTEMA", null, null, "VALIDACAO_AUTOMATICA", "CHAMADO", chamado, chamado);
        UUID deOutro = inserir(t, "USUARIO", UUID.randomUUID(), "GESTOR", "MUDANCA_ESTADO", "CHAMADO", chamado, chamado);

        assertThat(ids(consultar(janela))).containsExactlyInAnyOrder(doAtorChamado, doAtorEvidencia, doSistema, deOutro);
        assertThat(ids(consultar(janela + "&ator=" + ana))).containsExactlyInAnyOrder(doAtorChamado, doAtorEvidencia);
        assertThat(ids(consultar(janela + "&atorTipo=SISTEMA"))).containsExactly(doSistema);
        assertThat(ids(consultar(janela + "&entidade=EVIDENCIA"))).containsExactly(doAtorEvidencia);
        assertThat(ids(consultar(janela + "&operacao=MUDANCA_ESTADO"))).containsExactlyInAnyOrder(doAtorChamado, deOutro);
        assertThat(ids(consultar(janela + "&ator=" + ana + "&operacao=MUDANCA_ESTADO&entidade=CHAMADO")))
                .containsExactly(doAtorChamado);
    }

    @Test
    void shouldIncludeBothPeriodBoundsAndLeaveOutsideRecordsOut() throws Exception {
        Instant de = Instant.parse("2033-01-10T03:00:00Z");
        Instant ate = Instant.parse("2033-01-20T02:59:59Z");
        UUID ator = UUID.randomUUID();
        UUID antes = inserir(de.minusSeconds(1), "USUARIO", ator, "GESTOR", "REABERTURA", "CHAMADO", UUID.randomUUID(), null);
        UUID noInicio = inserir(de, "USUARIO", ator, "GESTOR", "REABERTURA", "CHAMADO", UUID.randomUUID(), null);
        UUID noFim = inserir(ate, "USUARIO", ator, "GESTOR", "REABERTURA", "CHAMADO", UUID.randomUUID(), null);
        UUID depois = inserir(ate.plusSeconds(1), "USUARIO", ator, "GESTOR", "REABERTURA", "CHAMADO", UUID.randomUUID(), null);

        assertThat(ids(consultar("ator=" + ator + "&de=" + de + "&ate=" + ate))).containsExactly(noFim, noInicio);
        assertThat(ids(consultar("ator=" + ator + "&de=" + de))).containsExactly(depois, noFim, noInicio);
        assertThat(ids(consultar("ator=" + ator + "&ate=" + ate))).containsExactly(noFim, noInicio, antes);
    }

    @Test
    void shouldCapPageSizeAtOneHundred() throws Exception {
        consultar("size=500").andExpect(status().isOk()).andExpect(jsonPath("$.page.size").value(100));
    }

    @Test
    void shouldRejectInvalidParameters() throws Exception {
        consultar("de=2033-02-01T00:00:00Z&ate=2033-01-01T00:00:00Z").andExpect(status().isBadRequest());
        consultar("entidade=NAO_EXISTE").andExpect(status().isBadRequest());
        consultar("operacao=NAO_EXISTE").andExpect(status().isBadRequest());
        consultar("atorTipo=ROBO").andExpect(status().isBadRequest());
        consultar("ator=nao-e-uuid").andExpect(status().isBadRequest());
        consultar("de=ontem").andExpect(status().isBadRequest());
        consultar("size=0").andExpect(status().isBadRequest());
        consultar("page=-1").andExpect(status().isBadRequest());
    }

    @Test
    void shouldResolveActorNameChamadoAndAffectedUserWithoutExposingMissingOnes() throws Exception {
        Instant t = Instant.parse("2034-06-01T09:00:00Z");
        String janela = "de=" + t.minusSeconds(10) + "&ate=" + t.plusSeconds(10);
        UUID gestorSub = UUID.randomUUID();
        UUID afetadoId = UUID.randomUUID();
        usuario(UUID.randomUUID(), gestorSub, "Bruno Gestor", "GESTOR");
        usuario(afetadoId, UUID.randomUUID(), "Carla Tecnica", "TECNICO");
        UUID chamado = ChamadoTeste.chamado(jdbc);
        long numero = jdbc.queryForObject("select numero from chamado where id = ?", Long.class, chamado);

        UUID reabertura = inserir(t, "USUARIO", gestorSub, "GESTOR", "REABERTURA", "CHAMADO", chamado, chamado,
                "{\"justificativa\": \"Voltou a falhar\", \"de\": \"RESOLVIDO\", \"para\": \"ATRIBUIDO\"}");
        UUID cadastro = inserir(t, "USUARIO", gestorSub, "GESTOR", "CADASTRO_USUARIO", "USUARIO", afetadoId, null);
        UUID rotina = inserir(t, "SISTEMA", null, null, "VALIDACAO_AUTOMATICA", "CHAMADO", chamado, chamado);
        UUID semUsuario = inserir(t, "USUARIO", UUID.randomUUID(), "TECNICO", "MUDANCA_ESTADO", "CHAMADO", UUID.randomUUID(), null);

        String corpo = consultar(janela).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<String>read(registro(corpo, reabertura), "$.ator.nome")).isEqualTo("Bruno Gestor");
        assertThat(JsonPath.<String>read(registro(corpo, reabertura), "$.ator.perfil")).isEqualTo("GESTOR");
        assertThat(JsonPath.<String>read(registro(corpo, reabertura), "$.entidade.rotulo")).isEqualTo("#" + numero);
        assertThat(JsonPath.<Integer>read(registro(corpo, reabertura), "$.chamado.numero")).isEqualTo((int) numero);
        assertThat(JsonPath.<String>read(registro(corpo, reabertura), "$.chamado.titulo")).isEqualTo("Ar-condicionado parado");
        assertThat(JsonPath.<String>read(registro(corpo, reabertura), "$.dados.justificativa")).isEqualTo("Voltou a falhar");
        assertThat(JsonPath.<String>read(registro(corpo, reabertura), "$.dados.para")).isEqualTo("ATRIBUIDO");

        assertThat(JsonPath.<String>read(registro(corpo, cadastro), "$.entidade.rotulo")).isEqualTo("Carla Tecnica");
        assertThat(JsonPath.<Object>read(registro(corpo, cadastro), "$.chamado")).isNull();

        assertThat(JsonPath.<String>read(registro(corpo, rotina), "$.ator.tipo")).isEqualTo("SISTEMA");
        assertThat(JsonPath.<Object>read(registro(corpo, rotina), "$.ator.nome")).isNull();
        assertThat(JsonPath.<Object>read(registro(corpo, rotina), "$.ator.sub")).isNull();

        // Usuário e chamado que já não existem: o registro continua legível, sem nome nem número.
        assertThat(JsonPath.<Object>read(registro(corpo, semUsuario), "$.ator.nome")).isNull();
        assertThat(JsonPath.<Object>read(registro(corpo, semUsuario), "$.entidade.rotulo")).isNull();
    }

    @Test
    void shouldServeManagerAndRequireAuthentication() throws Exception {
        mvc.perform(get("/api/auditoria").header(HttpHeaders.AUTHORIZATION, token(SUB_GESTOR, "GESTOR")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/auditoria")).andExpect(status().isUnauthorized());
        String tecnico = ChamadoTeste.usuario(jdbc, "TECNICO", null);
        String cliente = ChamadoTeste.usuario(jdbc, "CLIENTE", ChamadoTeste.cliente(jdbc));
        for (String credencial : List.of(token(tecnico, "TECNICO"), token(cliente, "CLIENTE"))) {
            mvc.perform(get("/api/auditoria").header(HttpHeaders.AUTHORIZATION, credencial))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("ACESSO_NEGADO"));
        }
    }

    private ResultActions consultar(String query) throws Exception {
        return mvc.perform(get("/api/auditoria?" + query).header(HttpHeaders.AUTHORIZATION, token(SUB_GESTOR, "GESTOR")));
    }

    private static List<UUID> ids(ResultActions resposta) throws Exception {
        return JsonPath.<List<String>>read(resposta.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.content[*].id").stream().map(UUID::fromString).toList();
    }

    private static Object registro(String corpo, UUID id) {
        return JsonPath.<List<java.util.Map<String, Object>>>read(corpo, "$.content").stream()
                .filter(r -> id.toString().equals(r.get("id"))).findFirst().orElseThrow();
    }

    private UUID inserir(Instant em, String atorTipo, UUID atorSub, String perfil, String operacao, String entidadeTipo,
            UUID entidadeId, UUID chamadoId) {
        return inserir(em, atorTipo, atorSub, perfil, operacao, entidadeTipo, entidadeId, chamadoId, "{}");
    }

    private UUID inserir(Instant em, String atorTipo, UUID atorSub, String perfil, String operacao, String entidadeTipo,
            UUID entidadeId, UUID chamadoId, String dados) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into auditoria (id, ocorrido_em, ator_tipo, ator_sub, perfil, operacao, entidade_tipo, entidade_id,
                                       chamado_id, dados)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, cast(? as jsonb))""", id, Timestamp.from(em), atorTipo, atorSub, perfil,
                operacao, entidadeTipo, entidadeId, chamadoId, dados);
        return id;
    }

    private void usuario(UUID id, UUID sub, String nome, String perfil) {
        jdbc.update("""
                insert into usuario (id, created_at, updated_at, sub, nome, email, perfil, ativo, cliente_id, version)
                values (?, now(), now(), ?, ?, ?, ?, true, null, 0)""", id, sub, nome, sub + "@flowsla.local", perfil);
    }
}
