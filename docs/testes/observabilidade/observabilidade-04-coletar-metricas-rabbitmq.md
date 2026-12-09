# Testes — [observabilidade - 04] Coletar métricas do RabbitMQ

**Data** 2026-11-28. **Branch** `feat/observability`.

## Verificação manual

Cópia em `/tmp`, projeto Compose `flowsla-obs04-kcog4n`, credenciais descartáveis e Prometheus em `127.0.0.1:42803`. A reprodução está na [seção 3D do roteiro](../../plano-testes-manuais.md#3d-coleta-de-métricas-do-rabbitmq-observabilidade---04).

| Verificação | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Scrape interno | Consultar alvos e `up{job="rabbitmq"}` | `up = 1`, `lastError` vazio e coleta a cada 15 s | Alvo `up`, `lastError` vazio, URL `rabbitmq:15692/metrics/detailed` com as três famílias e `vhost=%2F`. Valor `1` e intervalo de 15 s. | Passou |
| Porta `15692` | Inspecionar `.HostConfig.PortBindings` e executar `rabbitmq-diagnostics -s listeners` | Listener HTTP do exporter interno e binding no host ausente | `http/prometheus` em `15692`, com `PortBindings {}` e `15692/tcp` igual a `null`. | Passou |
| A. Publicação | Publicar duas mensagens e comparar Prometheus e `rabbitmqctl` | Total `2`, prontas `2`, sem ACK `0`, consumidores `0` e DLQ `0` | Valores esperados em ambas as fontes. Amostra às `22:01:35Z`. | Passou |
| B. Primeira entrega | Iniciar consumo com ACK manual e prefetch `1` | Total `2`, prontas `1`, sem ACK `1`, consumidores `1` e DLQ `0` | Valores esperados em ambas as fontes. Às `22:03:05Z`, entregas em modo ACK manual `1` e confirmações `0`. | Passou |
| C. ACK | Confirmar a primeira mensagem e segurar a segunda | Total `1`, prontas `0`, sem ACK `1`, consumidores `1`, entregas `2` e confirmações `1` | Gauges correspondentes ao `rabbitmqctl`. Entregas `2`, confirmações `1` e DLQ `0` às `22:04:05Z`. | Passou |
| Taxa de consumo | Consultar `rate(...[5m])` no Prometheus após o ACK | Série numérica para `notificacoes.interna` | Aproximadamente `0,00349` mensagens confirmadas por segundo na janela consultada. | Passou |
| D. NACK e DLQ | Rejeitar a segunda mensagem com `requeue=False`, encerrar o consumidor e consultar as filas | Fila principal vazia, consumidores `0`, confirmações `1` e uma mensagem pronta na DLQ | Prometheus e `rabbitmqctl` concordaram. Na amostra das `22:05:05Z`, `notificacoes.interna.dlq` tinha `1` e as outras duas DLQs tinham `0`. | Passou |
| Limpeza | Executar `down -v` e filtrar containers, rede e volumes pelo projeto | Listagens vazias | Recursos do Compose removidos e diretório da cópia apagado. | Passou |

## Verificações automatizadas para execução pelo usuário

Na raiz do backend, com os três arquivos `.envs/.env.<ambiente>` preparados, `config --quiet` deve sair com código `0` em cada ambiente, sem exibir o modelo resolvido ou iniciar serviços.

```bash
for ambiente in dev test prod; do
  docker compose --env-file ".envs/.env.$ambiente" -f infra/docker-compose.yml \
    -f "infra/docker-compose.$ambiente.yml" config --quiet
done
```

Use a cópia e a função `compose_rabbit` da seção 3D para validar o YAML com `promtool` da imagem fixada `prom/prometheus:v3.16.0`. O resultado esperado é `SUCCESS` e código `0`.

```bash
compose_rabbit run --rm --no-deps -T --entrypoint /bin/promtool prometheus \
  check config /etc/prometheus/prometheus.yml
```

| Verificação | Resultado | Status |
| --- | --- | --- |
| `config --quiet` com dev, test e prod | Sem execução | Não verificado |
| `promtool check config` | Sem execução | Não verificado |
| `TZ=UTC ./mvnw clean test` | Sem execução | Não verificado |

## Observações e limitações

- A primeira execução do cliente temporário parou com `TypeError: Channel.confirm_delivery() missing 1 required positional argument: 'ack_nack_callback'`, antes de publicar. O cliente final usa o estado observado da fila para conferir a publicação. O ACK do consumidor é enviado por `basic_ack` e o NACK por `basic_nack`.
- O aceite em execução cobre dev descartável. Test e prod ficaram sem verificação em execução, conforme o formato aprovado.
