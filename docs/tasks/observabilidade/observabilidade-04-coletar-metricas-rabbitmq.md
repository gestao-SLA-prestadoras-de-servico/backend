# [observabilidade - 04] Coletar métricas do RabbitMQ

**Requisitos e dependências.** RF-64, topologia de [outbox-02](../outbox/outbox-02-topologia-rabbitmq.md) e Prometheus da [observabilidade-02](observabilidade-02-integrar-prometheus-grafana-compose.md).

## Contexto

O RabbitMQ já expõe métricas no plugin `rabbitmq_prometheus`. O Prometheus passa a registrar os estados das filas e as confirmações de entrega. Essas séries permitem medir o tamanho da fila, distinguir mensagens prontas das entregas sem ACK e acompanhar a atividade dos consumidores e das DLQs.

## Critérios de aceite × solução

| Critério | Implementação |
| --- | --- |
| Scrape interno | O job `rabbitmq` usa `rabbitmq:15692/metrics/detailed` com intervalo de 15 s. O broker atende pela rede Compose, com `15692/tcp` sem binding no host. |
| Profundidade e consumidores | `queue_coarse_metrics` e `queue_consumer_count` fornecem total, prontas, sem ACK e consumidores por fila no vhost `/`. |
| Entregas e ACK | `queue_delivery_metrics` fornece os contadores de entrega em modo ACK manual e de mensagens confirmadas. A consulta `rate(...[5m])` calcula a taxa de ACK em mensagens por segundo. |
| DLQ | A mesma métrica de profundidade mostra mensagens nas filas `.dlq`. O roteiro usa o encaminhamento real pelo DLX após um NACK com `requeue=False`. |

## Passos técnicos

1. Adicionar o job ao YAML do Prometheus, usando a porta padrão do plugin e selecionando as três famílias por fila e o vhost `/`.
2. Demonstrar a coleta com duas mensagens sintéticas em `notificacoes.interna`. Conferir publicação, entrega pendente, ACK e encaminhamento à fila `notificacoes.interna.dlq` em etapas separadas.
3. Acrescentar as consultas ao README, a seção 3D ao roteiro manual e o registro da execução.

## Decisões

| Tema | Decisão | Motivo |
| --- | --- | --- |
| Escopo de métricas | `/metrics/detailed` com as famílias por fila aprovadas | A coleta traz os dados do RF-64 com menos séries. [RabbitMQ 4.1](https://www.rabbitmq.com/docs/4.1/prometheus#prometheus-endpoints-metricsdetailed) |
| Taxa de consumo | Contador de ACK do consumidor | Mede mensagens confirmadas pelo consumidor. O contador de entregas em modo ACK manual mede quando o broker entrega a mensagem. [Acknowledgements no RabbitMQ](https://www.rabbitmq.com/docs/4.1/confirms) |
| Cenário manual | Pika 1.5.0 na imagem temporária `python:3.13-alpine` do inicializador, com prefetch `1` | Permite segurar cada entrega para consultar o broker e a amostra coletada. [Pika 1.5.0](https://github.com/pika/pika/releases/tag/1.5.0) |
| Verificação | Aceite manual em dev isolado e checks automatizados documentados | Formato aprovado para esta tarefa. |

## Atenção ao atualizar um ambiente existente

Recrie o serviço `prometheus` no projeto do ambiente para carregar o YAML montado, preservando o volume. Confira o alvo `rabbitmq` após uma coleta. O fluxo usa o plugin habilitado no `enabled_plugins` e as filas do vhost `/`.

## Como verificar

- Manual pelo Bash na [seção 3D do roteiro](../../plano-testes-manuais.md#3d-coleta-de-métricas-do-rabbitmq-observabilidade---04).
- Resultados e comandos automatizados no [registro de testes](../../testes/observabilidade/observabilidade-04-coletar-metricas-rabbitmq.md).
