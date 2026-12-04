package com.gestaosla.backend.relatorio.internal;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.gestaosla.backend.cadastro.api.RazaoSocialClienteConsulta;
import com.gestaosla.backend.identidade.api.NomeTecnicoConsulta;

@Service
class RelatorioSlaExportacaoService {

    private final RelatorioSlaService relatorio;
    private final RazaoSocialClienteConsulta clientes;
    private final NomeTecnicoConsulta tecnicos;

    RelatorioSlaExportacaoService(RelatorioSlaService relatorio, RazaoSocialClienteConsulta clientes,
            NomeTecnicoConsulta tecnicos) {
        this.relatorio = relatorio;
        this.clientes = clientes;
        this.tecnicos = tecnicos;
    }

    RelatorioSlaDadosExportacao gerar(Instant inicio, Instant fim, UUID clienteId, UUID tecnicoSub) {
        var dados = relatorio.gerar(inicio, fim, clienteId, tecnicoSub);
        // Os nomes dos grupos já vêm do relatório; só o filtro que não aparece em nenhum grupo precisa de consulta.
        Map<UUID, String> razoesSociais = new HashMap<>();
        dados.porCliente().forEach(g -> razoesSociais.put(g.clienteId(), g.razaoSocial()));
        Map<UUID, String> nomesTecnicos = new HashMap<>();
        dados.porTecnico().stream().filter(g -> g.tecnicoSub() != null)
                .forEach(g -> nomesTecnicos.put(g.tecnicoSub(), g.nome()));
        if (clienteId != null && !razoesSociais.containsKey(clienteId)) {
            razoesSociais.putAll(clientes.razoesSociais(List.of(clienteId)));
        }
        if (tecnicoSub != null && !nomesTecnicos.containsKey(tecnicoSub)) {
            nomesTecnicos.putAll(tecnicos.nomesTecnicos(List.of(tecnicoSub)));
        }
        return new RelatorioSlaDadosExportacao(dados, razoesSociais, nomesTecnicos, clienteId, tecnicoSub);
    }
}
