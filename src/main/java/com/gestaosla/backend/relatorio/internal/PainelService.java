package com.gestaosla.backend.relatorio.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.gestaosla.backend.chamado.api.EstadoChamado;
import com.gestaosla.backend.identidade.api.ChamadosDoTecnico;
import com.gestaosla.backend.identidade.api.TecnicosAtivosConsulta;
import com.gestaosla.backend.relatorio.internal.RelatorioSlaService.RelogioMetricas;
import com.gestaosla.backend.sla.api.TipoRelogio;

/** Painel do gestor (relatorio - 03): números agregados da fila e do cumprimento dos últimos 30 dias. */
@Service
class PainelService {

    private static final Duration JANELA_CUMPRIMENTO = Duration.ofDays(30);
    private static final int DIAS_ATIVIDADE = 7;
    // Não finais, na ordem do enum: ABERTO, ATRIBUIDO, EM_ATENDIMENTO, RESOLVIDO.
    private static final List<EstadoChamado> NAO_FINAIS = Arrays.stream(EstadoChamado.values())
            .filter(estado -> !estado.finalizado()).toList();

    private final PainelRepository repository;
    private final RelatorioSlaService relatorio;
    private final TecnicosAtivosConsulta tecnicos;
    private final ChamadosDoTecnico chamadosDoTecnico; // Mesma porta de GET /api/tecnicos: números idênticos.
    private final Clock clock;

    PainelService(PainelRepository repository, RelatorioSlaService relatorio, TecnicosAtivosConsulta tecnicos,
            ChamadosDoTecnico chamadosDoTecnico, Clock clock) {
        this.repository = repository;
        this.relatorio = relatorio;
        this.tecnicos = tecnicos;
        this.chamadosDoTecnico = chamadosDoTecnico;
        this.clock = clock;
    }

    PainelResposta gerar() {
        Instant agora = clock.instant();
        List<String> estados = NAO_FINAIS.stream().map(Enum::name).toList();

        Map<String, Long> porEstado = repository.contarPorEstado(estados);
        Map<String, Long> violadosPorTipo = repository.contarViolacoesPorRelogio(estados);

        return new PainelResposta(agora,
                new Violacoes(repository.contarChamadosComViolacao(estados),
                        Arrays.stream(TipoRelogio.values())
                                .map(tipo -> new ViolacaoRelogio(tipo.name(), violadosPorTipo.getOrDefault(tipo.name(), 0L)))
                                .toList()),
                NAO_FINAIS.stream()
                        .map(estado -> new ContagemEstado(estado, porEstado.getOrDefault(estado.name(), 0L))).toList(),
                porEstado.getOrDefault(EstadoChamado.ABERTO.name(), 0L),
                tecnicos.listarAtivos().stream().map(t -> new CargaTecnico(t.sub(), t.nome(),
                        chamadosDoTecnico.contarNaoFinalizados(t.sub()))).toList(),
                cumprimento(agora), atividade(agora));
    }

    /** Últimos 7 dias até hoje, no fuso da aplicação; dia sem movimento vem com zero. */
    private List<AtividadeDia> atividade(Instant agora) {
        ZoneId fuso = clock.getZone();
        LocalDate hoje = LocalDate.ofInstant(agora, fuso);
        LocalDate primeiro = hoje.minusDays(DIAS_ATIVIDADE - 1);
        Instant inicio = primeiro.atStartOfDay(fuso).toInstant();
        Instant fim = hoje.plusDays(1).atStartOfDay(fuso).toInstant();
        Map<LocalDate, Long> recebidos = repository.contarAberturasPorDia(inicio, fim, fuso);
        Map<LocalDate, Long> resolvidos = repository.contarResolucoesPorDia(inicio, fim, fuso);
        return primeiro.datesUntil(hoje.plusDays(1))
                .map(dia -> new AtividadeDia(dia, recebidos.getOrDefault(dia, 0L), resolvidos.getOrDefault(dia, 0L)))
                .toList();
    }

    private Cumprimento30Dias cumprimento(Instant fim) {
        Instant inicio = fim.minus(JANELA_CUMPRIMENTO);
        return new Cumprimento30Dias(inicio, fim, relatorio.gerar(inicio, fim, null, null).geral());
    }

    record PainelResposta(Instant geradoEm, Violacoes violacoes, List<ContagemEstado> porEstado, long aguardandoTriagem,
            List<CargaTecnico> cargaPorTecnico, Cumprimento30Dias cumprimento30Dias, List<AtividadeDia> atividade) {
    }

    /** Chamados abertos (recebidos) e resoluções do técnico no dia. */
    record AtividadeDia(LocalDate data, long recebidos, long resolvidos) {
    }

    record Violacoes(long chamados, List<ViolacaoRelogio> porRelogio) {
    }

    record ViolacaoRelogio(String tipo, long quantidade) {
    }

    record ContagemEstado(EstadoChamado estado, long quantidade) {
    }

    record CargaTecnico(UUID tecnicoSub, String nome, long chamadosNaoFinalizados) {
    }

    record Cumprimento30Dias(Instant inicio, Instant fim, List<RelogioMetricas> relogios) {
    }
}
