# [relatorio - 01] Consultar cumprimento de SLA

Data: 2026-11-21 · Branch: `feat/relatorio`

## Resultados

| O que | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Compilação | `./mvnw -q -DskipTests test-compile` | Compila | Compilou sem erros | ✅ |
| Testes da task | `TZ=UTC ./mvnw -Dtest=com.gestaosla.backend.integration.RelatorioSlaTest test` | Agregações, filtros e resultado vazio passam | 2 testes, 0 falhas | ✅ |
| Contrato OpenAPI | `TZ=UTC ./mvnw -Dtest=com.gestaosla.backend.integration.OpenApiContratoTest test` | `docs/openapi.json` em dia | 3 testes, 0 falhas; o arquivo foi regenerado com o endpoint e os schemas do relatório | ✅ |
| Suíte completa | `TZ=UTC ./mvnw clean test` | Todos passam | 516 testes: 1 falha do `OpenApiContratoTest` (regenerou `docs/openapi.json`, depois passou isolado) e 2 erros de `CadastroUsuarioTest`/`InativacaoUsuarioTest` por falha ao subir o container Keycloak 26.4 | ⚠️ |

## Observações

- Durante a execução apareceram dois defeitos no código do relatório, corrigidos na causa:
  - `RelatorioSlaTest` acessava o `RelatorioSlaService` package-private de outro pacote; a solução foi o helper público `RelatorioSlaTestHelper`, no pacote `internal`, seguindo o padrão de `ChamadoTestHelper`.
  - O SQL passava `Instant` ao driver PostgreSQL, que não infere o tipo, e usava o literal `null` em `GROUP BY`/`ORDER BY`, rejeitado pelo PostgreSQL. As datas agora vão como `OffsetDateTime` em UTC e o agrupamento/ordenação usa só as colunas efetivamente agrupadas.
- A falha do `OpenApiContratoTest` na suíte era esperada: ele regenera `docs/openapi.json` quando o contrato muda. O diff contém apenas o endpoint `/api/relatorios/sla` e os schemas `RelatorioSlaResposta`, `RelogioMetricas`, `GrupoCliente`, `GrupoTecnico` e `Metricas`.
- O filtro e a quebra por técnico usam `tecnicoSub` (`usuario.sub`), alinhado ao `?tecnicoSub=` da consulta de chamados; `clienteId` continua sendo o `cliente.id`.
- Os 2 erros de Keycloak são de infraestrutura do ambiente: o container não ficou acessível no tempo limite. Repetidos isoladamente, falharam de novo. Não têm relação com o relatório.
- A verificação HTTP com token real e o ambiente dev não foram executados.

## Ajustes posteriores (nomes, RESPOSTA com filtro de técnico, técnico nulo)

Pendentes de execução: rodar `TZ=UTC ./mvnw -Dtest=com.gestaosla.backend.integration.RelatorioSlaTest,com.gestaosla.backend.integration.OpenApiContratoTest,com.gestaosla.backend.unit.ModularidadeTest test` antes de aceitar.

| O que | Teste em `RelatorioSlaTest` | Esperado |
| --- | --- | --- |
| Massa de 6 chamados calculada à mão (mês isolado, mais apuração do mês anterior e chamado cancelado) | `shouldComputeHandCalculatedNumbersByGeneralClientAndTechnician` | Geral 66,67 / 66,67 / 50,00; cliente A 66,67 / 66,67 / 33,33; cliente B 66,67 em todos; T1 campo 66,67 e resolução 66,67; T2 campo 66,67 e resolução 33,33; sem RESPOSTA por técnico |
| Borda de fuso | `shouldIncludeAssessmentFrozenInLocalTimeBeforeEndOfPeriodBoundary` | `2026-09-30T23:30:00-03:00` entra no período de setembro em -03:00; `2026-10-01T00:30:00-03:00` não |
| RESPOSTA fora do geral e do por cliente com filtro de técnico | `shouldLeaveRespostaOutOfGeneralAndClientsWhenFilteringByTechnicianInJsonAndCsv` | JSON e CSV sem RESPOSTA no geral e no por cliente; sem filtro de técnico, RESPOSTA continua nos dois |
| Nomes no JSON | `shouldReturnNamesInJson` | `razaoSocial`, `nome` e "Nome não localizado" |
| Apuração sem técnico | `shouldGroupAssessmentWithoutTechnicianAndKeepExportsWorking` | Grupo "Sem técnico" com `tecnicoSub` nulo; CSV e PDF respondem 200 |

### Execução dos ajustes (03/12/2026)

| Verificação | Comando | Resultado | Status |
| --- | --- | --- | --- |
| Testes do relatório, painel, rotas, contrato e módulos | `./mvnw -Dtest=RelatorioSlaTest,PainelTest,AcessoPorRotaTest,OpenApiContratoTest,ModularidadeTest,AutorizacaoTest test` | Todos passam; `docs/openapi.json` não foi regenerado | ✅ |
| Suíte completa | `TZ=UTC ./mvnw test` | 549 testes, 0 falhas, 0 erros | ✅ |

- `shouldExportPdfWithFiltersGenerationAndAllReportSections` esperava no PDF um técnico sem cadastro, mas filtra por `tecnicoSub` de outro técnico: o SQL nunca devolve esse grupo. A massa do técnico sem cadastro saiu do teste; "Nome não localizado" continua coberto por `shouldReturnNamesInJson`.
- Com filtro de técnico, a seção por cliente ainda trazia RESPOSTA, embora o geral já a excluísse. O `porCliente` passou a usar o mesmo filtro. Sem a correção, `shouldLeaveRespostaOutOfGeneralAndClientsWhenFilteringByTechnicianInJsonAndCsv` falha em `$.porCliente[0].relogios[*].tipo` (`no match for: "RESPOSTA"`); com ela, passa.
- Suíte completa após as correções de RESPOSTA por cliente e do percentual do PDF (`TZ=UTC ./mvnw test`, numa cópia do projeto porque o `target/` tinha arquivos do container dev): 550 testes, 1 falha em `ProcessadorEvidenciasTest.shouldKeepApiLatencyUnderProvisionalLimitDuringA50UploadBurst` (589 ms para um limite provisório de 570 ms), com o ambiente dev rodando na mesma máquina. O teste não envolve relatórios; repetido isoladamente com as mesmas alterações, passou (p95 dos envios 364 ms).
