# [observabilidade - 06] Construir e validar o dashboard consolidado

**Requisitos e dependências.** RF-63, RF-64 e RF-65. Usa o Grafana da [observabilidade-02](observabilidade-02-integrar-prometheus-grafana-compose.md) e as métricas coletadas nas tarefas [03](observabilidade-03-coletar-conferir-metricas-backend.md), [04](observabilidade-04-coletar-metricas-rabbitmq.md) e [05](observabilidade-05-integrar-ms-notificacoes.md).

## Contexto

O Prometheus central já coleta os serviços e as filas. O dashboard reúne a saúde da coleta e as métricas operacionais em um endereço comum para diagnóstico.

## Critérios de aceite × solução

| Critério | Implementação |
| --- | --- |
| Dashboard consolidado | **FlowSLA — Observabilidade**, com UID `flowsla-observabilidade`, datasource `prometheus`, última hora e atualização a cada 15 s. |
| Backend | Saúde por alvo, volume e idade dos pendentes da outbox e total de violações por relógio SLA. |
| Filas e DLQs | Total, prontas, sem ACK e consumidores por fila. A taxa usa ACKs recebidos pelo RabbitMQ em cinco minutos. As DLQs de evidências e notificações têm painel próprio. |
| Notificações | Séries de eventos por canal, falhas por canal e categoria, estado e transições do circuito por instância. O estado corrente vem da série com valor `1`, e a métrica de habilitação com valor `0` mostra **Desabilitado**. |
| Ausência de dados | Métricas ausentes e taxas sem amostras suficientes aparecem como `No data` ou como lacuna em uma série com histórico. O valor numérico `0` vem da coleta. No painel de saúde, `up=0` aparece como **DOWN**. |
| Consultas e provisionamento | O roteiro consulta todas as expressões na API do Prometheus e confere o dashboard em execução antes e depois de recriar o Grafana com o mesmo volume. |

## Passos técnicos

1. Montar o arquivo do provedor e o diretório de dashboards em modo somente leitura no Grafana do Compose base.
2. Versionar o dashboard com os grupos Saúde da coleta, Backend, RabbitMQ e Notificações.
3. Atualizar o README, o roteiro 3F e o registro de validação.

## Decisões

| Tema | Decisão | Motivo |
| --- | --- | --- |
| Provisionamento | Provedor de arquivo na pasta `FlowSLA`, UID estável e edição persistente pela interface desabilitada | O JSON versionado define o dashboard, inclusive ao recriar o Grafana. [Provisionamento](https://grafana.com/docs/grafana/latest/administration/provisioning/#dashboards) |
| Taxa de consumo | Janela fixa de cinco minutos em `rabbitmq_detailed_queue_messages_acked_total` para as filas de processamento de evidências, e-mail e notificações internas | Mede confirmações do consumidor por segundo. [Funções PromQL](https://prometheus.io/docs/prometheus/latest/querying/functions/#rate) |
| Dados ausentes | Usar a indicação nativa do Grafana e manter lacunas sem preenchimento artificial | Zero observado, ausência de amostras e falha de coleta podem refletir situações diferentes. |
| Escopo e validação | Usar as métricas operacionais já validadas e executar o aceite integrado em dev isolado. A execução final da suíte completa em UTC fica com o usuário. | O aceite verifica os painéis com dados reais da cópia e a suíte cobre regressões do backend. |

## Atenção ao atualizar um ambiente existente

Recrie somente o serviço `grafana` com o Compose do ambiente para carregar as novas montagens, preservando seu volume. Na pasta **FlowSLA**, confira o dashboard com UID `flowsla-observabilidade`, o datasource `prometheus` e a saúde dos alvos.

## Como verificar

- [Seção 3F do roteiro](../../plano-testes-manuais.md#3f-dashboard-consolidado-observabilidade---06).
- [Registro dos testes](../../testes/observabilidade/observabilidade-06-dashboard-consolidado.md).
