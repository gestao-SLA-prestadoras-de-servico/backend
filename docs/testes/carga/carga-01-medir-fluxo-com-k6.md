# Testes de [carga - 01] Medir o fluxo de chamados e notificações com k6

**Data.** 05/12/2026  
**Branch.** `test/load-test`

| O que foi testado | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Rejeição de HTTP inesperado | Cópia temporária de `fluxo.js` com API local controlada. A prioridade respondeu `503`. | Falhar e registrar a operação recusada. | O k6 retornou 99 e informou `thresholds on metrics 'checks, erros_http' have been crossed`. O registro contém abertura `201` e prioridade `503`, com um erro HTTP no resumo. | Passou |
| Conferência de entregas | Simulação local com relógio controlado, usando `conferir` e `drenar`. | Aceitar uma entrega por operação e reprovar as regressões simuladas. | Rejeitou e-mail ausente, e-mail duplicado, atribuição duplicada, destinatário incorreto e mensagem na DLQ. | Passou |
| E-mail rejeitado no smoke real | Massa inicial com domínio `carga.example`. | Entregar o e-mail e a notificação interna com os quatro retornos HTTP esperados. | HTTP `201, 200, 200, 200` e uma atribuição interna. Após 120 s, o relatório marcou o e-mail ausente e uma mensagem em `notificacoes.email.dlq`. | Falhou |
| Domínio da massa sintética | Executar `LeitorEventoNotificacao` do MS sobre o payload da outbox da rodada anterior. | A escolha final de domínio satisfaz o schema de eventos. | `carga.example: EventoInvalidoException`. A substituição por `example.com` foi aceita. | Passou |
| Smoke com Keycloak e entregas reais | `scripts/carga/executar.py smoke` em volumes novos | Um chamado, quatro retornos esperados, duas entregas únicas e DLQs vazias. | HTTP `201, 200, 200, 200`. Um e-mail de posicionamento e uma notificação interna, com drenagem em 4,259 s e confirmação em 11,456 s. Sem mensagens na DLQ. | Passou |
| Linha de base repetida | `scripts/carga/executar.py baseline` | Duas stacks novas, com taxas planejadas atingidas e entregas únicas. | 907 chamados, 1.814 entregas e zero erros HTTP, descartes ou mensagens nas DLQs. | Passou |
| Suíte completa em UTC | `TZ=UTC ./mvnw clean test` durante a inicialização do smoke | Suíte sem falhas | `Tests run: 570, Failures: 0, Errors: 382, Skipped: 0`. Os 176 testes unitários passaram. A integração registrou timeouts de inicialização do PostgreSQL e do Keycloak do Testcontainers. | Falhou |
| Suíte completa em UTC após o ensaio | `TZ=UTC ./mvnw clean test` com as stacks de carga removidas | Suíte sem falhas | `Tests run: 570, Failures: 0, Errors: 0, Skipped: 0` e `BUILD SUCCESS` em 10 min 13 s. O `OpenApiContratoTest` passou. | Passou |

## Observações

- A primeira tentativa de smoke parou na subida com `dependency failed to start: container flowsla-carga-66f09b97e6-postgres-1 is unhealthy`. O PostgreSQL ainda estava inicializando. O overlay passou a tolerar uma subida a frio mais longa antes de marcar os serviços como indisponíveis.
- A interrupção da sessão encerrou a tentativa seguinte durante a subida. A retomada recolheu os logs e removeu os recursos daquele projeto Compose.
- A massa passou a usar o domínio reservado `example.com`, aceito pelo schema do MS. A entrega SMTP ocorre no Mailpit da stack.
- O smoke reprovado também registrou um timeout isolado de 5 s do `docker stats`. O limite passou a 15 s. O resumo registra erros pontuais e a quantidade de amostras coletadas por fonte.
- Os artefatos do smoke aprovado estão em `artefatos/carga/20261205T232812Z-smoke-yqhbic1e`.
- Na primeira execução concluída da suíte, o PostgreSQL registrou `Timed out waiting for log output matching '.*database system is ready to accept connections.*\s'`. O Keycloak não respondeu com HTTP 200 em até 180 s na descoberta do realm. O log está em `artefatos/carga/verificacao-suite-20261205T231509Z.log`.
- Na repetição após o ensaio, PostgreSQL e Keycloak ficaram prontos em 22,9 s e 2 min 13 s. O log está em `artefatos/carga/verificacao-suite-isolada-20261206T000006Z.log`.

## Linha de base observada

A linha de base rodou no Linux com Intel Core i5-11400H, 12 CPUs lógicas, 23,2 GiB de memória, Docker 29.3.0 e Compose 5.1.1. A API foi compilada de `a194abcc8e760a72394ca5c9319b51dc6987418c` e o MS de `80ed2239493c0a4f7c9bc1e36077fa03a8c610b2`. O host tinha três containers de outros projetos ativos. A medição em um host dedicado ficou pendente.

| Rodada | Fase | Concluídas | Taxa efetiva (chamados/s) | Descartadas | Erros HTTP | P95 abrir / priorizar / posicionar / atribuir (ms) | Drenagem (s) |
| --- | --- | ---: | ---: | ---: | ---: | --- | ---: |
| 1 | Aquecimento | 30 | 1,000 | 0 | 0 | 263 / 330 / 281 / 217 | 6,305 |
| 1 | 1 chamado/s | 61 | 1,017 | 0 | 0 | 426 / 473 / 255 / 253 | 4,458 |
| 1 | 2 chamados/s | 121 | 2,017 | 0 | 0 | 541 / 493 / 472 / 437 | 10,588 |
| 1 | 4 chamados/s | 241 | 4,017 | 0 | 0 | 502 / 536 / 444 / 299 | 17,245 |
| 2 | Aquecimento | 31 | 1,033 | 0 | 0 | 748 / 618 / 500 / 320 | 4,806 |
| 2 | 1 chamado/s | 61 | 1,017 | 0 | 0 | 614 / 350 / 233 / 517 | 9,025 |
| 2 | 2 chamados/s | 121 | 2,017 | 0 | 0 | 560 / 568 / 369 / 342 | 8,723 |
| 2 | 4 chamados/s | 241 | 4,017 | 0 | 0 | 471 / 330 / 362 / 311 | 11,706 |

- As duas stacks usaram projetos e dados distintos, com os mesmos SHAs, imagem do k6 e parâmetros. Foram confirmados 453 chamados e 906 entregas na primeira rodada e 454 chamados e 908 entregas na segunda, incluindo o aquecimento. A outbox publicou dois eventos por chamado, sem tentativas com falha. As DLQs permaneceram vazias. Os logs registram a remoção de ambas as stacks.
- O k6 iniciou uma iteração adicional em alguns limites de patamar. O campo `taxaPlanejadaAtingida` foi recalculado nos resumos do executor com a regra corrigida, que exige o total planejado ou mais e zero iterações descartadas. Os resumos brutos do k6 e os registros HTTP foram preservados.
- Nas amostras com o k6 em execução, os picos de CPU ocupada no host foram 70,40% e 66,81%, e os picos de espera de I/O foram 23,02% e 23,35%. A menor memória disponível observada foi de 14,55 GiB e 14,49 GiB, respectivamente. No patamar de 4 chamados/s da primeira rodada, o disco da partição do Docker registrou cerca de 19,7 MiB lidos e 35,6 MiB gravados entre a primeira e a última amostra com o k6 em execução.
- Os artefatos estão em `artefatos/carga/20261205T233629Z-baseline-v6dixvpv`.

## Atalhos do Makefile em 07/12/2026

| O que foi testado | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Comandos independentes | `make -n load-test load-test-smoke` | Uma chamada ao executor por alvo | Apenas `./scripts/carga/executar.py baseline` e `./scripts/carga/executar.py smoke`, nessa ordem. | Passou |
| Execução e propagação de erro | Cópia temporária do Makefile com executor simulado e arquivos com os nomes dos alvos | Executar os dois modos mesmo com esses arquivos e reprovar se o executor falhar | O executor recebeu `baseline` e `smoke`. Ao simular saída 7, o Make falhou com `Error 7`. A verificação também detectou a troca deliberada de `baseline` por `smoke` na cópia. | Passou |
| Suíte completa em UTC | `TZ=UTC ./mvnw clean test`, executado à parte | Suíte sem falhas | `Tests run: 559, Failures: 0, Errors: 383, Skipped: 0`. Os 176 testes unitários passaram. A integração registrou timeouts de inicialização do PostgreSQL, RabbitMQ e Keycloak do Testcontainers. | Falhou |

A execução em Docker pelos novos alvos ficou sem verificar. O smoke e a linha de base acima foram executados diretamente pelo mesmo executor.

O log em `artefatos/carga/verificacao-make-20261207T125630Z.log` registra `Timed out waiting for log output matching` na espera pelas mensagens de prontidão do PostgreSQL e do RabbitMQ. O Keycloak registrou `Timed out waiting for URL to be accessible` na descoberta do realm.

## Progresso e cancelamento em 07/12/2026

| O que foi testado | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Saída em tempo real e mensagens de espera | Processo simulado com duas linhas separadas por uma pausa, em diretório temporário | Ambas as linhas no terminal e no arquivo. Aviso de tempo decorrido no terminal. | As duas linhas apareceram nos dois destinos e o aviso apareceu durante a pausa. A conferência rejeitou uma saída sem o aviso. | Passou |
| Cancelamento com Ctrl+C | `make load-test-smoke` em Docker. SIGINT enviado ao grupo do Make enquanto o Compose criava os containers. | Saída 130, resultado de cancelamento e artefatos preservados. Remover containers, rede e volumes daquele projeto. | Na repetição, o projeto `flowsla-carga-091e081a61` terminou com `cancelada: true`, `sinal: "SIGINT"` e `stackRemovida: true`. Os filtros do Docker pelo rótulo do projeto retornaram vazios. | Passou |
| SIGTERM e sequência de desmontagem | Subida simulada pelo executor, com SIGTERM enquanto um subprocesso estava ativo | Aguardar o comando ativo, desmontar, retornar 143 e encerrar a linha de base na rodada atual | O log registrou o encerramento do comando antes da desmontagem. O executor retornou 143 e gravou uma única rodada. | Passou |
| Recursos criados durante o cancelamento | Primeira tentativa real, seguida de simulação em que o Docker retorna zero na desmontagem e ainda lista um container | Repetir a desmontagem e confirmar a remoção pelos rótulos. Registrar falha se o recurso persistir. | Na primeira tentativa real, dois containers apareceram depois do início da desmontagem, que ainda retornava sucesso. A conferência detectou as sobras. Após a correção, a simulação exigiu uma nova desmontagem e marcou falha quando o recurso permaneceu após três tentativas. | Passou após correção |
| Primeiro smoke com progresso | `make load-test-smoke` em Docker | Exibir progresso da subida até a drenagem e preservar os artefatos | O terminal exibiu o build, a prontidão e os avisos de espera. O cadastro da massa terminou em `timed out` antes da partida do k6. A desmontagem foi concluída. | Falhou |
| Diagnóstico do timeout na preparação | Simulação de timeout na obtenção do token e na sondagem da API | Exibir método, serviço e rota. Usar 15 s na preparação e manter 5 s por sondagem. | Os dois erros identificaram a requisição e a conferência confirmou os limites esperados. | Passou |
| Repetição do smoke no ambiente padrão | `make load-test-smoke` após o ajuste da preparação | Concluir a jornada e confirmar as entregas | O Compose registrou `dependency failed to start: container flowsla-carga-0586cba53f-keycloak-1 is unhealthy` antes do k6. A stack foi removida. | Falhou |
| Smoke em cópia de verificação | `make load-test-smoke` com `start_period` do Keycloak de 360 s apenas no overlay temporário | Verificar a jornada completa usando o mesmo executor | O Keycloak ficou pronto. O Compose registrou `container flowsla-carga-a63a178db1-backend-app-1 is unhealthy` antes do k6. O terminal continuou mostrando a espera durante a desmontagem, que foi concluída. | Falhou |
| Exibição do k6 e da drenagem | Patamar controlado com artefatos de um smoke real anterior e respostas simuladas do Mailpit e do MS | Exibir a etapa do k6 e, depois dela, a drenagem. Preservar os artefatos e confirmar as duas entregas. | As mensagens apareceram na ordem esperada. O executor preservou os arquivos e confirmou as duas entregas simuladas. | Passou |
| Suíte completa em UTC após as verificações | `TZ=UTC ./mvnw clean test` com as stacks da verificação removidas | Suíte sem falhas | `Tests run: 559, Failures: 0, Errors: 47, Skipped: 0`. Os 176 unitários passaram. O RabbitMQ do Testcontainers registrou `Timed out waiting for log output matching '.*Server startup complete.*'` e o Keycloak registrou `Timed out waiting for URL to be accessible` na descoberta do realm. | Falhou |

- A primeira tentativa real está em `artefatos/carga/verificacao-cancelamento-20261207.log`. O Docker registrou `Resource is still in use` para dois volumes. Os recursos residuais daquele teste foram removidos pelo rótulo do projeto de verificação.
- O cancelamento aprovado está em `artefatos/carga/verificacao-cancelamento-repeticao-20261207.log`. O terminal registrou avisos de espera na subida e na desmontagem.
- O primeiro smoke com progresso está em `artefatos/carga/verificacao-smoke-progresso-20261207.log`.
- A repetição com a configuração padrão está em `artefatos/carga/verificacao-smoke-progresso-repeticao-20261207.log`.
- A verificação com o overlay temporário está em `artefatos/carga/verificacao-smoke-progresso-janela-teste-20261207.log`. A execução completa com a stack real ficou sem verificar nesta alteração.
- O log da suíte Java está em `artefatos/carga/verificacao-suite-progresso-final-20261207.log`.
