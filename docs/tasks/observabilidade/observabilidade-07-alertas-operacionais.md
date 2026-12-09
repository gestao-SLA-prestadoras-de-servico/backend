# [observabilidade - 07] Configurar alertas operacionais

**Requisitos e dependências.** RF-63 e RF-64. Usa o Prometheus e o Grafana da [observabilidade-02](observabilidade-02-integrar-prometheus-grafana-compose.md) e as métricas das tarefas [03](observabilidade-03-coletar-conferir-metricas-backend.md), [04](observabilidade-04-coletar-metricas-rabbitmq.md) e [05](observabilidade-05-integrar-ms-notificacoes.md).

## Contexto

Os alvos e as métricas operacionais já são coletados pelo Prometheus central. As regras acompanham falhas de coleta e pendências de filas e mostram o estado de cada incidente no Grafana.

## Critérios de aceite × solução

| Critério | Implementação |
| --- | --- |
| Alvo indisponível | `up` de `backend` e `rabbitmq` igual a `0` por 1 min, por instância. |
| Outbox antiga | `outbox_pendente_mais_antigo_idade_seconds` acima de `300` por 2 min. A métrica existente registra `0` com a outbox vazia. |
| Mensagem em DLQ | `rabbitmq_detailed_queue_messages` maior ou igual a `1` por 1 min, por fila terminada em `.dlq` no vhost `/`. |
| MS indisponível por adesão | O overlay monta a regra `MsNotificacoesIndisponivel`. Ela dispara após 1 min sem nenhuma série `up=1` do job `ms-notificacoes`. |
| Avaliação e recuperação | Cada grupo avalia a cada 15 s. `for` exige persistência e `keep_firing_for: 30s` mantém o disparo após a condição cessar. |
| Exibição e verificação | O datasource `prometheus` expõe as regras em **Alerting → Alert rules**. A suíte do `promtool` e o roteiro 3G cobrem as transições. |

## Passos técnicos

1. Carregar `rules/operacionais.yml` no Compose base e `rules/ms-notificacoes.yml` pelo overlay opcional.
2. Habilitar `manageAlerts` no datasource Prometheus provisionado, com o UID `prometheus`.
3. Exercitar os estados de `ALERTS` com o `promtool` e consultar `/api/v1/rules` e o Grafana em dev isolado.

## Decisões

| Tema | Decisão | Motivo |
| --- | --- | --- |
| Avaliação | Versionar as regras no Prometheus e visualizá-las no Grafana em modo somente leitura, sem Alertmanager ou destinos externos | O Prometheus já coleta os dados e mantém o estado das regras. [Alertas do Prometheus no Grafana](https://grafana.com/docs/grafana/latest/datasources/prometheus/alerting/) |
| Séries ausentes | Outbox e DLQ usam diretamente as séries coletadas. Se uma desaparecer durante um incidente, consultar `up` e **Targets** | O desaparecimento de uma métrica pode indicar falha de coleta. `keep_firing_for` dá 30 s de tolerância em um alerta já disparado. [Regras de alerta do Prometheus](https://prometheus.io/docs/prometheus/latest/configuration/alerting_rules/) |
| MS em dev e no deploy | Ativar a regra por overlay, independente do profile que sobe o serviço em dev. Agregar saúde por serviço | O deploy opta por exigir o MS. Uma réplica saudável atende à condição de disponibilidade mesmo durante a troca de endereços no DNS. |
| Validação | Usar a imagem fixada para o `promtool` e um Compose descartável para o aceite. A suíte Maven fica com o usuário | Os testes cobrem as regras com tempo simulado e com as métricas coletadas no ambiente isolado. |

## Atenção ao atualizar um ambiente existente

Com os arquivos Compose do ambiente, recrie `prometheus` e `grafana` usando `up -d --no-deps --force-recreate prometheus grafana`. Os volumes existentes guardam as amostras e o provisionamento do Grafana. Inclua o overlay `infra/docker-compose.alertas-ms.yml` se o ambiente exigir o MS. Confira os grupos em `/api/v1/rules` e na lista de alertas do Grafana.

## Como verificar

- [Seção 3G do roteiro](../../plano-testes-manuais.md#3g-alertas-operacionais-observabilidade---07).
- [Registro dos testes](../../testes/observabilidade/observabilidade-07-alertas-operacionais.md).
