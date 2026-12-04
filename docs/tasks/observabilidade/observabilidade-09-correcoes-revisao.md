# [observabilidade - 09] Corrigir as lacunas da revisão de observabilidade

**Requisitos e dependências.** RF-63, RF-64 e RF-65. Corrige as entregas [01](observabilidade-01-autenticar-scrape-backend.md) a [08](observabilidade-08-validar-operacao.md) e acompanha a mudança do `ms-notifications` que protege `/actuator/prometheus` com o mesmo client de métricas.

## Contexto

A revisão das tarefas 01 a 08 encontrou cinco lacunas que impediam a operação:

- Os alertas não chegavam a ninguém.
- O alerta da outbox ficava mudo quando o banco caía, porque o gauge vira `NaN`.
- Keycloak e MinIO não eram coletados.
- Métricas que o backend já publica não apareciam no dashboard nem nos alertas: retenção, evidências, HTTP, JVM e Hikari.
- O `/actuator/prometheus` do MS não pedia autenticação.

## Critérios de aceite × solução

| Critério | Implementação |
| --- | --- |
| Alertas entregues | Serviço `alertmanager` (`prom/alertmanager:v0.35.1`) no Compose base. O Prometheus envia para `alertmanager:9093`. A configuração é gerada pelo próprio Compose (`configs.content`) e envia e-mail pelo `SMTP_HOST`/`SMTP_PORT` do ambiente para `ALERTMANAGER_EMAIL_TO`, com aviso de resolução. |
| Banco inacessível | Os gauges de outbox e evidências passam a ser lidos no banco por um agendamento (`app.metricas.atualizacao`, 15 s), fora da coleta. Na falha, publicam `NaN`. A regra `BackendSemBanco` compara `outbox_pendente_mais_antigo_idade_seconds` com ela mesma, comparação que só é verdadeira para `NaN`. Um teste de integração prova o `NaN` com a tabela renomeada e a volta ao valor real. |
| Keycloak e MinIO | `KC_METRICS_ENABLED=true` com o job `keycloak` (`:9000/metrics`, porta de gerenciamento). `MINIO_PROMETHEUS_AUTH_TYPE=public` com o job `minio` (`/minio/v2/metrics/cluster`). Os dois entram em `AlvoIndisponivel`. |
| Rotina de violação viva | Timer `sla.rotina.violacao`, registrado na subida (`@PostConstruct`) e medido a cada execução agendada. A regra `RotinaViolacaoParada` dispara sem execução em 45 min, depois de 45 min de processo. |
| Retenção, evidências e filas | Novas regras: `RetencaoFalhou` (`retencao_falhas_total` cresceu em 24 h), `EvidenciasEmFalha` (`evidencias{estado="FALHA"}` cresceu em 15 min), `FilaEvidenciasSemConsumidor` e `FilaAcumulando` (mais de 100 prontas por 10 min, fora de DLQs e filas de retry). |
| MS | No overlay `alertas-ms`: `FilasNotificacaoSemConsumidor`, `CircuitoSmtpAberto` (fora de `CLOSED` por 5 min com o circuito habilitado, porque a sondagem alterna `OPEN` e `HALF_OPEN`) e `FalhasNotificacao` (mais de 5 em 10 min, por canal e categoria). O job `ms-notificacoes` coleta com o mesmo bloco `oauth2` do backend. |
| Severidade | Todas as regras levam `severity` (`critical` ou `warning`). |
| Dashboard | Contadores passam por `increase(...[$__rate_interval])`, que compensa o reinício do processo. Novos painéis: saúde do Keycloak e do MinIO, API (5xx e p95), heap da JVM, Hikari, evidências por estado, execuções da rotina, retenção e entregas do MS. A taxa de confirmações deixa de usar a lista fixa de filas. |
| p95 da API | `management.metrics.distribution.percentiles-histogram.http.server.requests=true`. |
| Grafana instalado no host | `infra/grafana/local/prometheus.yml` provisiona os mesmos UIDs (`prometheus`, `alertmanager`) apontando para as portas de loopback. O provider do dashboard é o mesmo arquivo do container. |

## Passos técnicos

1. Adicionar o serviço `alertmanager` com volume por ambiente, porta em loopback e healthcheck. Criar as variáveis `ALERTMANAGER_LOCAL_PORT`, `ALERTMANAGER_EMAIL_FROM` e `ALERTMANAGER_EMAIL_TO` nos três `.env.*.example`.
2. Adicionar `alerting`, os jobs `keycloak` e `minio` e o `oauth2` do MS em `infra/prometheus/prometheus.yml`. O bloco `oauth2` do backend vira âncora YAML.
3. Adicionar o mapper `audience-ms-notificacoes` ao client `flowsla-metrics` no `realm-flowsla.json`.
4. Reescrever as regras e ampliar `alertas.test.yml` com um cenário por regra nova.
5. Medir a `RotinaViolacao`, habilitar o histograma HTTP, mover a leitura de `MetricasOutbox` e `MetricasEvidencias` para `@Scheduled` e cobrir os casos em `PrometheusSegurancaTest`. Os testes que leem os gauges chamam `MetricasOutboxTestHelper` e `MetricasEvidenciasTestHelper`.
6. Atualizar o dashboard e criar o datasource do Grafana local.

## Decisões

| Tema | Decisão | Motivo |
| --- | --- | --- |
| Destino dos alertas | Alertmanager por e-mail, revendo a decisão da [observabilidade-07](observabilidade-07-alertas-operacionais.md), que deixava os alertas só na tela | Sem destino, nenhum alerta chega à operação. As regras são avaliadas no Prometheus, e só o Alertmanager as entrega. Um contact point do Grafana não recebe alertas avaliados pelo Prometheus. |
| Configuração do Alertmanager | Gerada pelo Compose (`configs.content`), com as variáveis do ambiente | O Alertmanager não expande variáveis no arquivo. Um arquivo por ambiente duplicaria a configuração. |
| Leitura dos gauges do banco | Agendada, fora do scrape | Com a consulta dentro do scrape, cada gauge esperava o timeout do pool (30 s) com o banco fora. A coleta estourava os 10 s, o backend inteiro sumia do Prometheus (inclusive JVM e HTTP) e o `NaN` nunca era publicado. Isso foi visto no aceite. |
| Postgres | Sem postgres-exporter: `BackendSemBanco` e o painel do Hikari | Cobrem o que importa, o backend sem banco, sem container novo nem papel `pg_monitor`. O `init.sql` só roda em volume vazio. |
| Scrape do MS | Mesmo client `flowsla-metrics`, com a audiência `ms-notificacoes` adicionada | O Prometheus já tem o segredo. O MS deixa de depender só da rede para proteger as métricas. |
| Contadores criados na primeira falha | `FalhasNotificacao` e `RetencaoFalhou` somam a série que não tinha amostra no início da janela pelo valor inteiro (`x unless x offset <janela>`), além do `increase()` | O contador nasce já com o valor da rajada, e `increase()` não conta essa subida. Sem isso, a primeira falha da retenção nunca alertaria. Visto no aceite. |
| Limites de fila e falhas | Fixos (100 mensagens, 5 falhas em 10 min), marcados como ajustáveis na regra | Ainda não há volume real para calibrar. |
| Rótulos `application`/`environment` | Fora desta entrega | Cada ambiente tem o próprio Prometheus. Voltam se os ambientes passarem a dividir um coletor. |

## Atenção ao atualizar um ambiente existente

- Adicione `ALERTMANAGER_LOCAL_PORT`, `ALERTMANAGER_EMAIL_FROM` e `ALERTMANAGER_EMAIL_TO` ao arquivo de ambiente. Sem as duas últimas, o Compose para com a mensagem do `:?`.
- Recrie `keycloak` e `minio`, que ganham variáveis novas, e depois `prometheus`, `grafana` e o novo `alertmanager`, com `up -d`. Os volumes existentes são preservados.
- Em realms já importados, adicione ao client `flowsla-metrics`, em **Clients → flowsla-metrics → Client scopes → flowsla-metrics-dedicated → Add mapper → By configuration → Audience**, um mapper com *Included Custom Audience* `ms-notificacoes` e *Add to access token* ligado. Sem ele, o MS responde 401 ao scrape e `up{job="ms-notificacoes"}` fica em 0.
- Atualize o MS junto com esta mudança. O MS antigo aceita o scrape com token, e o novo exige o token: subir o MS novo antes do Prometheus novo deixa o job em 401.

## Como verificar

- Seções [3I](../../plano-testes-manuais.md#3i-grafana-instalado-no-host-observabilidade---09) e [3J](../../plano-testes-manuais.md#3j-alertas-entregues-por-e-mail-observabilidade---09) do roteiro.
- [Registro dos testes](../../testes/observabilidade/observabilidade-09-correcoes-revisao.md).
