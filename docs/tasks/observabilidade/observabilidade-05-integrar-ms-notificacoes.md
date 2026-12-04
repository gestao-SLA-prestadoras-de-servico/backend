# [observabilidade - 05] Centralizar as métricas do ms-notificacoes

**Requisitos e dependências.** RF-63 e RF-65, Prometheus central da [observabilidade-02](observabilidade-02-integrar-prometheus-grafana-compose.md), métricas RabbitMQ da [observabilidade-04](observabilidade-04-coletar-metricas-rabbitmq.md) e instrumentação do MS-NOT-13.

## Contexto

O ms-notificacoes já exporta métricas de eventos, falhas e circuito SMTP. O coletor do backend passa a registrar essas séries junto com as do app-principal e as filas do RabbitMQ.

## Critérios de aceite × solução

| Critério | Implementação |
| --- | --- |
| Descoberta e coleta do MS | O job `ms-notificacoes` resolve o serviço por DNS `A` e coleta `/actuator/prometheus` na porta `8081`. Cada endereço mantém o próprio rótulo `instance`. |
| MS no ambiente integrado | O profile `ms` conecta a instância de dev à rede do backend. O `compose.prod.yaml` do MS conecta apenas o serviço à rede externa `FLOWSLA_NETWORK_NAME`, padrão `flowsla-prod`. |
| Dependências e exposição | O MS usa o banco `notificacoes`, o RabbitMQ e o Keycloak compartilhados. O SMTP vem do ambiente. Em produção, a porta `8081` permanece interna e o proxy encaminha `/notificacoes`. |
| Aposentadoria do monitoramento local | Foram retirados o Compose opcional, o provisionamento, as variáveis e o smoke antigos. O broker local mantém o plugin Prometheus e o JSON do dashboard fica como referência. |
| Contadores, pausa e retomada | O roteiro publica eventos válidos, consulta os contadores e o circuito no Prometheus central e comprova a continuidade do canal interno, a retenção do e-mail na fila e a recuperação SMTP no mesmo processo. |

## Passos técnicos

1. Adicionar o job ao YAML do Prometheus central com a descoberta DNS do coletor anterior.
2. Criar o Compose de produção e seu exemplo de ambiente no repositório do MS. Manter o arquivo `.env.prod` local ignorado.
3. Mover a lista de plugins para a configuração do RabbitMQ local do MS e remover os arquivos de monitoramento aposentados.
4. Atualizar os READMEs, o guia de operação do MS e a seção 3E do roteiro manual.

## Decisões

| Tema | Decisão | Motivo |
| --- | --- | --- |
| Descoberta | DNS `A` do nome do serviço, na porta interna `8081` | Um alvo por IP descoberto preserva as séries por réplica. [Configuração Prometheus](https://prometheus.io/docs/prometheus/latest/configuration/configuration/#dns_sd_config) |
| Implantação | Rede externa compartilhada com o backend e acesso por proxy à API | Reutiliza os serviços já provisionados e mantém a coleta na rede interna. [Redes externas no Docker Compose](https://docs.docker.com/compose/how-tos/networking/#use-an-existing-external-network) |
| Transição | Confirmar a coleta central antes de parar os dois containers antigos | Evita uma lacuna na coleta e preserva o histórico nos volumes antigos. |
| Verificação | Exercitar os dois Composes com uma instância por vez em rede descartável | Permite comprovar descoberta, isolamento e recuperação com um broker e SMTP de teste. Os comandos das suítes e validadores ficam no registro de testes. |

## Atenção ao atualizar um ambiente existente

Recrie somente o serviço `prometheus` do backend com o volume existente para carregar o YAML. Com o MS na rede compartilhada, confirme `up{job="ms-notificacoes"} = 1` e `lastError` vazio. Em seguida, pare apenas os containers Prometheus e Grafana do coletor antigo. Preserve os volumes que contêm as séries e os dados do Grafana.

Para subir o MS de produção, confirme que a rede do backend existe e que as credenciais do banco `notificacoes` e do broker correspondem às do ambiente. Encaminhe `/notificacoes` e seus subcaminhos pelo proxy e mantenha `/actuator/prometheus` acessível ao coletor central na rede interna.

## Como verificar

- Aceite integrado pelo Bash na [seção 3E do roteiro](../../plano-testes-manuais.md#3e-coleta-de-métricas-do-ms-notificacoes-observabilidade---05).
- Evidências e comandos de validação no [registro de testes](../../testes/observabilidade/observabilidade-05-integrar-ms-notificacoes.md).
