# Testes da refatoração da suíte

> 04/12/2026, branch `refactor/all-tests`.

| Verificação | Comando ou cenário | Resultado observado |
| --- | --- | --- |
| Suíte completa | `TZ=UTC ./mvnw clean test` | 570 testes passaram em 10 min 6 s. |
| Contratos gerados | Testes de OpenAPI e de JSON Schema da suíte | Três casos OpenAPI e nove de JSON Schema passaram. Uma alteração isolada no título de um schema fez o teste falhar e deixou a árvore limpa. |
| Isolamento | URLs JDBC e logs de inicialização do Testcontainers | Uma instância PostgreSQL e 18 bancos lógicos. A execução anterior esgotou o limite de conexões do PostgreSQL. A configuração de conexões ociosas corrigiu a falha na nova rodada. |
| Ordem inversa | `TZ=UTC ./mvnw clean test` em cópia com `surefire.runOrder=reversealphabetical` | 570 testes passaram em 10 min 44 s. Uma instância PostgreSQL e 18 bancos lógicos. O cache Spring registrou 4.725 acertos, 18 faltas e zero falhas. |
| Medição local antes e depois | `TZ=UTC ./mvnw clean test` em ordem alfabética, no mesmo runner | A linha de base passou com 568 testes em 14 min 54 s e 18 inicializações de PostgreSQL. A refatoração passou com 570 testes em 8 min 33 s e uma inicialização. Ambas registraram 18 faltas e zero falhas no cache Spring. |
| Cobertura JaCoCo em 05/12/2026 | `bash scripts/medir-testes.sh <checkout-original> <resultados>` | 97,71% de instruções na linha de base, na refatoração e na ordem inversa. Passaram 568, 570 e 570 testes, respectivamente, com 18, uma e uma inicializações de PostgreSQL. As três rodadas tiveram 18 faltas e zero falhas no cache Spring. |

A primeira tentativa com JaCoCo foi interrompida após o Testcontainers atingir o prazo de inicialização do PostgreSQL. A repetição passou no mesmo runner, com 26 min 32 s na linha de base, 8 min 41 s na versão refatorada e 7 min 53 s na ordem inversa. A linha de base coincidiu com subidas da stack E2E e teve maior contenção de disco. A linha de medição anterior registra a comparação de tempo dedicada.

O `TESTS_HISTORY.md` da raiz compartilhada reúne as histórias e as verificações do frontend, do backend e do MS.
