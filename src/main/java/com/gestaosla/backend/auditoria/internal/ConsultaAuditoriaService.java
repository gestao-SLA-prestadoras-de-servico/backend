package com.gestaosla.backend.auditoria.internal;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import com.gestaosla.backend.auditoria.api.EntidadeAuditada;
import com.gestaosla.backend.auditoria.api.NomesDeUsuarios;
import com.gestaosla.backend.auditoria.api.ReferenciasDeChamados;
import com.gestaosla.backend.auditoria.api.ReferenciasDeChamados.ReferenciaChamado;
import com.gestaosla.backend.auditoria.internal.ConsultaAuditoria.Filtro;
import com.gestaosla.backend.auditoria.internal.ConsultaAuditoria.Linha;

import lombok.RequiredArgsConstructor;

/** Consulta da trilha (RF-40): uma página de registros com nomes e números de chamado resolvidos em lote. */
@Service
@RequiredArgsConstructor
class ConsultaAuditoriaService {

    private final ConsultaAuditoria consulta;
    private final NomesDeUsuarios usuarios;
    private final ReferenciasDeChamados chamados;

    Page<AuditoriaResponse> consultar(Filtro filtro, Pageable pagina) {
        Page<Linha> pagina1 = consulta.buscar(filtro, pagina);

        Set<UUID> subs = new HashSet<>();
        Set<UUID> usuariosAfetados = new HashSet<>();
        Set<UUID> idsChamados = new HashSet<>();
        for (Linha l : pagina1) {
            if (l.atorSub() != null) subs.add(l.atorSub());
            if (l.chamadoId() != null) idsChamados.add(l.chamadoId());
            if (l.entidadeTipo() == EntidadeAuditada.CHAMADO) idsChamados.add(l.entidadeId());
            if (l.entidadeTipo() == EntidadeAuditada.USUARIO) usuariosAfetados.add(l.entidadeId());
        }
        Map<UUID, String> nomesAtores = usuarios.porSub(subs);
        Map<UUID, String> nomesAfetados = usuarios.porId(usuariosAfetados);
        Map<UUID, ReferenciaChamado> referencias = chamados.referencias(idsChamados);

        return pagina1.map(l -> AuditoriaResponse.de(l, l.atorSub() == null ? null : nomesAtores.get(l.atorSub()), rotulo(l, nomesAfetados, referencias),
                l.chamadoId() == null ? null : referencias.get(l.chamadoId())));
    }

    // Só chamado e usuário têm rótulo legível; as demais entidades seguem sem rótulo e a tela mostra o tipo.
    private static String rotulo(Linha l, Map<UUID, String> nomesAfetados, Map<UUID, ReferenciaChamado> referencias) {
        return switch (l.entidadeTipo()) {
            case CHAMADO -> referencias.containsKey(l.entidadeId()) ? "#" + referencias.get(l.entidadeId()).numero() : null;
            case USUARIO -> nomesAfetados.get(l.entidadeId());
            default -> null;
        };
    }
}
