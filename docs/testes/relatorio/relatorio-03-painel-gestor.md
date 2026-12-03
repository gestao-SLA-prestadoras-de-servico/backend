# [relatorio - 03] Painel do gestor

Data: 2026-12-03 · Branch: `feat/relatorio`

## Resultados

| O que | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Compilação e suíte completa | `TZ=UTC ./mvnw clean test` | Compila e executa toda a suíte | Pendente | ⏳ |
| Painel, acesso por rota e contrato | `TZ=UTC ./mvnw -Dtest=com.gestaosla.backend.integration.PainelTest,com.gestaosla.backend.integration.AcessoPorRotaTest,com.gestaosla.backend.integration.OpenApiContratoTest test` | Contagens, 401/403 e contrato passam | Pendente | ⏳ |
| `ModularidadeTest` | `make unit-test` | Dependências novas de `relatorio` (chamado, identidade, sla) sem ciclo | Pendente | ⏳ |
| Teste pega o erro | Quebrar de propósito (ex.: tirar `r.ativo` da consulta de violações) e rodar `PainelTest` | `PainelTest` falha | Pendente | ⏳ |

## Observações

- `PainelTest` não usa contagem absoluta: compara o painel antes e depois de inserir a massa, ou compara com os outros endpoints no mesmo momento.
- `docs/openapi.json` foi editado à mão, no formato do gerador. Se `OpenApiContratoTest` apontar diferença, ele reescreve o arquivo; confira o diff.
