package com.gestaosla.backend.identidade.internal;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.gestaosla.backend.auditoria.api.NomesDeUsuarios;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class NomesDeUsuariosService implements NomesDeUsuarios {

    private final UsuarioRepository usuarios;

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, String> porSub(Collection<UUID> subs) {
        if (subs.isEmpty()) return Map.of();
        return usuarios.findBySubIn(subs).stream().collect(Collectors.toMap(Usuario::getSub, Usuario::getNome));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, String> porId(Collection<UUID> ids) {
        if (ids.isEmpty()) return Map.of();
        return usuarios.findAllById(ids).stream().collect(Collectors.toMap(Usuario::getId, Usuario::getNome));
    }
}
