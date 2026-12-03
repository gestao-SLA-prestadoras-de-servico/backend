package com.gestaosla.backend.identidade.internal;

import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.gestaosla.backend.identidade.api.TecnicosAtivosConsulta;
import com.gestaosla.backend.shared.api.Papel;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class TecnicosAtivosConsultaService implements TecnicosAtivosConsulta {

    private final UsuarioRepository usuarios;

    @Override
    @Transactional(readOnly = true)
    public List<TecnicoAtivo> listarAtivos() {
        return usuarios.findByPerfilAndAtivoTrue(Papel.TECNICO).stream()
                .map(u -> new TecnicoAtivo(u.getSub(), u.getNome()))
                .sorted(Comparator.comparing(TecnicoAtivo::nome, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(TecnicoAtivo::sub))
                .toList();
    }
}
