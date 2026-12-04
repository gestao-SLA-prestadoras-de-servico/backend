# [observabilidade - 03] Coletar e conferir métricas do backend

**Requisitos e dependências.** RF-63 e RF-64. Usa o client e o endpoint da [observabilidade-01](observabilidade-01-autenticar-scrape-backend.md), o Prometheus e o secret da [observabilidade-02](observabilidade-02-integrar-prometheus-grafana-compose.md), os gauges do módulo outbox e o contador da rotina de violação de SLA.

## Contexto

O Prometheus passa a armazenar amostras das métricas do backend. O job usa a conta de serviço do Keycloak e o Prometheus solicita os tokens necessários durante a coleta. A prova com a rotina de violação exercita a coleta, o contador de SLA e o ciclo do mesmo evento na outbox.

## Critérios de aceite × solução

| Critério | Implementação |
| --- | --- |
| Scrape autenticado e alvo `UP` | Job `backend` coleta `/actuator/prometheus` de `backend-app:8080` a cada 15 s e usa OAuth2 com o secret em `/run/secrets/metrics_oauth_client_secret`. |
| Emissão e renovação | A conta `flowsla-metrics` obtém token por `client_credentials` no endereço interno do Keycloak. O roteiro acompanha amostras de `up` em um intervalo maior que `expires_in`. |
| Métrica de SLA | O roteiro prepara um relógio de resolução vencido e confere `sla_violacoes_total{job="backend",relogio="RESOLUCAO"}` após a rotina real. |
| Mudança nos gauges da outbox | O roteiro anota as amostras com a outbox vazia, durante a pendência e após o publicador preencher `publicado_em`. |

## Passos técnicos

1. Configurar o job `backend` em `infra/prometheus/prometheus.yml`, com token solicitado em `http://keycloak:8080/realms/flowsla/protocol/openid-connect/token`.
2. Usar `KEYCLOAK_HOSTNAME_URL` nos overlays e nos exemplos. O overlay prod exige uma URL pública e habilita `KC_HOSTNAME_BACKCHANNEL_DYNAMIC`. Dev conserva esse backchannel e tem `http://localhost:8081` como padrão. Test usa `http://keycloak:8080` como padrão.
3. Descrever o alinhamento do emissor no README e acrescentar a verificação pelo Bash ao roteiro manual.

## Decisões

| Tema | Decisão | Motivo |
| --- | --- | --- |
| Autenticação do scrape | OAuth2 nativo do Prometheus com o arquivo de secret existente | O coletor gerencia a obtenção de tokens e mantém o segredo fora do YAML versionado. |
| Emissor em produção | Configurar o hostname público e o backchannel no overlay de produção | O token solicitado pela rede do Compose conserva o emissor configurado no backend. |
| Massa de verificação | SQL para preparar um chamado e um relógio vencido na cópia, com violação e publicação feitas pela aplicação | O mesmo evento prova o contador de SLA e a atualização dos gauges, com horário de coleta e confirmação no banco. |
| Verificação | Aceite manual em dev isolado e checks automatizados documentados para execução pelo usuário | Formato aprovado para esta tarefa. |

## Atenção ao atualizar um ambiente existente

Em prod, acrescente `KEYCLOAK_HOSTNAME_URL` ao `.env` local antes de usar o Compose atualizado. Use a URL pública do Keycloak, sem `/realms/flowsla`, e mantenha `KEYCLOAK_ISSUER_URI` igual à URL base seguida desse caminho. Verifique o emissor efetivo se o realm tiver uma URL de frontend definida. O endereço interno do Keycloak continua acessível em `http://keycloak:8080`.

Se o realm já existia antes da tarefa 1, configure o client e sua credencial pelo procedimento de [atualização de realm existente](observabilidade-01-autenticar-scrape-backend.md#atenção-ao-atualizar-um-ambiente-existente). Recrie o coletor para aplicar a configuração e atualizar a montagem do secret, preservando o volume de métricas.

## Como verificar

- Aceite pelo Bash na [seção 3C do roteiro manual](../../plano-testes-manuais.md#3c-coleta-de-métricas-do-backend-observabilidade---03).
- Evidências e comandos automatizados no [registro de testes](../../testes/observabilidade/observabilidade-03-coletar-conferir-metricas-backend.md).
