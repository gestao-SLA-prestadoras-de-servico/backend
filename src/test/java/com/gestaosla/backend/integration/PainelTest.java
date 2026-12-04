package com.gestaosla.backend.integration;

import static com.gestaosla.backend.TokenTeste.SUB_GESTOR;
import static com.gestaosla.backend.TokenTeste.token;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.gestaosla.backend.ChamadoTeste;
import com.gestaosla.backend.RelogioMutavel;
import com.gestaosla.backend.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;

/**
 * Painel do gestor (relatorio - 03). O banco é compartilhado entre as classes de teste: nada aqui depende de contagem
 * absoluta; cada teste compara o painel antes e depois de inserir a sua massa, ou isola por técnico.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, RelogioMutavel.Configuracao.class})
class PainelTest {

    private static final Instant AGORA = Instant.parse("2026-12-03T22:00:00Z");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc mvc;
    @Autowired private RelogioMutavel relogio;

    private String gestor;

    @BeforeEach
    void setUp() {
        relogio.definir(AGORA);
        gestor = token(SUB_GESTOR, "GESTOR");
    }

    @Test
    void shouldCountOnlyOpenTicketsAndActiveViolationsAndMatchTicketQueue() throws Exception {
        String antes = painel();
        UUID cliente = ChamadoTeste.cliente(jdbc);
        UUID tecnico = tecnico("Ana Painel", true);

        UUID abertoViolado = ChamadoTeste.chamado(jdbc, cliente, "ABERTO", null);
        ChamadoTeste.chamado(jdbc, cliente, "ABERTO", null);
        UUID atribuidoViolado = ChamadoTeste.chamado(jdbc, cliente, "ATRIBUIDO", tecnico);
        UUID atribuidoNoPrazo = ChamadoTeste.chamado(jdbc, cliente, "ATRIBUIDO", tecnico);
        UUID emAtendimentoViolado = ChamadoTeste.chamado(jdbc, cliente, "EM_ATENDIMENTO", tecnico);
        UUID resolvido = ChamadoTeste.chamado(jdbc, cliente, "RESOLVIDO", tecnico);
        UUID encerrado = ChamadoTeste.chamado(jdbc, cliente, "ENCERRADO", tecnico);
        UUID cancelado = ChamadoTeste.chamado(jdbc, cliente, "CANCELADO", tecnico);

        relogio(abertoViolado, "RESPOSTA", 1, true, true);
        relogio(atribuidoViolado, "CAMPO", 1, true, true);
        relogio(atribuidoViolado, "RESOLUCAO", 1, true, true); // mesmo chamado: conta uma vez em "chamados"
        relogio(emAtendimentoViolado, "CAMPO", 1, true, true);
        relogio(atribuidoNoPrazo, "RESPOSTA", 1, true, false); // ativo, mas sem violado_em
        relogio(resolvido, "RESOLUCAO", 1, false, true); // ciclo anterior (inativo): não conta
        relogio(resolvido, "RESOLUCAO", 2, true, false); // ciclo corrente, no prazo
        relogio(encerrado, "RESOLUCAO", 1, true, true); // final: não conta
        relogio(cancelado, "CAMPO", 1, true, true); // final: não conta

        String depois = painel();

        assertThat(JsonPath.<String>read(depois, "$.geradoEm")).isEqualTo(AGORA.toString());
        assertThat(JsonPath.<List<String>>read(depois, "$.porEstado[*].estado"))
                .containsExactly("ABERTO", "ATRIBUIDO", "EM_ATENDIMENTO", "RESOLVIDO");
        assertThat(JsonPath.<List<String>>read(depois, "$.violacoes.porRelogio[*].tipo"))
                .containsExactly("RESPOSTA", "CAMPO", "RESOLUCAO");
        assertThat(delta(antes, depois, "$.porEstado[?(@.estado=='ABERTO')].quantidade")).isEqualTo(2);
        assertThat(delta(antes, depois, "$.porEstado[?(@.estado=='ATRIBUIDO')].quantidade")).isEqualTo(2);
        assertThat(delta(antes, depois, "$.porEstado[?(@.estado=='EM_ATENDIMENTO')].quantidade")).isEqualTo(1);
        assertThat(delta(antes, depois, "$.porEstado[?(@.estado=='RESOLVIDO')].quantidade")).isEqualTo(1);
        assertThat(delta(antes, depois, "$.aguardandoTriagem")).isEqualTo(2);
        assertThat(numero(depois, "$.aguardandoTriagem"))
                .isEqualTo(numero(depois, "$.porEstado[?(@.estado=='ABERTO')].quantidade"));
        assertThat(delta(antes, depois, "$.violacoes.chamados")).isEqualTo(3);
        assertThat(delta(antes, depois, "$.violacoes.porRelogio[?(@.tipo=='RESPOSTA')].quantidade")).isEqualTo(1);
        assertThat(delta(antes, depois, "$.violacoes.porRelogio[?(@.tipo=='CAMPO')].quantidade")).isEqualTo(2);
        assertThat(delta(antes, depois, "$.violacoes.porRelogio[?(@.tipo=='RESOLUCAO')].quantidade")).isEqualTo(1);

        // A fila (/api/chamados/contagem, do gestor) tem os mesmos números nos estados não finais.
        String fila = mvc.perform(get("/api/chamados/contagem").header(HttpHeaders.AUTHORIZATION, gestor))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        for (String estado : List.of("ABERTO", "ATRIBUIDO", "EM_ATENDIMENTO", "RESOLVIDO")) {
            assertThat(numero(depois, "$.porEstado[?(@.estado=='" + estado + "')].quantidade"))
                    .as(estado).isEqualTo(numero(fila, "$." + estado));
        }
    }

    @Test
    void shouldMatchTechnicianLoadWithTechnicianEndpoint() throws Exception {
        UUID cliente = ChamadoTeste.cliente(jdbc);
        UUID ana = tecnico("Ana Painel", true);
        UUID inativo = tecnico("Inativo Painel", false);
        UUID semChamados = tecnico("Zero Painel", true);
        ChamadoTeste.chamado(jdbc, cliente, "ATRIBUIDO", ana);
        ChamadoTeste.chamado(jdbc, cliente, "ATRIBUIDO", ana);
        ChamadoTeste.chamado(jdbc, cliente, "EM_ATENDIMENTO", ana);
        ChamadoTeste.chamado(jdbc, cliente, "RESOLVIDO", ana);
        ChamadoTeste.chamado(jdbc, cliente, "ENCERRADO", ana);
        ChamadoTeste.chamado(jdbc, cliente, "CANCELADO", ana);
        ChamadoTeste.chamado(jdbc, cliente, "ATRIBUIDO", inativo);

        String painel = painel();
        Map<String, Long> cargaPainel = cargaDoPainel(painel);

        assertThat(cargaPainel).containsEntry(ana.toString(), 4L).containsEntry(semChamados.toString(), 0L)
                .doesNotContainKey(inativo.toString());
        assertThat(JsonPath.<List<String>>read(painel, "$.cargaPorTecnico[?(@.tecnicoSub=='" + ana + "')].nome"))
                .containsExactly("Ana Painel");
        // Mesmos técnicos e mesmos números de GET /api/tecnicos (todas as páginas).
        assertThat(cargaPainel).isEqualTo(cargaDoEndpointTecnicos());
    }

    @Test
    void shouldMatchThirtyDayComplianceWithReportForSameInterval() throws Exception {
        String antes = painel();
        UUID cliente = ChamadoTeste.cliente(jdbc);
        UUID tecnico = tecnico("Ana Painel", true);
        Instant dentro = AGORA.minus(Duration.ofDays(5));
        apuracao(cliente, tecnico, "CAMPO", "CUMPRIDO", dentro);
        apuracao(cliente, tecnico, "CAMPO", "CUMPRIDO", dentro);
        apuracao(cliente, tecnico, "CAMPO", "VIOLADO", dentro);
        apuracao(cliente, tecnico, "RESOLUCAO", "VIOLADO", dentro);
        apuracao(cliente, tecnico, "CAMPO", "CUMPRIDO", AGORA.minus(Duration.ofDays(40))); // fora da janela

        String depois = painel();

        assertThat(JsonPath.<String>read(depois, "$.cumprimento30Dias.fim")).isEqualTo(AGORA.toString());
        assertThat(JsonPath.<String>read(depois, "$.cumprimento30Dias.inicio"))
                .isEqualTo(AGORA.minus(Duration.ofDays(30)).toString());
        String cumpridos = "$.cumprimento30Dias.relogios[?(@.tipo=='CAMPO')].metricas.cumpridos";
        String violados = "$.cumprimento30Dias.relogios[?(@.tipo=='CAMPO')].metricas.violados";
        assertThat(delta(antes, depois, cumpridos)).isEqualTo(2);
        assertThat(delta(antes, depois, violados)).isEqualTo(1);
        assertThat(delta(antes, depois, "$.cumprimento30Dias.relogios[?(@.tipo=='RESOLUCAO')].metricas.violados"))
                .isEqualTo(1);
        double esperado = numero(depois, cumpridos) * 100.0 / (numero(depois, cumpridos) + numero(depois, violados));
        assertThat(JsonPath.<List<Number>>read(depois,
                "$.cumprimento30Dias.relogios[?(@.tipo=='CAMPO')].metricas.percentual").get(0).doubleValue())
                .isCloseTo(esperado, within(0.01));

        // Os mesmos números de /api/relatorios/sla para o mesmo intervalo.
        String inicio = JsonPath.read(depois, "$.cumprimento30Dias.inicio");
        String fim = JsonPath.read(depois, "$.cumprimento30Dias.fim");
        String relatorio = mvc.perform(get("/api/relatorios/sla").param("inicio", inicio).param("fim", fim)
                        .header(HttpHeaders.AUTHORIZATION, gestor))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(JsonPath.<Object>read(depois, "$.cumprimento30Dias.relogios"))
                .isEqualTo(JsonPath.<Object>read(relatorio, "$.geral"));
    }

    /**
     * Agora: 03/12/2026 19:00 em Fortaleza (-03:00). Janela: 27/11 a 03/12, por dia local. Resolvido é cada mudança
     * de estado para RESOLVIDO no histórico.
     */
    @Test
    void shouldCountDailyReceivedAndResolutionsInLocalTimeForLastSevenDays() throws Exception {
        String antes = painel();
        UUID cliente = ChamadoTeste.cliente(jdbc);
        abertoEm(cliente, "2026-12-03T02:30:00Z"); // 02/12 23:30 local: conta em 02/12, não em 03/12
        abertoEm(cliente, "2026-12-03T12:00:00Z");
        abertoEm(cliente, "2026-11-27T03:00:00Z"); // 27/11 00:00 local: primeiro instante da janela
        abertoEm(cliente, "2026-11-27T02:59:59Z"); // 26/11 23:59:59 local: fora
        UUID reaberto = abertoEm(cliente, "2026-11-28T12:00:00Z");
        mudancaEstado(reaberto, "EM_ATENDIMENTO", "2026-12-01T12:00:00Z"); // não é resolução
        mudancaEstado(reaberto, "RESOLVIDO", "2026-12-01T13:00:00Z");
        mudancaEstado(reaberto, "RESOLVIDO", "2026-12-01T18:00:00Z"); // resolvido de novo após reabertura
        mudancaEstado(reaberto, "RESOLVIDO", "2026-11-20T12:00:00Z"); // fora da janela

        String depois = painel();

        assertThat(JsonPath.<List<String>>read(depois, "$.atividade[*].data")).containsExactly("2026-11-27",
                "2026-11-28", "2026-11-29", "2026-11-30", "2026-12-01", "2026-12-02", "2026-12-03");
        assertThat(delta(antes, depois, recebidos("2026-11-27"))).isEqualTo(1);
        assertThat(delta(antes, depois, recebidos("2026-11-28"))).isEqualTo(1);
        assertThat(delta(antes, depois, recebidos("2026-12-02"))).isEqualTo(1);
        assertThat(delta(antes, depois, recebidos("2026-12-03"))).isEqualTo(1);
        assertThat(delta(antes, depois, "$.atividade[?(@.data=='2026-12-01')].resolvidos")).isEqualTo(2);
        long totalAntes = soma(antes, "$.atividade[*].resolvidos");
        assertThat(soma(depois, "$.atividade[*].resolvidos") - totalAntes).isEqualTo(2);
        assertThat(soma(depois, "$.atividade[*].recebidos") - soma(antes, "$.atividade[*].recebidos")).isEqualTo(4);
    }

    @Test
    void shouldExposeContractFieldsToManager() throws Exception {
        mvc.perform(get("/api/painel").header(HttpHeaders.AUTHORIZATION, gestor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.geradoEm").value(AGORA.toString()))
                .andExpect(jsonPath("$.violacoes.chamados").isNumber())
                .andExpect(jsonPath("$.violacoes.porRelogio[*].tipo", contains("RESPOSTA", "CAMPO", "RESOLUCAO")))
                .andExpect(jsonPath("$.porEstado[*].estado", contains("ABERTO", "ATRIBUIDO", "EM_ATENDIMENTO", "RESOLVIDO")))
                .andExpect(jsonPath("$.aguardandoTriagem").isNumber())
                .andExpect(jsonPath("$.cargaPorTecnico").isArray())
                .andExpect(jsonPath("$.cumprimento30Dias.inicio").value(AGORA.minus(Duration.ofDays(30)).toString()))
                .andExpect(jsonPath("$.cumprimento30Dias.fim").value(AGORA.toString()))
                .andExpect(jsonPath("$.cumprimento30Dias.relogios").isArray())
                .andExpect(jsonPath("$.atividade.length()").value(7))
                .andExpect(jsonPath("$.atividade[6].data").value("2026-12-03"))
                .andExpect(jsonPath("$.atividade[0].recebidos").isNumber())
                .andExpect(jsonPath("$.atividade[0].resolvidos").isNumber());
    }

    private String painel() throws Exception {
        return mvc.perform(get("/api/painel").header(HttpHeaders.AUTHORIZATION, gestor))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private Map<String, Long> cargaDoPainel(String painel) {
        List<String> subs = JsonPath.read(painel, "$.cargaPorTecnico[*].tecnicoSub");
        List<Number> cargas = JsonPath.read(painel, "$.cargaPorTecnico[*].chamadosNaoFinalizados");
        Map<String, Long> carga = new LinkedHashMap<>();
        for (int i = 0; i < subs.size(); i++) {
            carga.put(subs.get(i), cargas.get(i).longValue());
        }
        return carga;
    }

    private Map<String, Long> cargaDoEndpointTecnicos() throws Exception {
        Map<String, Long> carga = new LinkedHashMap<>();
        int totalPaginas = 1;
        for (int pagina = 0; pagina < totalPaginas; pagina++) {
            String json = mvc.perform(get("/api/tecnicos").param("size", "100").param("page", String.valueOf(pagina))
                            .header(HttpHeaders.AUTHORIZATION, gestor))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            totalPaginas = JsonPath.<Number>read(json, "$.page.totalPages").intValue();
            List<String> subs = JsonPath.read(json, "$.content[*].sub");
            List<Number> cargas = JsonPath.read(json, "$.content[*].chamadosNaoFinalizados");
            for (int i = 0; i < subs.size(); i++) {
                carga.put(subs.get(i), cargas.get(i).longValue());
            }
        }
        return carga;
    }

    /** Valor numérico no caminho; caminho de filtro sem resultado (ex.: relógio sem apuração) vale zero. */
    private static long numero(String json, String caminho) {
        Object valor = JsonPath.read(json, caminho);
        if (valor instanceof List<?> lista) {
            return lista.isEmpty() ? 0 : ((Number) lista.get(0)).longValue();
        }
        return ((Number) valor).longValue();
    }

    private static long delta(String antes, String depois, String caminho) {
        return numero(depois, caminho) - numero(antes, caminho);
    }

    private static String recebidos(String dia) {
        return "$.atividade[?(@.data=='" + dia + "')].recebidos";
    }

    private static long soma(String json, String caminho) {
        return JsonPath.<List<Number>>read(json, caminho).stream().mapToLong(Number::longValue).sum();
    }

    private UUID abertoEm(UUID cliente, String instante) {
        UUID chamado = ChamadoTeste.chamado(jdbc, cliente, "ABERTO", null);
        jdbc.update("update chamado set aberto_em = ? where id = ?", Timestamp.from(Instant.parse(instante)), chamado);
        return chamado;
    }

    private void mudancaEstado(UUID chamado, String para, String instante) {
        jdbc.update("""
                insert into chamado_historico (id, chamado_id, evento, ocorrido_em, visivel_cliente, visivel_tecnico, dados)
                values (?, ?, 'MUDANCA_ESTADO', ?, true, true, cast(? as jsonb))""",
                UUID.randomUUID(), chamado, Timestamp.from(Instant.parse(instante)),
                "{\"de\": \"EM_ATENDIMENTO\", \"para\": \"" + para + "\"}");
    }

    private UUID tecnico(String nome, boolean ativo) {
        UUID sub = UUID.randomUUID();
        jdbc.update("""
                insert into usuario (id, created_at, updated_at, sub, nome, email, perfil, ativo, cliente_id, version)
                values (?, now(), now(), ?, ?, ?, 'TECNICO', ?, null, 0)
                """, UUID.randomUUID(), sub, nome, sub + "@flowsla.local", ativo);
        return sub;
    }

    // Violado: vence_em no passado e violado_em = vence_em (V10); no prazo: vence amanhã, sem violado_em.
    private void relogio(UUID chamado, String tipo, int ciclo, boolean ativo, boolean violado) {
        Instant venceEm = violado ? AGORA.minus(Duration.ofHours(1)) : AGORA.plus(Duration.ofDays(1));
        jdbc.update("""
                insert into relogio_sla (id, created_at, updated_at, chamado_id, tipo, ciclo, ativo, marco_inicial,
                                         prazo_minutos, vence_em, violado_em, version)
                values (?, now(), now(), ?, ?, ?, ?, ?, 60, ?, ?, 0)""",
                UUID.randomUUID(), chamado, tipo, ciclo, ativo, Timestamp.from(AGORA.minus(Duration.ofDays(2))),
                Timestamp.from(venceEm), violado ? Timestamp.from(venceEm) : null);
    }

    private void apuracao(UUID cliente, UUID tecnico, String tipo, String resultado, Instant congelada) {
        UUID chamado = ChamadoTeste.chamado(jdbc, cliente, "ENCERRADO", tecnico);
        jdbc.update("""
                insert into apuracao_sla (id, chamado_id, tipo, cliente_id, prioridade, tecnico_sub, prazo_minutos,
                    vence_em, resultado, violou_em_ciclo_anterior, congelada_em)
                values (?, ?, ?, ?, 'ALTA', ?, 60, ?, ?, false, ?)
                """, UUID.randomUUID(), chamado, tipo, cliente, tecnico, Timestamp.from(congelada), resultado,
                Timestamp.from(congelada));
    }
}
