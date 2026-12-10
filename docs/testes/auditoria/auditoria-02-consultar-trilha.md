# Testes — [auditoria - 02] Consultar a trilha de auditoria

> Executados em 09/12/2026, na branch `develop` (alterações ainda não commitadas). Suíte Maven com Testcontainers, com a JVM em outro fuso (`TZ=UTC`).

## Resultados

| # | O que foi testado | Como | Resultado esperado | Resultado obtido | Status |
| --- | --- | --- | --- | --- | --- |
| 1 | Suíte completa | `TZ=UTC ./mvnw clean test` | tudo passa | 577 testes, 0 falhas, 0 erros | ✅ |
| 2 | Ordem e paginação | `ConsultaAuditoriaTest.shouldReturnNewestFirstAndNotRepeatOrSkipRecordsWithTheSameInstant` (4 registros, 3 no mesmo instante, `size=2`) | mais recente primeiro, sem repetir nem faltar entre as páginas, `totalElements` = 4 | passou | ✅ |
| 3 | Filtros | `shouldFilterByActorSystemEntityAndOperation` | `ator`, `atorTipo=SISTEMA`, `entidade`, `operacao` e a combinação devolvem só o esperado | passou | ✅ |
| 4 | Período | `shouldIncludeBothPeriodBoundsAndLeaveOutsideRecordsOut` | `de` e `ate` inclusivos; um segundo antes e depois fica de fora; só `de` e só `ate` | passou | ✅ |
| 5 | Limite de página | `shouldCapPageSizeAtOneHundred` (`size=500`) | `page.size = 100` | passou | ✅ |
| 6 | Parâmetros inválidos | `shouldRejectInvalidParameters` | 400 para `de > ate`, entidade, operação e `atorTipo` inexistentes, UUID, data, `size=0`, `page=-1` | passou | ✅ |
| 7 | Enriquecimento | `shouldResolveActorNameChamadoAndAffectedUserWithoutExposingMissingOnes` | nome e perfil do ator, número e título do chamado, rótulo `#número`, nome do usuário afetado, `dados` intacto; ator `SISTEMA` sem nome nem sub; usuário ou chamado inexistente com nome e rótulo nulos | passou | ✅ |
| 8 | Acesso | `shouldServeManagerAndRequireAuthentication` e `AcessoPorRotaTest` (rota `GET /api/auditoria` na lista só do gestor) | gestor 200; técnico e cliente 403 `ACESSO_NEGADO`; sem token 401 | passou | ✅ |
| 9 | Fronteiras de módulo e contrato | `ModularidadeTest` e `OpenApiContratoTest` | sem ciclo entre módulos; `docs/openapi.json` igual ao gerado | passou | ✅ |
| 10 | O teste pega o erro: sem as duas barreiras de papel | removi `@PreAuthorize` e troquei a regra de rota por `authenticated()` | falham os testes de acesso | `AcessoPorRotaTest.shouldDenyOtherRolesBeforeValidatingBody` (esperado 403, veio 200) e `shouldServeManagerAndRequireAuthentication` (idem) falharam | ✅ |
| 11 | O teste pega o erro: `ate` exclusivo | troquei `<= :ate` por `< :ate` | falha o teste de período | `shouldIncludeBothPeriodBoundsAndLeaveOutsideRecordsOut` falhou | ✅ |
| 12 | O teste pega o erro: filtro de ator ignorado | troquei a condição do `ator` por uma sempre verdadeira | falham os testes de filtro | `shouldFilterByActorSystemEntityAndOperation` e `shouldIncludeBothPeriodBounds...` falharam | ✅ |

Nos itens 10 a 12 as alterações foram desfeitas em seguida e os testes voltaram a passar.

## Observações

1. **Achado durante a escrita dos testes:** o primeiro desenho do serviço fazia `get(null)` num mapa imutável quando o ator era `SISTEMA`, e a consulta respondia 500. O teste de filtro por `SISTEMA` pegou; corrigido antes da suíte completa.
2. **Duas barreiras de papel:** com só uma das duas removida, nenhum teste falha, porque a outra ainda barra. É o desenho do projeto; o item 10 remove as duas.
3. **Registro de preferência de notificação:** o serviço grava `entidade_id` = id do chamado (não há id próprio de preferência) e `dados` = `{"ativa": true|false}`, conforme o código. A consulta devolve isso como está e o rótulo da entidade fica nulo; a tela mostra o chamado pelo campo `chamado`. Não exercitei esse fluxo ponta a ponta nesta task.
4. **Não verificado:** desempenho com a tabela cheia (milhões de linhas). Os índices de período, ator e entidade existem desde a V4; a contagem por filtro é suficiente para o volume do projeto.
