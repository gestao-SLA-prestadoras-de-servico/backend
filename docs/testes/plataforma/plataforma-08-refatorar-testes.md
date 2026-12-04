# Testes da refatoração da suíte

> 04/12/2026, branch `refactor/all-tests`.

| Verificação | Comando ou cenário | Resultado observado |
| --- | --- | --- |
| Suíte completa | `TZ=UTC ./mvnw clean test` | 570 testes passaram em 10 min 6 s. |
| Contratos gerados | Testes de OpenAPI e de JSON Schema da suíte | Três casos OpenAPI e nove de JSON Schema passaram. Uma alteração isolada no título de um schema fez o teste falhar e deixou a árvore limpa. |
| Isolamento | URLs JDBC e logs de inicialização do Testcontainers | Uma instância PostgreSQL e 18 bancos lógicos. A execução anterior esgotou o limite de conexões do PostgreSQL. A configuração de conexões ociosas corrigiu a falha na nova rodada. |
| Ordem inversa | `TZ=UTC ./mvnw clean test` em cópia com `surefire.runOrder=reversealphabetical` | 570 testes passaram em 10 min 44 s. Uma instância PostgreSQL e 18 bancos lógicos. O cache Spring registrou 4.725 acertos, 18 faltas e zero falhas. |
| Medição comparativa | Workflow **Medição da suíte de testes** | A linha de base comparável e a cobertura JaCoCo aguardam o runner. A sessão local não tinha o plugin no cache e não resolveu o DNS do Maven Central. |

O `TESTS_HISTORY.md` da raiz compartilhada reúne as histórias e as verificações do frontend, do backend e do MS.
