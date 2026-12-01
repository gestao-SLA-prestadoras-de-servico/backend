# Testes — [observabilidade - 06] Construir e validar o dashboard consolidado

**Data** 2026-12-01. **Branch** `feat/observability`.

## Aceite em dev isolado

Projeto Compose `flowsla-obs06-kwk3jl`, com cópias em `/tmp`, credenciais descartáveis, rede e volumes próprios. O Prometheus usou `127.0.0.1:32780`. Os horários de coleta abaixo estão em UTC. [Seção 3F do roteiro](../../plano-testes-manuais.md#3f-dashboard-consolidado-observabilidade---06)

| Verificação | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Provisionamento e recriação | Consultar o UID pelo navegador e pela API do Grafana antes e depois de recriar o container | Dashboard na pasta FlowSLA, painel e volume preservados | A API retornou `meta.provisioned=true`, datasource das consultas `prometheus`, UID `flowsla-observabilidade` e 17 expressões. Novo container e nova porta, mesmo volume e mesmo JSON dos painéis. | Passou |
| Ausência de amostras | Abrir o intervalo inicial e consultar as expressões em `03:13:50Z` | Alvos coletados **UP**, séries ainda ausentes exibidas como `No data`, outbox em zero | Backend e RabbitMQ **UP**. Ausência de séries de SLA, MS e ACK/s. O navegador mostrou `No data` no cartão do MS e na taxa. | Passou |
| Outbox, SLA e DLQ | Inserir relógio vencido e publicar eventos válidos e um evento inválido no RabbitMQ | Outbox e SLA variam, mensagem inválida segue à DLQ | Às `03:14:59Z`, um pendente com idade de cerca de 47 s, uma violação de resolução e uma mensagem em `notificacoes.interna.dlq`. Há uma falha definitiva do canal interno. | Passou |
| Isolamento do SMTP | Parar só o Mailpit e publicar novos eventos de resolução e atribuição | Circuito aberto, falha de SMTP, e-mail pronto sem consumidor e canal interno ativo | Às `03:15:26Z`, **OPEN**, uma ocorrência de `indisponibilidade_smtp`, fila de e-mail com `1` pronta e `0` consumidores, canal interno foi de `1` para `2`. | Passou |
| Recuperação SMTP e taxa positiva | Restaurar Mailpit, comparar processo e capturar e-mail | Mesmo processo, circuito fechado, e-mail entregue e ACK/s positivo | Às `03:15:56Z`, estado **CLOSED**, fila vazia com um consumidor e duas entregas processadas por canal. O Mailpit capturou `recuperacao@example.com`. ID, início e total de reinícios do MS permaneceram iguais. O Grafana mostrou `0.0038 ops/s` para interna e e-mail no instante consultado pelo navegador. | Passou |
| Falha de coleta | Parar o MS e consultar a série e o cartão | `up=0` e **DOWN** | O Prometheus retornou `0` às `03:16:18Z`. O cartão exibiu **DOWN** para `172.28.0.10:8081`. | Passou |
| Circuito desligado | Recriar o MS com `SMTP_CIRCUIT_BREAKER_ENABLED=false` | Alvo **UP**, ramo de habilitação em zero e rótulo **Desabilitado** | A consulta B retornou `0` às `03:17:10Z`. O Grafana exibiu **Desabilitado** para a mesma instância. | Passou |
| Taxa ociosa | Aguardar uma janela completa sem confirmações e consultar o último valor | Taxa medida em `0` nas filas com série | Às `03:20:31Z`, o Prometheus retornou `0` para interna e e-mail. O Grafana exibiu `0.0000 ops/s` nas duas filas. | Passou |
| Limpeza do Compose | Executar `down -v --rmi local` e listar recursos pelo projeto | Recursos descartáveis removidos | Listagens sem containers, rede ou volumes do projeto. Imagens dos dois serviços e diretório do volume em memória também removidos. | Passou |

## Validação das expressões PromQL

As 17 expressões do [JSON provisionado](../../../infra/grafana/dashboards/flowsla-observabilidade.json) passaram na API do Prometheus. A avaliação usou consultas instantâneas para os cartões e consultas por intervalo para os gráficos. As medidas variaram conforme o cenário.

| Expressão por painel | Rótulos ou resultado conferido |
| --- | --- |
| Backend | `job=backend`, `instance=backend-app:8080`, valor `1`. |
| RabbitMQ | `job=rabbitmq`, `instance=rabbitmq:15692`, valor `1`. |
| Notificações | Vetor vazio antes de subir o MS, `1` após descoberta e `0` após parar o MS. |
| Eventos pendentes na outbox | `job=backend`, de `0` para `1`. |
| Idade do evento pendente mais antigo | `job=backend`, de `0` para `47.337411` s após a pendência. |
| Violações de SLA acumuladas | Vetor vazio inicialmente e valor `1` com `relogio=RESOLUCAO` após a rotina. |
| Mensagens em filas | Nove filas fora das DLQs no vhost `/`. E-mail passou de `0` para `1` durante a queda do SMTP e voltou a `0`. |
| Mensagens prontas | Mesmo recorte por fila. E-mail pronto chegou a `1` durante a queda. |
| Mensagens sem ACK | Mesmo recorte por fila. E-mail ficou em `0` sem ACK com o consumidor pausado. |
| Consumidores por fila | E-mail passou a `0` durante a queda e voltou a `1`. Interna manteve `1`. |
| Confirmações por segundo | Vetor vazio no início. Após a recuperação houve cerca de `0.004892` ACK/s para e-mail e interna na consulta instantânea. As duas séries chegaram a `0` após a janela sem confirmações. |
| Mensagens em DLQs | `notificacoes.interna.dlq=1`, `notificacoes.email.dlq=0` e `evidencias.processamento.dlq=0`. |
| Eventos processados acumulados | `canal=interna` e `canal=email`, ambos em `2` após recuperação. |
| Falhas acumuladas | `interna/definitiva=1` e `email/indisponibilidade_smtp=1`. |
| Estado do circuito SMTP A | `estado=OPEN` na queda e `estado=CLOSED` após recuperação. Um resultado com valor `1` para a instância. |
| Estado do circuito SMTP B | Vetor vazio enquanto habilitado. Instância com valor `0` ao desligar o circuito. |
| Transições do circuito SMTP | `CLOSED → OPEN`, `OPEN → HALF_OPEN` e `HALF_OPEN → CLOSED`, cada uma com valor `1`. |

## Validações automatizadas

| Verificação | Obtido | Status |
| --- | --- | --- |
| `docker compose config --quiet` com os overlays dev, test e prod | Código `0` nos três, usando arquivos de ambiente descartáveis. | Passou |
| `TZ=UTC ./mvnw clean test` na primeira execução | Testcontainers registrou `Timed out waiting for log output matching '.*database system is ready to accept connections.*\s'` no PostgreSQL e timeout HTTP ao aguardar o Keycloak. A execução foi interrompida com código `143` antes da nova tentativa. | Interrompido após erros |
| `TZ=UTC ./mvnw clean test` na segunda execução | 70 testes de integração concluídos, com 0 falhas e 0 erros. Execução interrompida com código `143` a pedido do usuário. A suíte completa fica para execução pelo usuário. | Parcial |

## Observações

- Na primeira subida do dev isolado, o PostgreSQL ficou `unhealthy` durante a inicialização e o comando de subida saiu com erro. O log registrou `pg_ctl: server does not shut down`. A recuperação usou um novo volume descartável e `POSTGRES_INITDB_ARGS=--no-sync` só no overlay da cópia. O Keycloak também atingiu o limite do healthcheck, registrou falha de conexão JDBC e voltou após o PostgreSQL estar pronto.
- O Grafana levou vários minutos nas migrações SQLite no disco do ambiente. A validação foi retomada com um volume nomeado apoiado em memória, exclusivo da cópia. O mesmo volume foi mantido nas recriações subsequentes.
- O primeiro acesso automatizado pelo navegador tentou ler o documento antes do carregamento. A repetição abriu o mesmo intervalo inicial e confirmou `No data` no cartão de notificações e no gráfico de taxa. Os demais cenários foram verificados no Grafana em execução.
- Execução em test e produção real ficou sem verificação. Nesses dois ambientes, o aceite cobriu a validação do modelo Compose.
