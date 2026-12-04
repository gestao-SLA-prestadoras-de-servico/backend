# [relatorio - 03] Painel do gestor

Data: 2026-12-03 · Branch: `feat/relatorio`

## Resultados

| O que | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Compilação e suíte completa | `TZ=UTC ./mvnw clean test` | Compila e executa toda a suíte | `TZ=UTC ./mvnw test`: 550 testes, 0 falhas, 0 erros | ✅ |
| Painel, acesso por rota e contrato | `TZ=UTC ./mvnw -Dtest=com.gestaosla.backend.integration.PainelTest,com.gestaosla.backend.integration.AcessoPorRotaTest,com.gestaosla.backend.integration.OpenApiContratoTest test` | Contagens, 401/403 e contrato passam | Passam | ✅ |
| `ModularidadeTest` | `make unit-test` | Dependências novas de `relatorio` (chamado, identidade, sla) sem ciclo | `ModularidadeTest` passa | ✅ |
| Teste pega o erro | Quebrar de propósito (ex.: tirar `r.ativo` da consulta de violações) e rodar `PainelTest` | `PainelTest` falha | Pendente | ⏳ |
| Atividade dos 7 dias | `PainelTest.shouldCountDailyReceivedAndResolutionsInLocalTimeForLastSevenDays` | 7 datas de 27/11 a 03/12; 02/12 23:30 local conta em 02/12; 27/11 00:00 local entra e 26/11 23:59:59 fica fora; duas resoluções do mesmo chamado contam duas vezes; mudança para outro estado não conta | Passa | ✅ |
| Teste da atividade pega o erro | Quebrar de propósito: fuso `UTC` na consulta; tirar o filtro `dados ->> 'para' = 'RESOLVIDO'` | Falha nas duas | Fuso UTC: `expected 1 but was 0` (02/12); sem o filtro: `expected 2 but was 3` (01/12) | ✅ |
| Contrato com `atividade` | `OpenApiContratoTest` | Regenera `docs/openapi.json` | Regenerou só o schema `AtividadeDia`, o campo `atividade` e a descrição do endpoint; passou na execução seguinte | ✅ |

## Observações

- `PainelTest` não usa contagem absoluta: compara o painel antes e depois de inserir a massa, ou compara com os outros endpoints no mesmo momento.
- `docs/openapi.json` foi editado à mão, no formato do gerador. Se `OpenApiContratoTest` apontar diferença, ele reescreve o arquivo; confira o diff.
