# Testes de [test - 06] Testes de mutação (backend)

**Data.** 09/12/2026  
**Branch.** `test/mutacao-pit-ci`

## O que é e o que foi configurado

O PIT altera o código de produção (inverte condições, troca `<` por `<=`, remove chamadas, devolve valores fixos) e roda os testes a cada alteração, chamada de mutante. Mutante que derruba algum teste está **morto**; o que passa despercebido **sobreviveu**. O **escore** é a proporção de mutantes mortos.

- **Ferramenta:** PIT (`pitest-maven` 1.30.2 com `pitest-junit5-plugin` 1.2.3), no perfil Maven `mutacao`, fora do build normal. Funciona com o JUnit 6 do projeto e executa também os testes jqwik.
- **Alvos:** `sla.api.CalendarioJanela`, `sla.api.RelogiosSla`, `sla.internal.RelogioSla`, `chamado.api.EstadoChamado` e `chamado.internal.Atendimento`.
- **Testes usados:** só os unitários (`com.gestaosla.backend.unit.*`), sem Testcontainers.
- **Mutadores:** grupo `STRONGER` (limites condicionais, negação e remoção de condicionais, aritmética, valores de retorno, remoção de chamadas `void`). `toString`, `equals` e `hashCode` ficam excluídos.
- **Relatório:** HTML e XML em `target/pit-reports/`.

## Como rodar

| Onde | Comando |
| --- | --- |
| Local | `make mutation-test` (equivale a `TZ=UTC ./mvnw -Pmutacao test-compile org.pitest:pitest-maven:mutationCoverage`) |
| Limiar | acrescentar `-DmutationThreshold=85`; abaixo disso o build falha |
| CI | workflow `Testes de mutação` (`.github/workflows/mutacao.yml`), **somente manual**, com o campo `limiar` (padrão 85). Publica o artifact `relatorio-mutacao-pit` e o escore por classe no resumo da execução |

## Resultado do baseline

Execução em ambiente Linux com Java 21 (Temurin/OpenJDK 21.0.13), `TZ=UTC`, sem alterar nenhum teste. Mortos incluem os encerrados por tempo limite.

| Classe | Mutantes | Mortos | Sobreviventes | Sem cobertura | Escore |
| --- | ---: | ---: | ---: | ---: | ---: |
| `CalendarioJanela` | 40 | 39 | 1 | 0 | 98% |
| `RelogioSla` | 31 | 29 | 1 | 1 | 94% |
| `EstadoChamado` | 8 | 8 | 0 | 0 | 100% |
| `Atendimento` | 9 | 2 | 0 | 7 | 22% |
| **Total** | **88** | **78** | **2** | **8** | **89%** |

Cobertura de linhas das classes mutadas: 104 de 131 (79%). Foram examinados 26 testes unitários.

**Pendências que o baseline mostra:**

- `Atendimento`: `iniciar`, `descrever`, `concluir` e `corrente` só são exercitados por testes de integração, que a mutação não roda. Falta teste unitário.
- `CalendarioJanela.minutosUteisEntre` (linha 54, verificação `!fim.isAfter(inicio)`): sobrevive à troca da igualdade por `false`.
- `RelogioSla.correndo` (linha 92) e `RelogioSla.view` (linha 129): condição e retorno sem asserção que os prenda.

## O que foi testado

| O que foi testado | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| PIT com JUnit 6 e jqwik | `-Pmutacao` só com `CalendarioJanela` | Rodar os testes por mutante, sem "0 testes" | 40 mutantes, 39 mortos; 77 execuções de teste, incluindo o motor jqwik | Passou |
| Baseline nos cinco alvos | Comando acima, com todos os testes `unit.*` | Relatório com escore por classe | 88 mutantes, escore de 89%, tabela acima | Passou |
| Limiar reprova a execução | `-DmutationThreshold=95` | Falhar, pois o escore é 89% | `BUILD FAILURE`: "Mutation score of 89 is below threshold of 95" | Passou |
| Resumo do workflow | `scripts/mutacao/resumo-pit.py` sobre `mutations.xml` real | Tabela por classe e lista de sobreviventes | Tabela com os mesmos números do PIT | Passou |
| Sintaxe do workflow | Leitura do YAML | Gatilho apenas `workflow_dispatch` | Conferido | Passou |
| Execução do workflow no GitHub Actions | Não executado | Rodar no runner | O botão só aparece na aba Actions depois que o arquivo estiver na `main` | Não verificado |
