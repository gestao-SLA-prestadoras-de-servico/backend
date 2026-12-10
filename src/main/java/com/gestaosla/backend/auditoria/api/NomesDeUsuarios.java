package com.gestaosla.backend.auditoria.api;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Nomes dos usuários para a consulta da trilha (RF-40). Porta do auditoria implementada pelo identidade: o identidade já
 * importa o auditoria para registrar, então o caminho contrário só pode ser por inversão. Usuário sem registro local fica
 * fora do mapa.
 */
public interface NomesDeUsuarios {

    /** Nome de cada usuário, pelo {@code sub} do Keycloak (o ator do registro). */
    Map<UUID, String> porSub(Collection<UUID> subs);

    /** Nome de cada usuário, pelo id local (a entidade afetada de um registro de usuário). */
    Map<UUID, String> porId(Collection<UUID> ids);
}
