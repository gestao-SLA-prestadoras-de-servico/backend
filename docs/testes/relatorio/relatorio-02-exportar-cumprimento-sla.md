# [relatorio - 02] Exportar relatório de cumprimento de SLA

Data: 2026-11-22 · Branch: `feat/relatorio`

## Resultados

| O que | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Compilação limpa e suíte completa | `TZ=UTC ./mvnw clean test` | Compila e executa toda a suíte | 539 testes, 0 falhas, 0 erros, 0 ignorados; BUILD SUCCESS | ✅ |
| Exportações, agregações e autorização por rota | `TZ=UTC ./mvnw -Dtest=com.gestaosla.backend.integration.RelatorioSlaTest,com.gestaosla.backend.integration.AcessoPorRotaTest,com.gestaosla.backend.integration.OpenApiContratoTest test` | CSV/PDF, filtros, autorização e contrato passam | 18 testes, 0 falhas, 0 erros; BUILD SUCCESS antes da inclusão de nomes nas exportações | ✅ |
| Compilação isolada | `TZ=UTC ./mvnw -o -DskipTests test-compile` | Código de produção e testes compilam | Passou | ✅ |
| Verificação manual no ambiente dev | Downloads no navegador/Excel e impressão do PDF | Conferir apresentação real e equivalência visual com a tela | Não executada nesta task | ⏳ |

## Observações

- Os testes verificam BOM UTF-8, acentos, separador `;`, decimais com vírgula para Excel pt-BR, valores das três seções, parâmetros de filtro, nomes e cabeçalhos de download, extração do conteúdo textual do PDF e autorização das duas rotas.
- O `OpenApiContratoTest` regenerou `docs/openapi.json` para incluir as duas rotas e seus parâmetros/tipos de resposta; a execução seguinte confirmou o contrato atualizado.
- Na primeira execução integrada, o teste de agregação do relatório encontrou dados de outra fixture com o mesmo instante fixo. O teste agora usa um instante exclusivo para a massa e passou na repetição e na suíte completa.
- `Surefire is going to kill self fork JVM` foi emitido após os 539 testes passarem e o processo sair com `BUILD SUCCESS`; não alterou o resultado.
- Testes com token real e a apresentação visual no ambiente dev não foram verificados manualmente.
- A revisão seguinte da apresentação passou a incluir razão social/nome e UUID; a validação automatizada desta alteração fica registrada em nova execução abaixo.

## Nome do arquivo no navegador (CORS)

O front (`localhost:4200`) e a API (`localhost:8080`) são origens diferentes. Sem `Access-Control-Expose-Headers: Content-Disposition`, o navegador não lê o cabeçalho e o front salva `relatorio-sla.csv`/`.pdf`, sem o período. O `SegurancaConfig` passou a expor o `Content-Disposition`.

| Verificação | Como | Resultado | Status |
| --- | --- | --- | --- |
| Teste pega o erro | `shouldExportCsvWithExcelEncodingAndSameFilteredNumbersAsScreen` com `Origin`, rodado sem a linha do `setExposedHeaders` | Falha em `Access-Control-Expose-Headers`; com a linha, passa | ✅ |
| Ambiente dev, gestor, Playwright (Chrome) | Relatórios → novembro de 2026 → Exportar CSV/PDF, com e sem filtro de técnico | Arquivos `relatorio-sla_2026-11-01_a_2026-11-30.csv/.pdf`; tela, JSON, CSV e PDF com os mesmos números; CSV com BOM UTF-8, `;` e vírgula decimal; com filtro de técnico, sem RESPOSTA no geral | ✅ |
| Abertura no Excel pt-BR | Não executada (sem Excel no ambiente); conferidos apenas os bytes do arquivo | — | ⏳ |

## Percentual do PDF em pt-BR

| Verificação | Como | Resultado | Status |
| --- | --- | --- | --- |
| Teste pega o erro | `shouldExportPdfWithFiltersGenerationAndAllReportSections` exige `100,00%` e rejeita `100.00%`; rodado sem a correção | Falha com `could not find: ["100,00%"]`; com a correção, passa | ✅ |
