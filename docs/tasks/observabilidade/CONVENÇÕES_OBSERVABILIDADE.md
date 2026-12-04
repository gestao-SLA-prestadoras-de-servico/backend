# Convenções de observabilidade

O Prometheus coleta métricas, guarda as séries e avalia as regras de alerta. O Grafana usa esse mesmo coletor para mostrar a saúde dos alvos, outbox, filas, SLA e notificações. As convenções atendem aos requisitos RF-63, RF-64 e RF-65. [Especificação do FlowSLA](../../flowSLA.md)

```mermaid
flowchart LR
    KC[Keycloak] -->|token da conta de métricas| P[Prometheus]
    B[Backend] -->|Actuator autenticado| P
    R[RabbitMQ] -->|métricas detalhadas do vhost /| P
    M[ms-notificacoes] -->|Actuator autenticado| P
    KC -->|/metrics na porta 9000| P
    S[MinIO] -->|métricas de cluster| P
    P -->|séries e estados das regras| G[Grafana]
    P -->|alertas| A[Alertmanager]
    A -->|e-mail| E[SMTP do ambiente]
    B -->|publicador da outbox| R
    R -->|filas de notificações| M
```

## Decisões técnicas

| Tema | Decisão | Motivo |
| --- | --- | --- |
| Scrape do backend | Conta `flowsla-metrics`, grant `client_credentials` e permissão `metrics.read` em cadeia dedicada | O coletor autentica-se sem usuário de negócio. A cadeia de métricas valida o JWT e a permissão do próprio client, sem consultar a tabela de usuários. |
| Exposição | Prometheus e Grafana em loopback no host. RabbitMQ expõe métricas ao coletor pela rede Compose | Os pontos de operação ficam acessíveis no host autorizado e os scrapes usam nomes internos. |
| Armazenamento | Volumes de Prometheus e Grafana por ambiente. Limites padrão do Prometheus de 15 dias e 5 GB | Cada ambiente conserva seu histórico e provisionamento. Vale o primeiro limite de retenção atingido. |
| Coleta do RabbitMQ | Endpoint `/metrics/detailed` restrito ao vhost `/` e às famílias de profundidade, consumidores e entregas | As séries identificam a fila e permitem acompanhar acúmulo, entregas pendentes de confirmação e consumo. |
| Dados ausentes | Manter a indicação nativa do Grafana e o valor zero coletado | Uma falha de coleta, uma série ainda ausente e uma medição igual a zero exigem diagnósticos distintos. |
| Alertas | Avaliação no Prometheus a cada 15 s, com persistência e janela de recuperação. Entrega por e-mail pelo Alertmanager, com `severity` em cada regra | A mesma fonte alimenta painéis e alertas. A janela de recuperação reduz oscilações. Desde a etapa 09, os alertas chegam à operação sem depender de alguém olhando o painel. [Correções da revisão](observabilidade-09-correcoes-revisao.md) |
| Banco | Sem exporter próprio. `BackendSemBanco` lê o `NaN` do gauge da outbox, e o Hikari aparece no dashboard | Cobre o backend sem banco sem um container a mais. |
| MS opcional | Descoberta DNS por réplica e alerta de disponibilidade por adesão no Compose | A topologia permite instalações sem o MS. Quando o deploy o exige, uma réplica saudável já mantém o serviço disponível. |

Os registros das etapas 01 a 09 detalham as decisões e alterações de cada componente. [Histórico do módulo](./)

## Coleta, painéis e alertas

| Componente | Como funciona | Onde consultar |
| --- | --- | --- |
| Backend | O Prometheus obtém o token no Keycloak pela rede interna e coleta `/actuator/prometheus`. Sem token válido, o endpoint retorna 401. Com token válido sem `metrics.read`, retorna 403. | `SegurancaConfig.java`, `infra/keycloak/realm-flowsla.json`, `infra/prometheus/prometheus.yml`. [Scrape autenticado](observabilidade-01-autenticar-scrape-backend.md) |
| Outbox | `outbox_eventos_pendentes` e `outbox_pendente_mais_antigo_idade_seconds` são gauges lidos do banco a cada 15 s (`app.metricas.atualizacao`), fora do scrape. Com a outbox vazia, ambos valem zero; sem acesso ao banco, `NaN`. `evidencias{estado}` segue o mesmo modelo. O publicador preenche `publicado_em` após o confirm do broker e a entrega da mensagem a uma fila. | `outbox/internal/MetricasOutbox.java`, `outbox/internal/PublicadorOutbox.java`. [Convenções do RabbitMQ](../outbox/CONVENÇÕES_RABBITMQ.md) |
| SLA | `sla_violacoes_total{relogio}` aumenta quando a rotina marca a violação. `sla_rotina_violacao_seconds_count` conta as execuções da rotina e existe com zero desde a subida. Os tipos internos são `RESPOSTA`, `CAMPO` e `RESOLUCAO`. O prazo e `violado_em` ficam no banco. | `chamado/internal/RotinaViolacao.java`, `chamado/internal/NotificadorViolacao.java`. [Convenções de SLA](../sla/CONVENÇÕES_SLA.md) |
| RabbitMQ | Profundidade em `rabbitmq_detailed_queue_messages`, prontas em `..._messages_ready`, sem ACK em `..._messages_unacked` e consumidores em `..._consumers`. A taxa usa `rate(rabbitmq_detailed_queue_messages_acked_total[5m])`. | `infra/rabbitmq/enabled_plugins`, `infra/rabbitmq/topologia.json`, job `rabbitmq` do Prometheus. [Coleta do RabbitMQ](observabilidade-04-coletar-metricas-rabbitmq.md) |
| Grafana | O datasource `prometheus` aponta para `http://prometheus:9090`. O dashboard **FlowSLA — Observabilidade** usa o UID `flowsla-observabilidade`; o mesmo datasource mostra as regras em **Alerting → Alert rules**. | `infra/grafana/provisioning/`, `infra/grafana/dashboards/flowsla-observabilidade.json`. [Dashboard](observabilidade-06-dashboard-consolidado.md) |
| Keycloak e MinIO | Keycloak em `keycloak:9000/metrics` (`KC_METRICS_ENABLED`). MinIO em `minio:9000/minio/v2/metrics/cluster` (`MINIO_PROMETHEUS_AUTH_TYPE=public`), só na rede interna. | `infra/docker-compose.yml`, jobs `keycloak` e `minio`. |
| Alertmanager | Recebe de `alertmanager:9093`, agrupa por regra e job e envia e-mail de disparo e de resolução. Configuração gerada pelo Compose com `SMTP_HOST`, `SMTP_PORT`, `ALERTMANAGER_EMAIL_FROM` e `ALERTMANAGER_EMAIL_TO`. | `configs.alertmanager` em `infra/docker-compose.yml`. |
| Prometheus | Coleta a cada 15 s. A configuração usa os jobs `prometheus`, `backend`, `rabbitmq`, `keycloak`, `minio` e `ms-notificacoes`. O Compose base monta a configuração e o arquivo de regras padrão. | `infra/prometheus/prometheus.yml`, `infra/prometheus/rules/`, `infra/docker-compose*.yml`. [Compose](observabilidade-02-integrar-prometheus-grafana-compose.md) |

O Compose fornece `KEYCLOAK_METRICS_CLIENT_SECRET` ao coletor por arquivo de secret. O Keycloak usa o mesmo valor na importação do realm. Em um realm existente, confira o client e seu segredo pela administração do Keycloak, pois reiniciar com um JSON atualizado preserva o realm existente. Mantenha o emissor público alinhado com `KEYCLOAK_ISSUER_URI` e o endpoint de chaves acessível pela rede interna. [Atualização de um realm existente](observabilidade-01-autenticar-scrape-backend.md#atenção-ao-atualizar-um-ambiente-existente)

| Regra | Disparo | Ativação |
| --- | --- | --- |
| `AlvoIndisponivel` | `up=0` para uma instância de backend, RabbitMQ, Keycloak ou MinIO por 1 min | Padrão |
| `OutboxAntiga` | Idade acima de 300 s por 2 min | Padrão |
| `BackendSemBanco` | Idade da outbox em `NaN` por 1 min | Padrão |
| `RotinaViolacaoParada` | Nenhuma execução em 45 min, com o processo de pé há mais de 45 min | Padrão |
| `RetencaoFalhou` | `retencao_falhas_total` cresceu em 24 h | Padrão |
| `EvidenciasEmFalha` | `evidencias{estado="FALHA"}` cresceu em 15 min | Padrão |
| `FilaEvidenciasSemConsumidor` | `evidencias.processamento` sem consumidor por 2 min | Padrão |
| `FilaAcumulando` | Mais de 100 prontas por 10 min, fora de DLQs e filas de retry | Padrão |
| `MensagemEmDlq` | Uma ou mais mensagens em uma fila com sufixo `.dlq` no vhost `/` por 1 min | Padrão |
| `MsNotificacoesIndisponivel` | Nenhuma réplica do MS com `up=1` por 1 min | Overlay `infra/docker-compose.alertas-ms.yml` |
| `FilasNotificacaoSemConsumidor` | `notificacoes.email` ou `notificacoes.interna` sem consumidor por 2 min | Overlay |
| `CircuitoSmtpAberto` | Circuito SMTP fora de `CLOSED` (aberto ou em sondagem) por 5 min | Overlay |
| `FalhasNotificacao` | Mais de 5 falhas em 10 min, por canal e categoria | Overlay |

A regra permanece em disparo por 30 s a partir da primeira avaliação em que sua condição cessa. Séries ausentes de outbox ou DLQ não ativam essas regras. Para editar limiares ou expressões, mude o YAML versionado e rode os dois comandos do `promtool` no roteiro. [Alertas operacionais](observabilidade-07-alertas-operacionais.md)

## Microsserviço de notificações

- O repositório `ms-notifications` expõe `/actuator/prometheus` na porta interna `8081`. O acesso exige `metrics.read` do client `flowsla-metrics`, com a audiência `ms-notificacoes`, conforme `SecurityConfig.java`. O Prometheus central descobre o nome Docker `ms-notificacoes` por DNS A. Cada endereço descoberto tem seu próprio rótulo `instance`. Em produção, o proxy publica a API de notificações e o coletor acessa o Actuator pela rede Docker.
- O profile `ms` de dev usa PostgreSQL, RabbitMQ, Keycloak e Mailpit do backend. O Compose próprio do MS aceita a rede por `FLOWSLA_NETWORK_NAME` e aponta o banco para `postgres:5432/notificacoes`. O overlay de alertas é uma opção independente do profile. [Integração do MS](observabilidade-05-integrar-ms-notificacoes.md)
- `ProcessadorMensagemNotificacao.java` registra `notificacoes_eventos_processados_total{canal}`. `ProcessadorEntrega.java` registra `notificacoes_falhas_total{canal,categoria}` ao classificar a falha da entrega. As filas e DLQs continuam sendo observadas pelo RabbitMQ.
- `MetricasCircuitoSmtp.java` publica `notificacoes_smtp_circuito_habilitado`, `notificacoes_smtp_circuito_estado{estado}` e `notificacoes_smtp_circuito_transicoes_total{de,para}`. Com o circuito habilitado, o estado atual é a série com valor `1`. Quando desligado, a série de habilitação vale zero. A recuperação do SMTP e a validação por canal estão em um roteiro próprio. [Coleta e recuperação do MS](../../plano-testes-manuais.md#3e-coleta-de-métricas-do-ms-notificacoes-observabilidade---05)

## Como testar e diagnosticar

Use a seção 3H para conferir dev e test com o mesmo passo a passo. O Bash consulta as APIs e pode preparar dados sintéticos identificados. O Swagger UI executa as operações de negócio. RabbitMQ Management, Prometheus e Grafana permitem acompanhar o resultado pelo navegador. [Validação da operação completa](../../plano-testes-manuais.md#3h-validação-da-operação-completa-observabilidade---08)

| Sinal | Como investigar |
| --- | --- |
| **DOWN** | Veja `/targets` e `lastError`. No backend, confira o emissor e a conta de métricas quando aparecer erro OAuth2 ou 401/403. No MS, confira o DNS e a rede Docker. |
| **No data** | Com o alvo saudável, confirme os rótulos e a janela. Contadores podem aparecer na primeira ocorrência e `rate` precisa de pelo menos duas amostras. Se o MS for opcional e estiver ausente, seu job pode ficar sem séries. |
| **Zero** | Confira a coleta recente. Zero em profundidade significa fila vazia naquele scrape. Zero na idade da outbox significa ausência de pendentes naquela medição. |
| **Outbox envelhecendo** | Verifique o publicador, confirmações e devoluções do broker. Uma chave sem binding pode manter a outbox pendente enquanto a fila permanece vazia. |
| **Fila crescendo** | Compare prontas, sem ACK, consumidores e taxa de ACK. Se a DLQ crescer, examine a causa da rejeição por mensagem identificada antes de decidir sobre reprocessamento. |
| **Violação de SLA** | Relacione o tipo de relógio com o chamado, seu histórico e `violado_em`. O contador é acumulado pelo processo e reinicia com ele, por isso o dashboard usa `increase()`. |
| **Idade da outbox sem pontos** | O gauge virou `NaN`: o backend não consegue consultar o banco. Confira o PostgreSQL e o painel do Hikari. |

Ao conferir produção, resolva o modelo Compose sem imprimir os valores e consulte apenas os endpoints de leitura disponíveis na stack já ligada. A matriz da etapa 08 informa as verificações executadas por ambiente. [Resultados](../../testes/observabilidade/observabilidade-08-validar-operacao.md)
