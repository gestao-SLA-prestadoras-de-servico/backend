package com.gestaosla.backend.relatorio.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.gestaosla.backend.cadastro.api.RazaoSocialClienteConsulta;
import com.gestaosla.backend.identidade.api.NomeTecnicoConsulta;
import com.gestaosla.backend.relatorio.internal.RelatorioSlaRepository.LinhaAgregada;

@Service
class RelatorioSlaService {

    static final String NOME_NAO_LOCALIZADO = "Nome não localizado";
    static final String SEM_TECNICO = "Sem técnico";

    private final RelatorioSlaRepository repository;
    private final RazaoSocialClienteConsulta clientes;
    private final NomeTecnicoConsulta tecnicos;

    RelatorioSlaService(RelatorioSlaRepository repository, RazaoSocialClienteConsulta clientes,
            NomeTecnicoConsulta tecnicos) {
        this.repository = repository;
        this.clientes = clientes;
        this.tecnicos = tecnicos;
    }

    /** Os nomes dos grupos já vêm resolvidos (tela, CSV e PDF usam o mesmo resultado). */
    RelatorioSlaResposta gerar(Instant inicio, Instant fim, UUID clienteId, UUID tecnicoSub) {
        List<LinhaAgregada> linhasGerais = repository.geral(inicio, fim, clienteId, tecnicoSub);
        return new RelatorioSlaResposta(
                linhasGerais.stream().map(this::metricasComTipo).toList(),
                agruparCliente(repository.porCliente(inicio, fim, clienteId, tecnicoSub)),
                agruparTecnico(repository.porTecnico(inicio, fim, clienteId, tecnicoSub)),
                linhasGerais.isEmpty() ? "Nenhuma apuração encontrada para os filtros informados." : null);
    }

    private RelogioMetricas metricasComTipo(LinhaAgregada linha) {
        return new RelogioMetricas(linha.tipo(), metricas(linha));
    }

    private Metricas metricas(LinhaAgregada l) {
        long total = l.cumpridos() + l.violados();
        BigDecimal percentual = total == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(l.cumpridos()).multiply(BigDecimal.valueOf(100))
                        .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
        return new Metricas(l.cumpridos(), l.violados(), percentual);
    }

    private List<GrupoCliente> agruparCliente(List<LinhaAgregada> linhas) {
        Map<UUID, List<RelogioMetricas>> grupos = new LinkedHashMap<>();
        linhas.forEach(l -> grupos.computeIfAbsent(l.clienteId(), id -> new ArrayList<>()).add(metricasComTipo(l)));
        Map<UUID, String> razoes = clientes.razoesSociais(new LinkedHashSet<>(grupos.keySet()));
        return grupos.entrySet().stream()
                .map(e -> new GrupoCliente(e.getKey(), razoes.getOrDefault(e.getKey(), NOME_NAO_LOCALIZADO),
                        e.getValue()))
                .toList();
    }

    /** Apuração sem técnico (tecnico_sub nulo) vira um grupo próprio, com chave nula. */
    private List<GrupoTecnico> agruparTecnico(List<LinhaAgregada> linhas) {
        Map<UUID, List<RelogioMetricas>> grupos = new LinkedHashMap<>();
        linhas.forEach(l -> grupos.computeIfAbsent(l.tecnicoSub(), id -> new ArrayList<>()).add(metricasComTipo(l)));
        Set<UUID> subs = new LinkedHashSet<>(grupos.keySet());
        subs.remove(null);
        Map<UUID, String> nomes = tecnicos.nomesTecnicos(subs);
        return grupos.entrySet().stream()
                .map(e -> new GrupoTecnico(e.getKey(),
                        e.getKey() == null ? SEM_TECNICO : nomes.getOrDefault(e.getKey(), NOME_NAO_LOCALIZADO),
                        e.getValue()))
                .toList();
    }

    record RelatorioSlaResposta(List<RelogioMetricas> geral, List<GrupoCliente> porCliente,
            List<GrupoTecnico> porTecnico, String mensagemSemResultados) {
    }

    record RelogioMetricas(String tipo, Metricas metricas) {
    }

    record GrupoCliente(UUID clienteId, String razaoSocial, List<RelogioMetricas> relogios) {
    }

    record GrupoTecnico(UUID tecnicoSub, String nome, List<RelogioMetricas> relogios) {
    }

    record Metricas(long cumpridos, long violados, BigDecimal percentual) {
    }
}
