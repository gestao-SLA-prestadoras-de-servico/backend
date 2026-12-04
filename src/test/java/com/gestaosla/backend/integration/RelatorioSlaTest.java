package com.gestaosla.backend.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static com.gestaosla.backend.TokenTeste.SUB_GESTOR;
import static com.gestaosla.backend.TokenTeste.token;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.gestaosla.backend.TestcontainersConfiguration;
import com.gestaosla.backend.ChamadoTeste;
import com.gestaosla.backend.relatorio.internal.RelatorioSlaTestHelper;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class RelatorioSlaTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ApplicationContext contexto;
    @Autowired private MockMvc mvc;

    private RelatorioSlaTestHelper relatorio;

    @BeforeEach
    void setUp() {
        relatorio = new RelatorioSlaTestHelper(contexto);
    }

    @Test
    void shouldAggregateFrozenAssessmentsAndApplyFilters() {
        UUID clienteA = cliente();
        UUID clienteB = cliente();
        UUID tecnico = UUID.randomUUID();
        Instant congelada = instanteUnico();
        apuracao(clienteA, tecnico, "RESPOSTA", "CUMPRIDO", congelada);
        apuracao(clienteA, tecnico, "CAMPO", "CUMPRIDO", congelada);
        apuracao(clienteA, tecnico, "RESOLUCAO", "VIOLADO", congelada);
        apuracao(clienteB, UUID.randomUUID(), "RESPOSTA", "VIOLADO", congelada);
        UUID cancelado = ChamadoTeste.chamado(jdbc, clienteA, "CANCELADO", tecnico);
        assertThat(jdbc.queryForObject("select count(*) from apuracao_sla where chamado_id = ?", Long.class, cancelado))
                .isZero();

        var geral = relatorio.gerar(congelada, congelada, null, null);
        var resposta = geral.geral().stream().filter(r -> r.tipo().equals("RESPOSTA")).findFirst().orElseThrow();
        assertThat(resposta.metricas().cumpridos()).isEqualTo(1);
        assertThat(resposta.metricas().violados()).isEqualTo(1);
        assertThat(resposta.metricas().percentual()).isEqualByComparingTo(new BigDecimal("50.00"));
        assertThat(geral.porCliente()).hasSize(2);
        assertThat(geral.porTecnico()).allSatisfy(g -> assertThat(g.relogios()).noneMatch(r -> r.tipo().equals("RESPOSTA")));

        var filtrado = relatorio.gerar(congelada, congelada, clienteA, tecnico);
        // Com filtro de técnico, o geral não traz RESPOSTA (obrigação do gestor).
        assertThat(filtrado.geral()).extracting("tipo").containsExactlyInAnyOrder("CAMPO", "RESOLUCAO");
        assertThat(filtrado.porCliente()).extracting("clienteId").containsExactly(clienteA);
        assertThat(filtrado.porTecnico()).extracting("tecnicoSub").containsExactly(tecnico);
    }

    @Test
    void shouldServeReportToManagerAndRejectInvalidPeriod() throws Exception {
        Instant congelada = Instant.parse("2026-11-18T12:00:00Z");
        UUID cliente = cliente();
        apuracao(cliente, UUID.randomUUID(), "CAMPO", "CUMPRIDO", congelada);
        String gestor = token(SUB_GESTOR, "GESTOR");

        mvc.perform(get("/api/relatorios/sla").param("inicio", congelada.toString()).param("fim", congelada.toString())
                        .param("clienteId", cliente.toString())
                        .header(HttpHeaders.AUTHORIZATION, gestor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.geral[0].tipo").value("CAMPO"))
                .andExpect(jsonPath("$.geral[0].metricas.cumpridos").value(1));

        mvc.perform(get("/api/relatorios/sla").param("inicio", "2026-11-19T12:00:00Z")
                        .param("fim", congelada.toString()).header(HttpHeaders.AUTHORIZATION, gestor))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldExportCsvWithExcelEncodingAndSameFilteredNumbersAsScreen() throws Exception {
        Instant congelada = Instant.parse("2026-11-18T12:00:00Z");
        UUID cliente = cliente();
        UUID tecnico = tecnico("Ana Técnica");
        apuracao(cliente, tecnico, "CAMPO", "CUMPRIDO", congelada);
        apuracao(cliente, tecnico, "RESOLUCAO", "VIOLADO", congelada);
        String gestor = token(SUB_GESTOR, "GESTOR");

        var tela = mvc.perform(get("/api/relatorios/sla").param("inicio", congelada.toString())
                        .param("fim", congelada.toString()).param("clienteId", cliente.toString())
                        .param("tecnicoSub", tecnico.toString()).header(HttpHeaders.AUTHORIZATION, gestor))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        MvcResult resposta = mvc.perform(get("/api/relatorios/sla.csv").param("inicio", congelada.toString())
                        .param("fim", congelada.toString()).param("clienteId", cliente.toString())
                        .param("tecnicoSub", tecnico.toString()).header(HttpHeaders.AUTHORIZATION, gestor)
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173"))
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.containsString("relatorio-sla_2026-11-18_a_2026-11-18.csv")))
                // O front (outra origem) só lê o nome do arquivo se o cabeçalho for exposto pelo CORS.
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                        org.hamcrest.Matchers.containsString(HttpHeaders.CONTENT_DISPOSITION)))
                .andReturn();
        byte[] bytes = resposta.getResponse().getContentAsByteArray();
        String csv = new String(bytes, StandardCharsets.UTF_8);
        assertThat(bytes).startsWith((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
        assertThat(resposta.getResponse().getContentType()).contains("text/csv").contains("charset=UTF-8");
        assertThat(csv).contains("Seção;Cliente;Cliente UUID;Técnico;Técnico UUID;Relógio;Cumpridos;Violados;Percentual")
                .contains("geral;;;;;CAMPO;1;0;100,00")
                .contains("cliente;Relatório;" + cliente + ";;;CAMPO;1;0;100,00")
                .contains("tecnico;;;Ana Técnica;" + tecnico + ";CAMPO;1;0;100,00")
                .contains("RESOLUCAO;0;1;0,00");
        assertThat(tela).contains("\"cumpridos\":1", "\"violados\":1", "\"percentual\":100.00");
    }

    @Test
    void shouldExportPdfWithFiltersGenerationAndAllReportSections() throws Exception {
        Instant congelada = Instant.parse("2026-11-18T12:00:00Z");
        UUID cliente = cliente();
        UUID tecnico = tecnico("Ana Técnica");
        apuracao(cliente, tecnico, "CAMPO", "CUMPRIDO", congelada);
        // Técnico sem cadastro fica fora: o filtro tecnicoSub=Ana o exclui (nome não localizado: shouldReturnNamesInJson).
        String gestor = token(SUB_GESTOR, "GESTOR");

        MvcResult resposta = mvc.perform(get("/api/relatorios/sla.pdf").param("inicio", congelada.toString())
                        .param("fim", congelada.toString()).param("clienteId", cliente.toString())
                        .param("tecnicoSub", tecnico.toString()).header(HttpHeaders.AUTHORIZATION, gestor))
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.containsString("relatorio-sla_2026-11-18_a_2026-11-18.pdf")))
                .andReturn();
        byte[] bytes = resposta.getResponse().getContentAsByteArray();
        assertThat(resposta.getResponse().getContentType()).isEqualTo("application/pdf");
        assertThat(bytes).startsWith("%PDF".getBytes(StandardCharsets.US_ASCII));
        try (PdfReader leitor = new PdfReader(bytes)) {
            String texto = new PdfTextExtractor(leitor).getTextFromPage(1);
            assertThat(texto).contains("Relatório de cumprimento de SLA", "Chamados encerrados no período:", "Cliente: Relatório",
                    cliente.toString(), "Técnico: Ana Técnica", tecnico.toString(), "Gerado em:", "Resultado geral", "Por cliente", "Por técnico",
                    "CAMPO", "100,00%", "Cumpridos", "Violados").doesNotContain("100.00%");
        }
    }

    /**
     * Massa calculada à mão (C = CUMPRIDO, V = VIOLADO), 6 chamados encerrados no mesmo mês. O banco é compartilhado
     * entre os testes: março de 2031 só é usado aqui, então o geral sem filtro enxerga apenas esta massa.
     *
     * <pre>
     * Chamado Cliente Técnico Resposta Campo Resolução
     * 1       A       T1      C        C     C
     * 2       A       T1      V        C     V
     * 3       A       T2      C        V     V
     * 4       B       T2      C        C     C
     * 5       B       T2      C        C     V
     * 6       B       T1      V        V     C
     * </pre>
     */
    @Test
    void shouldComputeHandCalculatedNumbersByGeneralClientAndTechnician() {
        Instant congelada = Instant.parse("2031-03-10T12:00:00Z");
        Instant inicio = Instant.parse("2031-03-01T00:00:00Z");
        Instant fim = Instant.parse("2031-03-31T23:59:59Z");
        UUID clienteA = cliente();
        UUID clienteB = cliente();
        UUID t1 = tecnico("Técnico T1");
        UUID t2 = tecnico("Técnico T2");
        encerrado(clienteA, t1, congelada, "CUMPRIDO", "CUMPRIDO", "CUMPRIDO");
        encerrado(clienteA, t1, congelada, "VIOLADO", "CUMPRIDO", "VIOLADO");
        encerrado(clienteA, t2, congelada, "CUMPRIDO", "VIOLADO", "VIOLADO");
        encerrado(clienteB, t2, congelada, "CUMPRIDO", "CUMPRIDO", "CUMPRIDO");
        encerrado(clienteB, t2, congelada, "CUMPRIDO", "CUMPRIDO", "VIOLADO");
        encerrado(clienteB, t1, congelada, "VIOLADO", "VIOLADO", "CUMPRIDO");
        // Não altera nada: apuração do mês anterior e chamado cancelado (sem apuração, RN-19).
        encerrado(clienteA, t1, Instant.parse("2031-02-15T12:00:00Z"), "VIOLADO", "VIOLADO", "VIOLADO");
        UUID cancelado = ChamadoTeste.chamado(jdbc, clienteA, "CANCELADO", t1);
        assertThat(jdbc.queryForObject("select count(*) from apuracao_sla where chamado_id = ?", Long.class, cancelado))
                .isZero();

        var resultado = relatorio.gerar(inicio, fim, null, null);

        assertThat(percentual(resultado.geral(), "RESPOSTA")).isEqualByComparingTo("66.67");
        assertThat(percentual(resultado.geral(), "CAMPO")).isEqualByComparingTo("66.67");
        assertThat(percentual(resultado.geral(), "RESOLUCAO")).isEqualByComparingTo("50.00");
        assertThat(resultado.porCliente()).hasSize(2);
        var a = resultado.porCliente().stream().filter(g -> g.clienteId().equals(clienteA)).findFirst().orElseThrow();
        var b = resultado.porCliente().stream().filter(g -> g.clienteId().equals(clienteB)).findFirst().orElseThrow();
        assertThat(percentual(a.relogios(), "RESPOSTA")).isEqualByComparingTo("66.67");
        assertThat(percentual(a.relogios(), "CAMPO")).isEqualByComparingTo("66.67");
        assertThat(percentual(a.relogios(), "RESOLUCAO")).isEqualByComparingTo("33.33");
        assertThat(percentual(b.relogios(), "RESPOSTA")).isEqualByComparingTo("66.67");
        assertThat(percentual(b.relogios(), "CAMPO")).isEqualByComparingTo("66.67");
        assertThat(percentual(b.relogios(), "RESOLUCAO")).isEqualByComparingTo("66.67");
        assertThat(resultado.porTecnico()).hasSize(2);
        var g1 = resultado.porTecnico().stream().filter(g -> t1.equals(g.tecnicoSub())).findFirst().orElseThrow();
        var g2 = resultado.porTecnico().stream().filter(g -> t2.equals(g.tecnicoSub())).findFirst().orElseThrow();
        assertThat(g1.relogios()).noneMatch(r -> r.tipo().equals("RESPOSTA"));
        assertThat(g2.relogios()).noneMatch(r -> r.tipo().equals("RESPOSTA"));
        assertThat(percentual(g1.relogios(), "CAMPO")).isEqualByComparingTo("66.67");
        assertThat(percentual(g1.relogios(), "RESOLUCAO")).isEqualByComparingTo("66.67");
        assertThat(percentual(g2.relogios(), "CAMPO")).isEqualByComparingTo("66.67");
        assertThat(percentual(g2.relogios(), "RESOLUCAO")).isEqualByComparingTo("33.33");
    }

    @Test
    void shouldIncludeAssessmentFrozenInLocalTimeBeforeEndOfPeriodBoundary() {
        UUID cliente = cliente();
        UUID tecnico = UUID.randomUUID();
        // 30/09 23:30 em -03:00 é 01/10 02:30 UTC: está dentro do período de setembro em -03:00.
        Instant dentro = OffsetDateTime.parse("2026-09-30T23:30:00-03:00").toInstant();
        Instant fora = OffsetDateTime.parse("2026-10-01T00:30:00-03:00").toInstant();
        apuracao(cliente, tecnico, "CAMPO", "CUMPRIDO", dentro);
        apuracao(cliente, tecnico, "CAMPO", "VIOLADO", fora);

        var resultado = relatorio.gerar(OffsetDateTime.parse("2026-09-01T00:00:00-03:00").toInstant(),
                OffsetDateTime.parse("2026-09-30T23:59:59-03:00").toInstant(), cliente, null);

        assertThat(resultado.geral()).hasSize(1);
        assertThat(resultado.geral().get(0).metricas().cumpridos()).isEqualTo(1);
        assertThat(resultado.geral().get(0).metricas().violados()).isZero();
    }

    @Test
    void shouldLeaveRespostaOutOfGeneralAndClientsWhenFilteringByTechnicianInJsonAndCsv() throws Exception {
        Instant congelada = instanteUnico();
        UUID cliente = cliente();
        UUID tecnico = tecnico("Ana Técnica");
        encerrado(cliente, tecnico, congelada, "CUMPRIDO", "CUMPRIDO", "VIOLADO");
        String gestor = token(SUB_GESTOR, "GESTOR");

        mvc.perform(get("/api/relatorios/sla").param("inicio", congelada.toString()).param("fim", congelada.toString())
                        .param("clienteId", cliente.toString()).param("tecnicoSub", tecnico.toString())
                        .header(HttpHeaders.AUTHORIZATION, gestor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.geral[?(@.tipo == 'RESPOSTA')]").isEmpty())
                .andExpect(jsonPath("$.geral[*].tipo").value(containsInAnyOrder("CAMPO", "RESOLUCAO")))
                .andExpect(jsonPath("$.porCliente[0].relogios[*].tipo").value(containsInAnyOrder("CAMPO", "RESOLUCAO")));
        String csv = mvc.perform(get("/api/relatorios/sla.csv").param("inicio", congelada.toString())
                        .param("fim", congelada.toString()).param("clienteId", cliente.toString())
                        .param("tecnicoSub", tecnico.toString()).header(HttpHeaders.AUTHORIZATION, gestor))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains("geral;;;;;CAMPO;1;0;100,00").doesNotContain("geral;;;;;RESPOSTA")
                .doesNotContain(";RESPOSTA;");

        // Sem filtro de técnico, nada muda: RESPOSTA continua no geral.
        var semFiltro = relatorio.gerar(congelada, congelada, cliente, null);
        assertThat(semFiltro.geral()).extracting("tipo").containsExactlyInAnyOrder("RESPOSTA", "CAMPO", "RESOLUCAO");
        assertThat(semFiltro.porCliente().get(0).relogios()).extracting("tipo")
                .containsExactlyInAnyOrder("RESPOSTA", "CAMPO", "RESOLUCAO");
    }

    @Test
    void shouldReturnNamesInJson() throws Exception {
        Instant congelada = instanteUnico();
        UUID cliente = cliente();
        UUID tecnico = tecnico("Ana Técnica");
        UUID semCadastro = UUID.randomUUID();
        apuracao(cliente, tecnico, "CAMPO", "CUMPRIDO", congelada);
        apuracao(cliente, semCadastro, "CAMPO", "CUMPRIDO", congelada);

        mvc.perform(get("/api/relatorios/sla").param("inicio", congelada.toString()).param("fim", congelada.toString())
                        .param("clienteId", cliente.toString())
                        .header(HttpHeaders.AUTHORIZATION, token(SUB_GESTOR, "GESTOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.porCliente[0].clienteId").value(cliente.toString()))
                .andExpect(jsonPath("$.porCliente[0].razaoSocial").value("Relatório"))
                .andExpect(jsonPath("$.porTecnico[*].nome").value(containsInAnyOrder("Ana Técnica", "Nome não localizado")))
                .andExpect(jsonPath("$.porTecnico[?(@.tecnicoSub == '" + tecnico + "')].nome").value("Ana Técnica"));
    }

    @Test
    void shouldGroupAssessmentWithoutTechnicianAndKeepExportsWorking() throws Exception {
        Instant congelada = instanteUnico();
        UUID cliente = cliente();
        apuracao(cliente, null, "CAMPO", "CUMPRIDO", congelada);
        apuracao(cliente, null, "RESOLUCAO", "VIOLADO", congelada);
        String gestor = token(SUB_GESTOR, "GESTOR");

        mvc.perform(get("/api/relatorios/sla").param("inicio", congelada.toString()).param("fim", congelada.toString())
                        .param("clienteId", cliente.toString()).header(HttpHeaders.AUTHORIZATION, gestor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.porTecnico.length()").value(1))
                .andExpect(jsonPath("$.porTecnico[0].tecnicoSub").value(nullValue()))
                .andExpect(jsonPath("$.porTecnico[0].nome").value("Sem técnico"))
                .andExpect(jsonPath("$.porTecnico[0].relogios.length()").value(2));

        String csv = mvc.perform(get("/api/relatorios/sla.csv").param("inicio", congelada.toString())
                        .param("fim", congelada.toString()).param("clienteId", cliente.toString())
                        .header(HttpHeaders.AUTHORIZATION, gestor))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains("tecnico;;;Sem técnico;;CAMPO;1;0;100,00");

        byte[] pdf = mvc.perform(get("/api/relatorios/sla.pdf").param("inicio", congelada.toString())
                        .param("fim", congelada.toString()).param("clienteId", cliente.toString())
                        .header(HttpHeaders.AUTHORIZATION, gestor))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (PdfReader leitor = new PdfReader(pdf)) {
            String texto = new PdfTextExtractor(leitor).getTextFromPage(1);
            assertThat(texto).contains("Sem técnico").doesNotContain("UUID: null");
        }
    }

    @Test
    void shouldRequireAuthenticationForReport() throws Exception {
        mvc.perform(get("/api/relatorios/sla").param("inicio", "2026-11-18T00:00:00Z")
                        .param("fim", "2026-11-18T23:59:59Z"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldReturnFriendlyEmptyResult() {
        var resultado = relatorio.gerar(Instant.parse("2020-01-01T00:00:00Z"), Instant.parse("2020-01-02T00:00:00Z"),
                null, null);
        assertThat(resultado.geral()).isEmpty();
        assertThat(resultado.mensagemSemResultados()).contains("Nenhuma apuração encontrada");
    }

    private UUID cliente() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into cliente (id, created_at, updated_at, razao_social, email_contato, logradouro, numero,
                    bairro, cidade, uf, cep, ativo, version)
                values (?, now(), now(), 'Relatório', 'r@x.com', 'Rua A', '1', 'Centro', 'Fortaleza', 'CE', '60000000', true, 0)
                """, id);
        return id;
    }

    private UUID tecnico(String nome) {
        UUID sub = UUID.randomUUID();
        jdbc.update("""
                insert into usuario (id, created_at, updated_at, sub, nome, email, perfil, ativo, cliente_id, version)
                values (?, now(), now(), ?, ?, ?, 'TECNICO', true, null, 0)
                """, UUID.randomUUID(), sub, nome, sub + "@flowsla.local");
        return sub;
    }

    private Instant instanteUnico() {
        long variacao = UUID.randomUUID().getMostSignificantBits() & 0xFFFFF;
        return Instant.ofEpochMilli(1_700_000_000_000L + variacao);
    }

    private BigDecimal percentual(List<RelatorioSlaTestHelper.RelogioMetricas> relogios, String tipo) {
        return relogios.stream().filter(r -> r.tipo().equals(tipo)).findFirst().orElseThrow().metricas().percentual();
    }

    /** Chamado encerrado com as três apurações (uma por relógio). */
    private void encerrado(UUID cliente, UUID tecnico, Instant congelada, String resposta, String campo,
            String resolucao) {
        UUID chamado = ChamadoTeste.chamado(jdbc, cliente, "ENCERRADO", tecnico);
        apuracao(chamado, cliente, tecnico, "RESPOSTA", resposta, congelada);
        apuracao(chamado, cliente, tecnico, "CAMPO", campo, congelada);
        apuracao(chamado, cliente, tecnico, "RESOLUCAO", resolucao, congelada);
    }

    private void apuracao(UUID cliente, UUID tecnico, String tipo, String resultado, Instant congelada) {
        apuracao(ChamadoTeste.chamado(jdbc, cliente, "ENCERRADO", tecnico), cliente, tecnico, tipo, resultado, congelada);
    }

    private void apuracao(UUID chamado, UUID cliente, UUID tecnico, String tipo, String resultado, Instant congelada) {
        jdbc.update("""
                insert into apuracao_sla (id, chamado_id, tipo, cliente_id, prioridade, tecnico_sub, prazo_minutos,
                    vence_em, resultado, violou_em_ciclo_anterior, congelada_em)
                values (?, ?, ?, ?, 'ALTA', ?, 60, ?, ?, false, ?)
                """, UUID.randomUUID(), chamado, tipo, cliente, tecnico, Timestamp.from(congelada), resultado,
                Timestamp.from(congelada));
    }
}
