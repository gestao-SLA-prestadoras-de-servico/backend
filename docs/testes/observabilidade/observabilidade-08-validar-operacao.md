# Testes — [observabilidade - 08] Validar a operação completa

**Data** 2026-12-02. **Branch** `feat/observability`. Horários de execução em America/Fortaleza.

## Matriz por ambiente

| Verificação | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Modelo de dev, test e prod | `docker compose config --quiet` com os arquivos `.example`, em cada ambiente com e sem o overlay de disponibilidade do MS | Seis modelos resolvidos sem imprimir os valores | Código 0 nas seis combinações. | Passou |
| Modelo do MS | `docker compose config --quiet` com `compose.prod.yaml` e o exemplo do MS | Modelo válido para rede externa | Código 0. | Passou |
| Arquivo local de produção | Resolver Compose base + prod com `.envs/.env.prod` | Variáveis obrigatórias preenchidas | O Compose rejeitou o arquivo com `required variable GRAFANA_ADMIN_USER is missing a value`. | Falhou |
| Produção em execução | Consultar o inventário do Docker local | Conferir saúde, alvos e dashboard se a stack já estiver acessível | A consulta mostrou dev e test. Não havia projeto de produção ativo no Docker local nem endereço remoto disponível para leitura. | Não verificado |

## Execução em dev e test

A validação usou o projeto dev existente `infra` e o projeto `flowsla-obs08-test`, ambos a partir do mesmo checkout. Test usou configuração local para separar as portas e a geração de `definitions.json`, habilitar o Swagger e executar a rotina de SLA a cada 10 s. Dev conservou a cadência padrão de 15 min. [Roteiro 3H](../../plano-testes-manuais.md#3h-validação-da-operação-completa-observabilidade---08)

| Verificação | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Provisionamento em dev e test | Consultar as APIs de saúde, datasource, dashboard e regras do Grafana | Grafana saudável, datasource `prometheus` e dashboard provisionado | Grafana 13.3.2 com banco em `ok` nos dois ambientes. Datasource `prometheus` com `manageAlerts=true`, dashboard `flowsla-observabilidade` com 20 itens em `panels` e as três regras padrão. | Passou |
| Stack e alvos em dev | `compose ps`, `/actuator/health`, `/api/v1/targets` e histórico do Flyway | Backend e dependências prontos, incluindo os quatro jobs de coleta | Backend `UP`, migração 15 com sucesso e jobs `prometheus`, `backend`, `rabbitmq` e `ms-notificacoes` com `up=1` e `lastError` vazio. | Passou |
| Stack e alvos em test | Mesmas consultas com o overlay de test e o MS inicialmente ausente | Backend e dependências prontos, três jobs ativos e série do MS ausente | Backend `UP`, migração 15 com sucesso, três alvos saudáveis e resultado vazio para `up{job="ms-notificacoes"}` antes de conectar o serviço. | Passou |
| MS conectado a test | Instância no projeto `flowsla-obs08-ms-test`, usando o Compose próprio do MS e a rede `flowsla-obs08-test` | Descoberta por DNS, scrape e porta de métricas interna | Um alvo saudável em `172.29.0.10:8081`, `up=1` e `lastError` vazio. O circuito SMTP publicou `CLOSED=1`. O container ficou apenas na rede de test e sem portas publicadas. | Passou |
| Outbox em test | Inserir evento com idade de 6 min, esperar o scrape e ligar o binding de teste | Pendência visível seguida da confirmação do publicador | Pendentes `0 → 1 → 0`, idade `0 → 369,94 s → 0` e `publicado_em` preenchido após o binding. | Passou |
| Fila e DLQ em test | Confirmar a mensagem da outbox, publicar uma segunda mensagem e rejeitar sem requeue | Fila esvazia e a segunda mensagem vai à DLQ | O `message_id` correspondeu ao evento de outbox. A fila retornou a zero, a DLQ passou de 0 a 1 e o `x-death` registrou `reason=rejected` para a fila esperada. A DLQ voltou a zero após confirmar a própria mensagem de teste. | Passou |
| SLA em test | Inserir relógio de resolução vencido e aguardar a rotina | Violação marcada, contador incrementado e evento de outbox publicado | `sla_violacoes_total{relogio="RESOLUCAO"}` chegou a 1, `violado_em = vence_em` e o registro `VIOLACAO` do chamado tinha `publicado_em` preenchido. | Passou |
| Outbox em dev | Comparar com a linha de base e observar os UUIDs dos eventos sintéticos | Aumentar o total enquanto o evento está pendente e voltar ao patamar anterior após o confirm | Havia um evento pendente de antes da validação. O primeiro script aguardou idade zero e esgotou o tempo com idade de aproximadamente 1,74 milhão de segundos. Com a comparação corrigida, o total variou de `1 → 2 → 1` e `publicado_em` dos eventos sintéticos foi preenchido. O registro preexistente foi preservado. | Passou após ajuste da checagem |
| Fila e DLQ em dev | Confirmar as mensagens sintéticas e rejeitar a segunda publicação de teste sem requeue | Fila drena e a rejeitada chega à sua DLQ | Confirmação da entrega por `message_id`. Na rejeição, fila normal em 0, DLQ em 1 com `x-death.reason=rejected`, e DLQ em 0 após a retirada da mensagem sintética. | Passou |
| Swagger UI em test | Login de gestor por OAuth2 e execução de `GET /api/usuarios/me` e `GET /api/chamados/{id}` | HTTP 200 nos dois endpoints e o chamado marcado com violação | HTTP 200 nas duas operações e `comViolacao: true` no chamado sintético. | Passou |
| Notificação de SLA em test | Correlacionar o UUID da outbox publicada com `evento_processado` no banco do MS e consultar o Prometheus | Mesmo evento com canal interno processado | Canal `INTERNA` registrado para o mesmo UUID e `notificacoes_eventos_processados_total{canal="interna"}=1`. Após a recuperação da subida, as três regras padrão ficaram inativas. | Passou |
| SLA em dev | Inserir relógio de resolução vencido e aguardar a rotina padrão | Violação marcada e contador incrementado | Depois da execução das 15h30, o contador de resolução chegou a 1 e `violado_em = vence_em`. O evento `VIOLACAO` ficou visível na outbox e foi confirmado pelo MS no passo seguinte. | Passou |
| Swagger UI em dev | Login de gestor por OAuth2 e execução de `GET /api/usuarios/me` e `GET /api/chamados/{id}` | HTTP 200 nas duas operações e chamado marcado com violação | As duas operações retornaram 200. O chamado sintético retornou `comViolacao: true`. | Passou |
| Fluxo de SLA em dev | Correlacionar a publicação da outbox com `evento_processado` no banco do MS | Mesmo evento com canal interno processado | O UUID da outbox publicada apareceu no canal `INTERNA` do MS. Ao final, somente `OutboxAntiga` seguiu em disparo, por causa da pendência preexistente. | Passou |

## Verificações automatizadas

| Verificação | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Regras de alerta | `promtool check rules` e `promtool test rules` na imagem `prom/prometheus:v3.16.0` | Quatro regras válidas e testes aprovados | Três regras padrão e uma opcional passaram na checagem. O arquivo de testes terminou com `SUCCESS`. | Passou |
| Roteiro e referência | `bash -n` nos blocos Bash, verificação de links e âncoras locais e `git diff --check` | Blocos válidos e links navegáveis | Sintaxe, links locais e espaços do diff conferidos. | Passou |
| Suíte Maven na primeira retomada | `TZ=UTC ./mvnw clean test` em cópia de build | Suíte completa com fixtures de infraestrutura | A pasta da execução ficou sem `infra/rabbitmq/topologia.json`. O `BrokerTeste` registrou `rabbitmqctl import_definitions /tmp/topologia.json` e `File /tmp/topologia.json is zero-sized`. A execução foi interrompida e a cópia foi refeita com todos os arquivos rastreados. | Falhou na preparação |
| Suíte Maven após corrigir a cópia | `TZ=UTC ./mvnw clean test` em cópia com todos os arquivos rastreados | Suíte completa sem falhas | 556 testes, 1 falha, 0 erros e 0 ignorados. `BUILD FAILURE` e código 1. As classes de outbox e processamento de evidências passaram na nova execução. | Falhou no relatório de SLA |

## Observações

- A primeira subida de dev parou com `dependency failed to start: container infra-keycloak-1 is unhealthy`. Em test, o RabbitMQ registrou `Error when reading /var/lib/rabbitmq/.erlang.cookie: eacces`. O cookie foi ajustado apenas no volume de test. Keycloak e RabbitMQ ficaram saudáveis após a inicialização e os ambientes foram retomados sem excluir seus volumes.
- Após a interrupção da sessão, os arquivos temporários da primeira execução já não estavam disponíveis. A configuração e os logs passaram a ficar em `.envs/.obs08/`, ignorado pelo Git. O acesso ao Grafana foi recuperado com uma nova senha de administração apenas em test.
- O contador do MS para o canal interno chegou a 1 também em dev. A pendência que manteve `OutboxAntiga` em disparo retornava `Sem fila de destino`. O cenário só confirmou e retirou mensagens sintéticas, e a pendência preexistente foi preservada.
- A massa dos quatro cenários foi preparada pelo Bash. O Swagger foi usado para autenticação e consulta da violação. As primeiras capturas automatizadas do Swagger pararam em `Try it out` ou aguardando a resposta do chamado. Com os controles de expansão e preenchimento ajustados, as duas operações responderam com sucesso nos dois ambientes.
- A falha da suíte completa foi `RelatorioSlaTest.shouldExportPdfWithFiltersGenerationAndAllReportSections`. A asserção registrou `but could not find: ["Nome não localizado", "12259edc-e8e5-4009-802d-131ca01f33c4"]`. O teste filtra por um técnico e espera também o UUID de outro técnico excluído pelo filtro. A mesma falha já havia sido reproduzida no commit anterior à observabilidade. No encerramento, o Surefire também registrou que a JVM de testes excedeu 30 s após `System.exit(0)`. [Registro da reprodução anterior](observabilidade-01-autenticar-scrape-backend.md#observações-e-achados)
- Ao final, dev e test continuavam em execução com quatro alvos saudáveis e Grafana com banco em `ok`. As filas sintéticas estavam vazias e os registros de teste foram mantidos para inspeção.

## Não verificado em execução

- Stack de produção, seus alvos e suas séries reais. O teste executado nesse ambiente foi somente de configuração.
- Criação completa da massa pelo Swagger e ações de fila pelo navegador. O roteiro descreve as alternativas visuais, e fila e DLQ foram exercitadas pela API do RabbitMQ Management.
- Nova simulação de falha de SMTP ou de múltiplas réplicas simultâneas do MS. Esta etapa confirmou a descoberta e a coleta do MS e acompanhou o evento de SLA até o canal interno.
