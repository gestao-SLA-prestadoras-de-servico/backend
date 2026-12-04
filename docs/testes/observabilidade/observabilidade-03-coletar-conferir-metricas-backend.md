# Testes — [observabilidade - 03] Coletar e conferir métricas do backend

**Data** 2026-11-28. **Branch** `feat/observability`.

## Verificação manual

Cópia de dev em `/tmp`, projeto Compose `flowsla-obs03-9vlck6`, credencial descartável e portas `33323` (backend), `38863` (Keycloak) e `40749` (Prometheus). A reprodução está na [seção 3C do roteiro](../../plano-testes-manuais.md#3c-coleta-de-métricas-do-backend-observabilidade---03).

| Verificação | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Primeira subida de dev | `compose up -d --wait` em cópia isolada | Dependências iniciadas | `dependency failed to start: container flowsla-obs03-9vlck6-rabbitmq-1 exited (1)`. O log do RabbitMQ mostrou `Error when reading /var/lib/rabbitmq/.erlang.cookie: eacces`. | Falhou na primeira tentativa |
| Retomada | Ajustar o dono do cookie e repetir a subida | Backend acessível após as dependências | Cookie mudou de `root:root` para `rabbitmq:rabbitmq`, modo `400`, só no volume descartável. A subida concluiu e `/actuator/health` retornou `UP`. | Passou |
| Scrape autenticado | Consultar `/api/v1/targets`, executar a consulta `up` e acessar o endpoint direto sem token | Alvo `UP`, `lastError` vazio, `up = 1`, HTTP `401` sem token | `http://backend-app:8080/actuator/prometheus`, `health: up`, erro vazio, intervalo de 15 s, `up = 1` e `401` sem token. | Passou |
| Emissão pelo endereço interno | Solicitar token pela rede Docker e mostrar somente `iss`, `aud` e `expires_in` | Emissor configurado e audiência `app-principal` | `http://localhost:38863/realms/flowsla`, `app-principal`, `300` s. | Passou |
| Renovação OAuth2 | Consultar as amostras brutas de `up` e comparar o ID do Prometheus | Mais de 300 s com `up = 1`, coletas a cada 15 s e o mesmo container | 23 amostras com valor `1` em 330 s (`13:13:39Z` a `13:19:09Z`), maior intervalo de 15 s e ID preservado. | Passou |
| Outbox vazia e alteração de estado | Consultar antes da massa e após a rotina de SLA | Pendentes `0 → 1`, idade `0 → acima de 0` | Às `13:13:24Z`, ambos `0`. Às `13:13:39Z`, `1` pendente e idade `9,380561` s. O evento `VIOLACAO` tinha `publicado_em` nulo. | Passou |
| Contador de SLA | Consultar `sla_violacoes_total{job="backend",relogio="RESOLUCAO"}` | `1` após a rotina detectar o vencimento | Série com rótulo `RESOLUCAO` e valor `1`. | Passou |
| Drenagem da outbox | Restaurar `5s`, recriar só o backend, consultar o banco e aguardar nova amostra | Evento publicado e ambos os gauges de volta a `0` | `publicado_em` preenchido às `13:19:58Z`. Nova amostra às `13:20:09Z` com os dois gauges em `0`. ID do Prometheus preservado. | Passou |
| Migrações do banco descartável | Consultar `flyway_schema_history` em `app_principal` | Histórico de migrações sem falhas | 15 migrações aplicadas com sucesso até a versão `15`. | Passou |
| Limpeza | Executar `down -v` no projeto descartável e remover a imagem do backend e a cópia | Projeto e cópia removidos | Listagens de containers, rede e volumes do projeto vazias. Imagem local da cópia e diretório temporário removidos. | Passou |

## Verificações automatizadas para execução pelo usuário

Na raiz do backend, prepare os três arquivos `.envs/.env.<ambiente>` com os valores do ambiente. A URL pública do Keycloak é obrigatória em prod. `config --quiet` deve retornar código `0` para cada overlay, sem imprimir o modelo resolvido ou iniciar containers.

```bash
for ambiente in dev test prod; do
  docker compose --env-file ".envs/.env.$ambiente" -f infra/docker-compose.yml \
    -f "infra/docker-compose.$ambiente.yml" config --quiet
done
```

Na sessão da [seção 3C](../../plano-testes-manuais.md#3c-coleta-de-métricas-do-backend-observabilidade---03), use o projeto descartável para validar o YAML com `promtool` da imagem fixada `prom/prometheus:v3.16.0`. O comando recebe a configuração e o arquivo de secret pelo Compose. O resultado esperado é `SUCCESS` e código `0`.

```bash
compose_scrape run --rm --no-deps -T --entrypoint /bin/promtool prometheus \
  check config /etc/prometheus/prometheus.yml
```

| Verificação | Resultado | Status |
| --- | --- | --- |
| `config --quiet` com dev, test e prod | Sem execução | Não verificado |
| `promtool check config` | Sem execução | Não verificado |
| Suíte `TZ=UTC ./mvnw clean test` | Sem execução | Não verificado |

## Observações e limitações

- Conforme a decisão aprovada, o aceite em execução cobre dev isolado. Test e prod ficaram sem verificação em execução.
- A primeira consulta manual às claims pelo `wget` do container Prometheus retornou `wget: bad address 'keycloak:8080'`, com `JSONDecodeError` no filtro da saída vazia. O scrape do Prometheus já estava `UP`. A tentativa seguinte usou o `curl` do MinIO na mesma rede e confirmou as claims. O roteiro usa o comando que funcionou.
- A primeira tentativa de apagar a cópia retornou `Permission denied` nos artefatos de `target/` gravados pelo container. Um container temporário removeu apenas o conteúdo desse `target/`, e o diretório da cópia foi apagado em seguida.
