# Testes — [observabilidade - 09] Corrigir as lacunas da revisão de observabilidade

**Data** 2026-12-03. **Branch** `feat/observability`, sem commit.

## Validações automatizadas

| Verificação | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Configuração do Prometheus | `promtool check config --syntax-only` em `prom/prometheus:v3.16.0` | Arquivo válido, com âncora `oauth2` e jobs novos | `SUCCESS`. | Passou |
| Sintaxe das regras | `promtool check rules` nos dois arquivos | Válidos | `SUCCESS: 9 rules found` (padrão) e `SUCCESS: 4 rules found` (overlay). | Passou |
| Transições das regras | `promtool test rules alertas.test.yml` | Cenários antigos com `severity` e um cenário por regra nova | `SUCCESS` nos onze cenários, inclusive circuito oscilando e contadores que nascem já com a rajada (incluídos em 2026-12-04). | Passou |
| Alertmanager | `amtool check-config` na configuração gerada pelo Compose | Válida | `SUCCESS`: global, route e um receiver. | Passou |
| Compose | `docker compose config --quiet` em dev (com profile `ms` e overlay), test e prod | Válidos | Código `0` nos três, usando os `.example` como arquivos de ambiente na cópia. | Passou |
| Testes afetados | `TZ=UTC ./mvnw clean test -Dtest=PrometheusSegurancaTest,PublicadorOutboxTest,ProcessadorEvidenciasTest,RotinaViolacaoTest` | Verdes | 18, 5, 11 e 6 testes sem falha. | Passou |
| Suíte completa | `TZ=UTC ./mvnw clean test` | Sem falhas novas | 557 testes, 1 falha: `RelatorioSlaTest.shouldExportPdfWithFiltersGenerationAndAllReportSections`. É a falha que o PR já declarava como preexistente, em código de relatório que esta tarefa não altera. | Falha preexistente |

### Quebras controladas

| Quebra | Falha observada |
| --- | --- |
| Trocar o filtro de `BackendSemBanco` por `> 300` | `promtool test rules` falhou nos cenários do `NaN` (6 linhas citando `BackendSemBanco`). |
| Tirar a exclusão das filas de retry de `FilaAcumulando` | O cenário passou a retornar um alerta extra para `notificacoes.retry.email.1`. |
| Remover o registro do timer no `@PostConstruct` | `shouldAllowMetricsClientWithoutLocalUser` falhou: `sla_rotina_violacao_seconds_count` não aparece. |
| Manter o último valor do gauge quando a leitura falha | `shouldExposeNaNOutboxAgeWhenDatabaseQueryFails` falhou. |
| Voltar `CircuitoSmtpAberto` para `estado="OPEN" == 1` | O cenário de oscilação falhou (5 linhas citando a regra). |

## Aceite em dev isolado

Projeto Compose `flowsla-verificacao`, cópias dos dois repositórios fora do checkout e arquivo de ambiente próprio com as variáveis novas. Profile `ms` e overlay `alertas-ms` ativos. Horários em UTC.

| Verificação | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Alvos | `/api/v1/targets` | Seis jobs `up` | `prometheus`, `backend`, `rabbitmq`, `keycloak`, `minio` e `ms-notificacoes` em `up`. O MS foi coletado com o token de `flowsla-metrics`. | Passou |
| Regras e Alertmanager | `/api/v1/rules` e `/api/v1/alertmanagers` | 13 regras saudáveis e um Alertmanager ativo | 9 + 4 regras com `health=ok`; `http://alertmanager:9093/api/v2/alerts` ativo. | Passou |
| Séries novas | Consultas no Prometheus | Timer da rotina com 0, histograma HTTP, Hikari, Keycloak, MinIO, evidências | Todas presentes. O histograma apareceu após a primeira requisição à API. | Passou |
| Scrape sem token | `curl` em `:8082/actuator/prometheus` (MS) e `:8080/actuator/prometheus` | 401 | 401 nos dois. | Passou |
| E-mail de alerta | Alerta da subida do backend | E-mail no Mailpit | `[FIRING:1] AlvoIndisponivel backend` às 01:23:56, de `alertas@flowsla.local` para `operacao@flowsla.local`, e `[RESOLVED]` às 01:36:25. | Passou |
| PostgreSQL parado (1ª versão) | `stop postgres` às 01:24:32 | `BackendSemBanco` | **Não disparou.** Com o gauge lido durante o scrape, cada consulta esperava o pool, a coleta estourou os 10 s (`context deadline exceeded`) e o backend sumiu. O Keycloak, no mesmo banco, também parou de emitir token (`oauth2: unknown_error`). | Falhou, corrigido |
| Backend sem banco (após a correção) | Usuário do backend com `NOLOGIN` e conexões encerradas às 01:40:02 | Backend `up`, gauge `NaN`, alerta e e-mails | `up{job="backend"}=1`, scrape em 18 ms, gauge `NaN`. `BackendSemBanco` firing às 01:42:43, `[FIRING:1]` às 01:43:10. `LOGIN` devolvido às 01:43:15 e `[RESOLVED]` às 01:48:10. | Passou |
| MS e MinIO parados | `stop ms-notificacoes minio` às 01:48:24 | Alertas de MS, filas e MinIO | Às 01:50:50: `MsNotificacoesIndisponivel`, `FilasNotificacaoSemConsumidor` (email e interna) e `AlvoIndisponivel{job="minio"}` em firing. Serviços religados em seguida. | Passou |
| Dashboard no Grafana do Compose | `/api/search` e as 31 consultas do JSON executadas no Prometheus | Provisionado e consultas válidas | Dashboard e pasta provisionados. As 31 consultas retornaram `success`. Painéis de tráfego, violação, retenção e notificações ficaram sem séries por falta de movimento no período. | Passou |
| Grafana instalado no host | Binário `grafana` 13.3.2 da máquina, como usuário comum, com `infra/grafana/local/prometheus.yml` em diretório temporário e porta 3300 | Datasources, dashboard e alcance de Prometheus e Alertmanager | Dashboard provisionado; health do datasource Prometheus `OK`; `up` dos seis jobs pelo proxy; Alertmanager `0.35.1` pelo Grafana. O teste com `/etc/grafana` (sudo) não foi feito. | Passou |
| Limpeza | `down -v --rmi local` no projeto | Sem containers, volumes ou imagens do projeto | Listagens vazias. | Passou |

## Aceite com o `.env.dev` real (2026-12-04)

Projeto `flowsla-observabilidade`, a partir do checkout, com o `.env.dev` do usuário acrescido das variáveis novas (backup em `.envs/.env.dev.bak-2026-12-04`). Horários em UTC.

| Verificação | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Subida | `up -d --build --wait` com profile `ms` e overlay | Seis alvos `up`, 13 regras | Conferido. | Passou |
| SMTP fora (1ª versão da regra) | `docker pause` no Mailpit às 11:01:20 e 8 eventos `RESOLUCAO` válidos publicados | `CircuitoSmtpAberto` em 5 min | O circuito abriu às 11:01:35, e a fila reteve os 8 e-mails. A regra ficou **pending** sem disparar: a sondagem alterna `OPEN` e `HALF_OPEN` (11 transições em 7 min), e `estado="OPEN" == 1` nunca se manteve por 5 min. | Falhou, corrigido |
| SMTP fora (regra corrigida) | Regra "fora de `CLOSED` com o circuito habilitado", Prometheus reiniciado às 11:09:19 | Disparo e e-mail | `CircuitoSmtpAberto` firing às 11:14:39. `FilasNotificacaoSemConsumidor` (email) também disparou. | Passou |
| Recuperação SMTP | `docker unpause` às 11:14:45 | Circuito fecha, fila drena, alertas resolvem | `CLOSED` às 11:14:50, fila `notificacoes.email` vazia às 11:15:00 e os 8 e-mails entregues. Os e-mails de alerta retidos saíram ao voltar o SMTP, e os `[RESOLVED]` chegaram às 11:19:45 e 11:20:01. | Passou |
| Rajada de falhas (1ª versão da regra) | 6 eventos com destinatário `@example.test`, rejeitados pelo schema, às 11:20:21 | `FalhasNotificacao` | `MensagemEmDlq` disparou, mas `FalhasNotificacao` não: o contador `categoria="definitiva"` nasceu já com 6, e `increase()` não conta a subida de uma série nova. `RetencaoFalhou` tinha o mesmo defeito na primeira falha. | Falhou, corrigido |
| Rajada de falhas (regra corrigida) | Mais 6 eventos inválidos às 11:25:21 | `FalhasNotificacao` | Firing às 11:25:21 com `canal=email` e `categoria=definitiva`. As 12 mensagens de teste foram retiradas da DLQ em seguida. | Passou |

## Observações

- O achado do PostgreSQL mudou a solução: os gauges de outbox e evidências passaram a ser lidos por `@Scheduled`. Antes, um banco lento ou fora derrubava a coleta inteira do backend, inclusive JVM e HTTP, sem nunca publicar `NaN`.
- Com o PostgreSQL inteiro fora, quem dispara é `AlvoIndisponivel` para backend e MS, com erro `oauth2` em **Targets**, porque o Keycloak usa o mesmo banco. A descrição da regra passou a apontar isso.
- O teste de conexão do datasource Alertmanager não existe no Grafana (`plugin.unavailable` no endpoint de health). O acesso foi conferido pela API do Alertmanager via Grafana.
- `RotinaViolacaoParada`, `RetencaoFalhou`, `EvidenciasEmFalha` e `FilaAcumulando` foram cobertos só pelo `promtool`, sem disparo na stack.
- Não verificado: test e prod em execução, SMTP real, múltiplas réplicas do MS.
