# Testes — [observabilidade - 05] Centralizar as métricas do ms-notificacoes

**Data** 2026-11-28 em Fortaleza. **Branches** `feat/observability` nos dois repositórios, com o MS a partir de `develop`.

## Aceite manual em dev isolado

Projetos Compose `flowsla-obs05-2qol8o` e `flowsla-obs05-2qol8o-prod` em cópias de trabalho em `/tmp`, com uma rede compartilhada entre os dois projetos e volumes exclusivos. O Prometheus descartável usou `127.0.0.1:32769`. As amostras abaixo estão em UTC, em 2026-11-29. A reprodução está na [seção 3E do roteiro](../../plano-testes-manuais.md#3e-coleta-de-métricas-do-ms-notificacoes-observabilidade---05).

| Verificação | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Descoberta no dev | Subir o profile `ms`, consultar a API de alvos e `up{job="ms-notificacoes"}` | Um alvo interno saudável, erro vazio e valor `1` | `172.27.0.7:8081/actuator/prometheus`, `health: up`, `lastError` vazio e `up=1` às `00:49:31Z`. | Passou |
| Descoberta pelo Compose de produção em dev | Remover a instância de dev, subir o novo Compose na rede descartável e conferir o IP e os bindings | Um alvo saudável no IP do novo container e porta `8081` interna | A rede externa era a única do MS. O novo container recebeu o mesmo IP. `up=1` às `00:52:16Z`, `lastError` vazio e `PortBindings {}`. | Passou |
| Processamento dos dois canais | Publicar atribuição e resolução no broker descartável e consultar métricas e Mailpit | Um evento processado por canal e circuito fechado | Às `00:54:46Z`, `interna=1`, `email=1` e `CLOSED=1`. O Mailpit capturou o e-mail para `inicial@example.com`. | Passou |
| SMTP indisponível | Parar somente Mailpit, publicar resolução e atribuição novas e consultar o Prometheus e a fila | Circuito aberto, falha SMTP registrada, e-mail pendente e atribuição processada | Às `00:55:01Z`, `OPEN=1`, `indisponibilidade_smtp=1`, `email=1` e `interna=2`. A fila de e-mail tinha 1 mensagem pronta, 0 sem ACK e 0 consumidores. | Passou |
| Recuperação SMTP | Restaurar o Mailpit, conferir métricas e transições, consultar fila e e-mails | Circuito fechado, fila drenada e e-mail capturado | Às `00:55:46Z`, `CLOSED=1`, `email=2` e `interna=2`. As transições `OPEN → HALF_OPEN` e `HALF_OPEN → CLOSED` ficaram em `1` cada. A fila ficou vazia com 1 consumidor e o Mailpit capturou o e-mail para `recuperacao@example.com`. | Passou |
| Identidade do processo do MS | Comparar ID, `StartedAt` e total de reinícios antes da queda e depois da recuperação | Mesmos valores nos dois momentos | ID `c4884d7345b9…`, início `00:51:54.589809789Z` e 0 reinícios nas duas leituras. | Passou |
| Limpeza | Encerrar os dois projetos descartáveis e conferir os recursos por projeto | Containers, volumes, rede, imagens e cópia removidos | Listagens vazias para os dois projetos, tags das imagens da cópia ausentes e diretório temporário removido. | Passou |

## Observações

- Entre as duas instâncias, uma espera pela remoção imediata do alvo terminou com `Tempo esgotado: alvo_ausente`. O Prometheus ainda mostrava o IP anterior como `down`, com `connect: no route to host`. Assim que a nova instância subiu, o mesmo IP voltou a responder e o erro desapareceu. O roteiro confere o alvo pelo IP da instância que estiver em execução.
- A primeira resolução usou `inicial@example.test`. Foi encaminhada à DLQ com categoria `definitiva`, ficou sem captura e a espera terminou com `Tempo esgotado: inicial`. Uma resolução para `inicial@example.com` completou a linha de base, e a segunda resolução usou o mesmo domínio reservado.
- O Docker moveu a porta publicada do Mailpit de `32768` para `32771` ao restaurá-lo. A consulta à porta antiga retornou `curl: (7) Failed to connect`. O roteiro consulta a porta novamente após o `start`.
- O aceite usou uma instância por vez. Produção real, proxy de produção e coleta com múltiplas réplicas simultâneas ficaram sem verificação em execução.

## Validações para execução pelo usuário

Na raiz do backend, prepare os arquivos `.envs/.env.<ambiente>`. O Compose de dev com o profile `ms` usa o repositório irmão. Cada chamada de `config --quiet` deve sair com código `0`.

```bash
docker compose --profile ms --env-file .envs/.env.dev \
  -f infra/docker-compose.yml -f infra/docker-compose.dev.yml config --quiet
for ambiente in test prod; do
  docker compose --env-file ".envs/.env.$ambiente" \
    -f infra/docker-compose.yml -f "infra/docker-compose.$ambiente.yml" config --quiet
done
```

Na sessão da seção 3E, antes da limpeza, valide a configuração do Prometheus com o secret montado pelo Compose. Espere `SUCCESS` e código `0`.

```bash
compose_ms_dev run --rm --no-deps -T --entrypoint /bin/promtool prometheus \
  check config /etc/prometheus/prometheus.yml
```

Na raiz do MS, prepare `.env` e `.env.prod` a partir dos exemplos. Os dois Composes devem ser aceitos com código `0`.

```bash
docker compose --env-file .env -f compose.yaml config --quiet
docker compose --env-file .env.prod -f compose.prod.yaml config --quiet
```

Com Java 21 e Docker disponíveis, execute a suíte de cada repositório.

| Repositório | Comando na raiz |
| --- | --- |
| Backend | `TZ=UTC ./mvnw clean test` |
| ms-notifications | `TZ=UTC ./mvnw -B -Pcompleto-it clean verify` |

As chamadas de `config --quiet`, `promtool check config` e as suítes Maven ficaram sem execução, conforme o plano aprovado.
