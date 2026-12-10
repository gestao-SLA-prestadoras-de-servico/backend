# Plano de testes manuais — o que já está implementado

> Cobre: [plataforma - 06] OpenAPI, [autenticação - 01] a [autenticação - 04], [auditoria - 01], [cadastro - 01], [relatorio - 02] e [observabilidade - 01] a [observabilidade - 08]. Ambiente: **dev**. Tempo estimado: 40–60 min, mais a inicialização das cópias e a espera pela validade dos tokens nas seções de observabilidade.
>
> Ferramentas: navegador (Swagger UI, console do Keycloak, Mailpit) e terminal (`curl`, `docker`). Os blocos marcados **Terminal** rodam na raiz do backend.

## 0. Preparação (ambiente limpo)

```bash
cp .envs/.env.dev.example .envs/.env.dev   # só se ainda não tiver; confira API_DOCS_ENABLED=true e SWAGGER_URL
make run-dev-down                           # apaga os dados de dev
make run-dev                                # deixe rodando; espere "Started BackendApplication"
```

| O quê              | Endereço                                                             | Credencial                                                  |
| ------------------ | -------------------------------------------------------------------- | ----------------------------------------------------------- |
| Swagger UI         | http://localhost:8080/swagger-ui.html                                | login no Authorize: `gestor` / `dev_gestor_password`        |
| Keycloak (console) | http://localhost:8081/admin                                          | `admin` / `dev_keycloak_admin_password` (realm **flowsla**) |
| Mailpit            | http://localhost:8025                                                | —                                                           |
| Banco (psql)       | `docker exec -it infra-postgres-1 psql -U postgres -d app_principal` | —                                                           |

**Como pegar o token para os testes de terminal:** no Swagger, depois do Authorize, execute qualquer endpoint. A caixa **Curl** mostra `-H 'Authorization: Bearer eyJ...'`; copie o token para a variável:

```bash
export T='cole-o-token-aqui'   # vale 5 minutos; se der 401 inesperado, pegue outro
```

### Dados de teste

| Ref.   | Tipo               | Dados                                                                                                                                                                    |
| ------ | ------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| **CA** | Cliente            | razão social `Refrigeração Norte Ltda`, e-mail `contato@norte.com.br`, endereço `Av. Santos Dumont`, `1500`, compl. `Sala 301`, `Aldeota`, `Fortaleza`, `CE`, `60150160` |
| **CB** | Cliente            | `Clima Sul Serviços Ltda`, `contato@climasul.com.br`, `Rua Barão de Studart`, `300`, `Meireles`, `Fortaleza`, `CE`, `60120000`                                           |
| **UT** | Usuário técnico    | nome `Ana Técnica`, e-mail `Ana.Tecnica@flowsla.local` (com maiúsculas de propósito), perfil `TECNICO`                                                                   |
| **UG** | Usuário gestor     | `Bruno Gestor`, `bruno.gestor@flowsla.local`, `GESTOR`                                                                                                                   |
| **UC** | Usuário cliente    | `Carla Cliente`, `carla@norte.com.br`, `CLIENTE`, `clienteId` = id de **CA**                                                                                             |
| Senha  | dos usuários novos | defina `Teste@12345` pelo link do e-mail                                                                                                                                 |

Anote os ids e `sub` que forem aparecendo:

| Ref. | id  | sub | version |
| ---- | --- | --- | ------- |
| CA   |     | —   |         |
| CB   |     | —   |         |
| UT   |     |     | —       |
| UC   |     |     | —       |

---

## 1. Documentação da API e login no Swagger ([plataforma - 06])

| #   | Passo                                                               | Resultado esperado                                                                                                                                     |
| --- | ------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------ |
| 1.1 | Abrir http://localhost:8080/swagger-ui.html                         | UI com as tags **Identidade** e **Cadastro**                                                                                                           |
| 1.2 | Clicar **Authorize** → `keycloak` → marcar `openid` → **Authorize** | Abre a tela de login do Keycloak (realm flowsla)                                                                                                       |
| 1.3 | Entrar com `gestor` / `dev_gestor_password`                         | Volta ao Swagger como "Authorized"                                                                                                                     |
| 1.4 | `GET /api/usuarios/me` → Try it out → Execute                       | 200 com `nome: Gestor Inicial`, `perfil: GESTOR`, `email: gestor@flowsla.local`                                                                        |
| 1.5 | Abrir qualquer endpoint e olhar **Responses**                       | Lista 400/401/403/500; `PUT /api/clientes/{id}` também 404 e 409; `POST /api/usuarios` também 409, 422 e 503; exemplos em Problem Details com `codigo` |
| 1.6 | Conferir que o contrato versionado existe: `docs/openapi.json`      | Arquivo com os mesmos 6 endpoints                                                                                                                      |

## 2. Keycloak e token ([autenticação - 01])

| #   | Passo                                                                                                                                                                                                                               | Resultado esperado                                                                                                                   |
| --- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------ |
| 2.1 | Console do Keycloak → realm **flowsla** → **Realm roles**                                                                                                                                                                           | `CLIENTE`, `TECNICO`, `GESTOR`                                                                                                       |
| 2.2 | **Clients**                                                                                                                                                                                                                         | `flowsla-frontend`, `flowsla-swagger`, `app-principal-admin`, `flowsla-metrics`                                                                         |
| 2.3 | **Users** → `gestor` → **Details**                                                                                                                                                                                                  | ID `0199a000-0000-7000-8000-000000000001`                                                                                            |
| 2.4 | **Terminal:** `echo "$T" \| cut -d. -f2 \| python3 -c 'import sys,base64,json;p=sys.stdin.read().strip();print(json.dumps(json.loads(base64.urlsafe_b64decode(p+"="*(-len(p)%4))),indent=2))'` (não cole o token em sites externos) | `iss` `http://localhost:8081/realms/flowsla`; `aud` contém `app-principal`; `realm_access.roles` contém `GESTOR`; `sub` igual ao 2.3 |
| 2.5 | No psql: `select sub, nome, email, perfil from usuario;`                                                                                                                                                                            | Uma linha: o gestor inicial, com o mesmo `sub`                                                                                       |

## 3. Autenticação e autorização ([autenticação - 02])

**Terminal:**

```bash
# 3.1 sem token → 401 em Problem Details
curl -i localhost:8080/api/usuarios/me
# 3.2 token adulterado → 401
curl -i localhost:8080/api/usuarios/me -H "Authorization: Bearer ${T%????}AAAA"
# 3.3 CORS: origem do frontend → 200 com Access-Control-Allow-Origin; outra origem → 403
curl -i -X OPTIONS localhost:8080/api/clientes -H 'Origin: http://localhost:5173' -H 'Access-Control-Request-Method: GET'
curl -i -X OPTIONS localhost:8080/api/clientes -H 'Origin: http://malicioso.example' -H 'Access-Control-Request-Method: GET'
```

| #   | Resultado esperado                                                                                           |
| --- | ------------------------------------------------------------------------------------------------------------ |
| 3.1 | `401`, `Content-Type: application/problem+json`, `"codigo":"NAO_AUTENTICADO"`                                |
| 3.2 | `401` `NAO_AUTENTICADO`                                                                                      |
| 3.3 | Primeiro: `200` com `Access-Control-Allow-Origin: http://localhost:5173`. Segundo: `403`, sem esse cabeçalho |

O 403 por papel errado e o 401 de usuário inativo são testados na seção 7, com o técnico criado lá.

## 3A. Scrape autenticado do backend ([observabilidade - 01])

Execute esta seção em uma cópia isolada do projeto, com nome de projeto Compose, rede e portas exclusivos. As retiradas temporárias de permissão e audiência abaixo não devem ser feitas em produção. Para um realm existente, crie primeiro o client conforme a [task](tasks/observabilidade/observabilidade-01-autenticar-scrape-backend.md#atenção-ao-atualizar-um-ambiente-existente); não é necessário executar a preparação destrutiva da seção 0.

No terminal, ajuste os endereços para a stack isolada (abaixo estão as portas padrão de dev). Informe o segredo definido em `KEYCLOAK_METRICS_CLIENT_SECRET` no arquivo de ambiente dessa stack. O token fica na variável `TM`; não o imprima nem o inclua nas evidências.

```bash
URL_TOKEN_METRICAS=http://localhost:8081/realms/flowsla/protocol/openid-connect/token
URL_BACKEND_METRICAS=http://localhost:8080
read -r -s -p 'Segredo de flowsla-metrics: ' SEGREDO_METRICAS
printf '\n'
obter_token_metricas() {
  curl --fail-with-body -sS "$URL_TOKEN_METRICAS" \
    --data-urlencode grant_type=client_credentials \
    --data-urlencode client_id=flowsla-metrics \
    --data-urlencode "client_secret=$SEGREDO_METRICAS" |
    python3 -c 'import json,sys; print(json.load(sys.stdin)["access_token"])'
}
TM="$(obter_token_metricas)"

# Sem token: 401. Autorizado: 200, conteúdo text/plain com outbox_*.
curl -i "$URL_BACKEND_METRICAS/actuator/prometheus"
curl -i "$URL_BACKEND_METRICAS/actuator/prometheus" -H "Authorization: Bearer $TM"
# O mesmo token não acessa a API de negócio: 401, usuário sem cadastro local.
curl -i "$URL_BACKEND_METRICAS/api/usuarios/me" -H "Authorization: Bearer $TM"
curl -i "$URL_BACKEND_METRICAS/api/clientes" -H "Authorization: Bearer $TM"
# Token adulterado: 401.
curl -i "$URL_BACKEND_METRICAS/actuator/prometheus" -H "Authorization: Bearer ${TM%????}AAAA"
```

| # | Ação | Resultado esperado |
| --- | --- | --- |
| 3A.1 | **Clients → flowsla-metrics**: conferir autenticação do client, Service accounts roles, Roles e Client scopes. | Client confidencial, só service account; role própria `metrics.read`; nenhum papel de negócio ou `realm-management`; Full scope allowed desligado e sem scopes padrão/opcionais. |
| 3A.2 | Conferir localmente o payload do token, sem gravar o token completo: `printf '%s' "$TM" \| python3 -c 'import sys,base64,json;t=sys.stdin.read().split(".")[1];d=json.loads(base64.urlsafe_b64decode(t+"="*(-len(t)%4)));print({k:d.get(k) for k in ("iss","aud","resource_access","realm_access")})'`. | `iss` igual ao `KEYCLOAK_ISSUER_URI` do backend; `aud` contém `app-principal`; `resource_access.flowsla-metrics.roles` contém somente `metrics.read`; sem roles administrativas/de negócio. Em dev, conferir também token obtido por `http://keycloak:8080` a partir da rede Docker: o `iss` continua sendo o público configurado. |
| 3A.3 | Executar as cinco consultas do bloco acima. | Sem token/adulterado: 401 `NAO_AUTENTICADO`; autorizado: 200 com `outbox_eventos_pendentes` e `outbox_pendente_mais_antigo_idade_seconds`; API: 401. Erros em `application/problem+json`. |
| 3A.4 | Em **Service accounts roles**, retirar `metrics.read`, obter **novo** token e consultar métricas. Restaurar a atribuição e emitir outro token ao terminar. | Sem role: 403 `ACESSO_NEGADO`; depois da restauração: 200. Token antigo conserva a role até expirar. |
| 3A.5 | Com token válido de gestor (`T`), consultar o endpoint de métricas. | 403 `ACESSO_NEGADO`; papel de negócio não concede a permissão técnica. |
| 3A.6 | Retirar temporariamente o mapper `audience-app-principal`, emitir novo token e consultar. Restaurar o mapper antes de continuar. | Token sem audiência aceita: 401. Novo token depois de restaurar: 200. |
| 3A.7 | Guardar um token autorizado e esperar seu `exp` mais 65 segundos, para ultrapassar a tolerância de relógio. Consultar métricas; depois executar `TM="$(obter_token_metricas)"` e repetir. | Token expirado: 401; token novo: 200. A renovação automática do Prometheus será validada na tarefa 3. |
| 3A.8 | Em um realm temporário de teste, criar client de serviço com role e audience mapper equivalentes; obter token desse outro realm e consultar o backend. | 401 para token de outro emissor. Não modificar o emissor aceito pelo backend para esse teste. |
| 3A.9 | Usar o token de métricas em uma operação da Admin API, por exemplo consultar `/admin/realms/flowsla/clients` no Keycloak. | 403; a conta não administra o realm. |
| 3A.10 | Aplicar a configuração pelo console em um realm já inicializado, anotando antes e depois os IDs dos clients e usuários existentes. | Recursos anteriores preservados, métricas 200; sem excluir realm, usuários ou volumes. |

Os gauges podem variar por atividade normal. Registre status, nomes de métricas e horário, sem segredo ou token. Restaure roles/mappers alterados antes de seguir. Ao concluir todas as consultas de métricas do roteiro, execute `unset TM SEGREDO_METRICAS`.

Nas seções 7H e 7L, renove `TM` com `obter_token_metricas` antes de consultar as métricas se o token tiver expirado.

## 3B. Prometheus e Grafana no Compose ([observabilidade - 02])

Esta seção começa na raiz do backend e usa uma cópia da infraestrutura em `/tmp`. Escolha duas portas livres no host, `29090` e `23000` no exemplo. Use uma nova sessão Bash para os comandos abaixo. A primeira subida pode levar vários minutos enquanto o Grafana inicializa o banco no volume novo.

```bash
copia_obs=$(mktemp -d /tmp/flowsla-observabilidade-XXXXXX)
sufixo_obs=${copia_obs##*-}
projeto_obs=flowsla-observabilidade-${sufixo_obs,,}
mkdir "$copia_obs/.envs"
cp -a infra "$copia_obs/"
cp .envs/.env.dev.example "$copia_obs/.envs/.env.dev"
cd "$copia_obs"
chmod 600 .envs/.env.dev
```

Edite `.envs/.env.dev` da cópia. Em `ENVIRONMENT`, coloque o valor de `projeto_obs` (`printf '%s\n' "$projeto_obs"`), para que a rede também seja exclusiva. Defina `PROMETHEUS_LOCAL_PORT=29090` e `GRAFANA_LOCAL_PORT=23000`. Use valores descartáveis próprios para `KEYCLOAK_METRICS_CLIENT_SECRET` e `GRAFANA_ADMIN_PASSWORD`. Use as credenciais desse arquivo no login.

```bash
compose_obs() {
  env -u ENVIRONMENT -u PROMETHEUS_LOCAL_PORT -u GRAFANA_LOCAL_PORT \
    -u GRAFANA_ADMIN_USER -u GRAFANA_ADMIN_PASSWORD -u KEYCLOAK_METRICS_CLIENT_SECRET \
    docker compose -p "$projeto_obs" --env-file .envs/.env.dev \
    -f infra/docker-compose.yml -f infra/docker-compose.dev.yml "$@"
}
compose_obs up -d --wait prometheus grafana
compose_obs ps
```

| # | Ação | Resultado esperado |
| --- | --- | --- |
| 3B.1 | Abra `http://127.0.0.1:29090/-/ready` e `http://127.0.0.1:23000/api/health`. Confira o `ps`. | Os dois containers estão saudáveis. O Prometheus está pronto e o Grafana retorna `database: ok`. |
| 3B.2 | Abra `http://127.0.0.1:23000` e entre com a conta administrativa. Em **Connections → Data sources**, abra **Prometheus**. | Login aceito. O datasource é provisionado, tem UID `prometheus`, usa `http://prometheus:9090` e seus campos ficam bloqueados para edição. |
| 3B.3 | Em **Explore**, selecione **Prometheus**, execute `up{job="prometheus"}` no modo instantâneo e anote a hora da consulta. Aguarde até o primeiro ciclo de 15 s, se necessário. | Valor `1`. |
| 3B.4 | Confira os arquivos e recursos com os comandos abaixo. | Cada serviço lê somente seu próprio arquivo de secret. O projeto tem somente dois containers, rede exclusiva, volumes `prometheus-dev` e `grafana-dev` prefixados pelo projeto e portas em `127.0.0.1`. |
| 3B.5 | Em **Profile → Preferences**, salve um tema diferente do atual. Recrie os containers com o comando abaixo e confira a preferência e o login. Em **Explore**, selecione um intervalo absoluto que inclua a hora anotada antes da recriação e consulte `up{job="prometheus"}` em modo **Range**. | A preferência salva e a série com amostras anteriores à recriação continuam disponíveis nos mesmos volumes. |

```bash
compose_obs exec -T prometheus sh -ec '
  test -r /run/secrets/metrics_oauth_client_secret
  test -s /run/secrets/metrics_oauth_client_secret
  test ! -e /run/secrets/grafana_admin_password'
compose_obs exec -T grafana sh -ec '
  test -r /run/secrets/grafana_admin_password
  test -s /run/secrets/grafana_admin_password
  test ! -e /run/secrets/metrics_oauth_client_secret'
compose_obs port prometheus 9090
compose_obs port grafana 3000
docker network ls --filter "label=com.docker.compose.project=$projeto_obs"
docker volume ls --filter "label=com.docker.compose.project=$projeto_obs"
compose_obs up -d --wait --force-recreate prometheus grafana
```

Após conferir a persistência, encerre o projeto descartável com `compose_obs down -v`, na mesma sessão e na mesma cópia. As portas devem ficar livres e as listagens de rede e volumes filtradas pelo projeto devem ficar vazias.

## 3C. Coleta de métricas do backend ([observabilidade - 03])

Faça esta verificação pelo Bash em uma cópia com banco novo. Use um projeto Compose, uma rede e portas próprios. Os comandos usam Docker Compose, `curl`, `jq` e Python 3.

**Preparação.** Na raiz do backend, copie o projeto e use o exemplo de dev como ponto de partida. Escolha portas livres para backend, Keycloak e Prometheus. Os exemplos abaixo usam `28080`, `28081` e `29090`.

```bash
copia_scrape=$(mktemp -d /tmp/flowsla-obs03-XXXXXX)
sufixo_scrape=${copia_scrape##*-}
projeto_scrape=flowsla-obs03-${sufixo_scrape,,}
git ls-files -z | tar --null -T - -cf - | tar -xf - -C "$copia_scrape"
cd "$copia_scrape"
cp .envs/.env.dev.example .envs/.env.dev
chmod 600 .envs/.env.dev
printf '%s\n' "$projeto_scrape"
```

Em `.envs/.env.dev` da cópia, substitua `ENVIRONMENT` pelo nome de projeto exibido, defina `LOCAL_PORT=127.0.0.1:28080`, `PROMETHEUS_LOCAL_PORT=29090`, `KEYCLOAK_HOSTNAME_URL=http://localhost:28081` e `KEYCLOAK_ISSUER_URI=http://localhost:28081/realms/flowsla`. Gere um segredo descartável com `openssl rand -hex 24` e use-o em `KEYCLOAK_METRICS_CLIENT_SECRET`. Para dar tempo de observar a outbox e acelerar a rotina de SLA, adicione a linha abaixo.

```dotenv
SPRING_APPLICATION_JSON='{"app.outbox.publicador.intervalo":"1h","app.chamado.rotina-violacao.cron":"*/10 * * * * *"}'
```

Crie `infra/docker-compose.verificacao.yml` na cópia. O arquivo publica o Keycloak na porta escolhida e deixa RabbitMQ, MinIO e Mailpit acessíveis pela rede interna.

```yaml
services:
  keycloak:
    ports: !override
      - "127.0.0.1:28081:8080"
  rabbitmq:
    ports: !reset []
  minio:
    ports: !reset []
  mailpit:
    ports: !reset []
```

```bash
compose_scrape() {
  env -u ENVIRONMENT -u LOCAL_PORT -u DOCKER_PORT -u PROMETHEUS_LOCAL_PORT \
    -u KEYCLOAK_HOSTNAME_URL -u KEYCLOAK_ISSUER_URI -u KEYCLOAK_METRICS_CLIENT_SECRET \
    -u SPRING_APPLICATION_JSON docker compose -p "$projeto_scrape" \
    --env-file .envs/.env.dev -f infra/docker-compose.yml \
    -f infra/docker-compose.dev.yml -f infra/docker-compose.verificacao.yml "$@"
}
compose_scrape up -d --wait --wait-timeout 360 backend-app prometheus
BASE_BACKEND=http://127.0.0.1:28080
BASE_PROMETHEUS=http://127.0.0.1:29090
consultar_scrape() {
  curl -fsSG "$BASE_PROMETHEUS/api/v1/query" --data-urlencode "query=$1"
}
amostra_scrape() {
  consultar_scrape "$1[30s]" | jq '.data.result[] | {
    metrica: .metric.__name__, instante: (.values[-1][0] | floor | todate), valor: .values[-1][1]
  }'
}
psql_scrape() {
  compose_scrape exec -T postgres sh -ec \
    'exec psql -XqAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d app_principal'
}
```

**Alvo e renovação.** Espere `curl -fsS "$BASE_BACKEND/actuator/health"` responder com `status: UP` e aguarde a primeira coleta. O alvo abaixo deve apontar para `backend-app:8080/actuator/prometheus`, com `health: up` e `lastError` vazio. A consulta deve retornar `1` e o acesso direto sem token deve retornar `401`.

```bash
curl -fsS "$BASE_PROMETHEUS/api/v1/targets" |
  jq '.data.activeTargets[] | select(.labels.job == "backend") | {health, lastError, lastScrape, scrapeUrl}'
consultar_scrape 'up{job="backend"}' | jq '.data.result'
curl -sS -o /dev/null -w '%{http_code}\n' "$BASE_BACKEND/actuator/prometheus"
prometheus_id=$(compose_scrape ps -q prometheus)
inicio_scrape=$(date +%s)

# O curl do MinIO já está na rede do Compose. O secret passa apenas pelo pipe.
compose_scrape exec -T prometheus cat /run/secrets/metrics_oauth_client_secret |
  compose_scrape exec -T minio curl -fsS --max-time 15 \
    --data-urlencode grant_type=client_credentials --data-urlencode client_id=flowsla-metrics \
    --data-urlencode client_secret@- http://keycloak:8080/realms/flowsla/protocol/openid-connect/token |
  python3 -c '
import base64, json, sys
response = json.load(sys.stdin)
payload = response["access_token"].split(".")[1]
claims = json.loads(base64.urlsafe_b64decode(payload + "=" * (-len(payload) % 4)))
print(json.dumps({"iss": claims["iss"], "aud": claims["aud"], "expires_in": response["expires_in"]}))
'
```

Confira `iss=http://localhost:28081/realms/flowsla` e audiência `app-principal`. Anote `expires_in`. Com o mesmo container do Prometheus em execução, espere pelo menos `expires_in + 30` segundos desde `inicio_scrape`. Substitua `300` abaixo pela validade observada. A duração entre a primeira e a última amostra deve superar a validade do token, todos os valores devem ser `1`, o intervalo entre coletas deve ficar próximo de 15 s e o ID do coletor deve permanecer igual.

```bash
validade_scrape=300
janela_scrape=$(($(date +%s) - inicio_scrape))
consultar_scrape "up{job=\"backend\"}[${janela_scrape}s]" |
  jq --argjson validade "$validade_scrape" '
    .data.result[0].values as $v |
    {amostras: ($v | length), duracao_s: ($v[-1][0] - $v[0][0]),
     maior_intervalo_s: ([range(1; $v | length) as $i | $v[$i][0] - $v[$i-1][0]] | max),
     todas_up: all($v[]; .[1] == "1"), passou_da_validade: (($v[-1][0] - $v[0][0]) > $validade)}'
test "$prometheus_id" = "$(compose_scrape ps -q prometheus)"
```

**Outbox e SLA.** Antes de inserir a massa, rode `amostra_scrape 'outbox_eventos_pendentes{job="backend"}'` e `amostra_scrape 'outbox_pendente_mais_antigo_idade_seconds{job="backend"}'`. Os dois valores devem ser `0`. Rode o bloco a seguir no banco descartável. Ele cria um chamado com um relógio de resolução vencido e devolve o UUID do chamado em `chamado_scrape`. A rotina da aplicação registra a violação e grava o evento de outbox.

```bash
chamado_scrape=$(psql_scrape <<'SQL'
BEGIN;
SELECT gen_random_uuid() AS cliente_id, gen_random_uuid() AS contrato_id,
       gen_random_uuid() AS chamado_id \gset

INSERT INTO cliente (id, created_at, updated_at, razao_social, email_contato, logradouro,
                     numero, bairro, cidade, uf, cep, ativo, version)
VALUES (:'cliente_id', now(), now(), 'Verificação de métricas', 'metricas@example.test',
        'Rua A', '1', 'Centro', 'Fortaleza', 'CE', '60000000', true, 0);

INSERT INTO contrato (id, created_at, updated_at, cliente_id, codigo,
                      inicio_vigencia, fim_vigencia, politica_id)
VALUES (:'contrato_id', now(), now(), :'cliente_id', 'OBS-03',
        '2000-01-01', '2100-12-31', '0199a000-0000-7000-8000-00000000c001');

INSERT INTO chamado (id, created_at, updated_at, contrato_id, cliente_id, politica_versao_id,
                     prioridade_padrao, titulo, descricao, local, estado, aberto_em, version)
VALUES (:'chamado_id', now(), now(), :'contrato_id', :'cliente_id',
        '0199a000-0000-7000-8000-00000000c002', 'NORMAL', 'Verificação do scrape',
        'Chamado descartável', 'Sala 3', 'ABERTO', now() - interval '1 hour', 0);

INSERT INTO relogio_sla (id, created_at, updated_at, chamado_id, tipo, ciclo, ativo,
                         marco_inicial, prazo_minutos, vence_em, version)
VALUES (gen_random_uuid(), now(), now(), :'chamado_id', 'RESOLUCAO', 1, true,
        now() - interval '1 hour', 30, now() - interval '30 minutes', 0);
COMMIT;

SELECT :'chamado_id';
SQL
)
printf '%s\n' "$chamado_scrape"
```

Aguarde a rotina e um novo scrape. Consulte as séries abaixo. Espere `1` evento pendente, idade positiva e `1` violação de resolução.

```bash
amostra_scrape 'outbox_eventos_pendentes{job="backend"}'
amostra_scrape 'outbox_pendente_mais_antigo_idade_seconds{job="backend"}'
amostra_scrape 'sla_violacoes_total{job="backend",relogio="RESOLUCAO"}'
```

Na cópia, mude o intervalo de `1h` para `5s` em `SPRING_APPLICATION_JSON` e recrie somente o backend com `compose_scrape up -d --no-deps --force-recreate backend-app`. Quando o backend estiver saudável, aguarde um ciclo do publicador. A consulta abaixo deve mostrar `publicado_em` preenchido para o evento.

```bash
psql_scrape <<SQL
SELECT tipo, publicado_em FROM outbox_eventos
WHERE tipo = 'VIOLACAO' AND payload->'chamado'->>'id' = '$chamado_scrape';
SQL
```

Depois de um novo scrape, os dois gauges devem voltar a `0`. Registre os valores e os horários antes e depois e encerre só o projeto descartável com `compose_scrape down -v` na mesma cópia e sessão.

## 3D. Coleta de métricas do RabbitMQ ([observabilidade - 04])

Use dois terminais Bash, Docker Compose, `curl` e `jq`. O primeiro terminal sobe a cópia e consulta as métricas. O segundo executa um cliente AMQP temporário, que espera que você confirme cada etapa com Enter.

**Terminal 1 — preparar e subir.** Na raiz do backend, crie a cópia. Use uma porta livre para o Prometheus, `29092` no exemplo. A cópia usa o mesmo vhost `/` e as mesmas filas, com rede e volumes próprios.

```bash
copia_rabbit=$(mktemp -d /tmp/flowsla-obs04-XXXXXX)
sufixo_rabbit=${copia_rabbit##*-}
projeto_rabbit=flowsla-obs04-${sufixo_rabbit,,}
git ls-files -z infra | tar --null -T - -cf - | tar -xf - -C "$copia_rabbit"
mkdir "$copia_rabbit/.envs"
cp .envs/.env.dev.example "$copia_rabbit/.envs/.env.dev"
cd "$copia_rabbit"
chmod 600 .envs/.env.dev
porta_rabbit=29092
sed -i -E '/^(ENVIRONMENT|PROMETHEUS_LOCAL_PORT|RABBITMQ_USER|RABBITMQ_PASSWORD)=/d' .envs/.env.dev
printf 'ENVIRONMENT=%s\nPROMETHEUS_LOCAL_PORT=%s\nRABBITMQ_USER=obs04\nRABBITMQ_PASSWORD=%s\n' \
  "$projeto_rabbit" "$porta_rabbit" "$(openssl rand -hex 24)" >> .envs/.env.dev

cat > infra/docker-compose.verificacao.yml <<'YAML'
services:
  rabbitmq:
    ports: !reset []
YAML
printf 'Cópia em %s\n' "$copia_rabbit"
```

Na cópia, cole a função a seguir nos dois terminais. O overlay retira o binding de administração `15672` da cópia. O broker atende o coletor pela rede interna.

```bash
compose_rabbit() {
  env -u ENVIRONMENT -u PROMETHEUS_LOCAL_PORT -u RABBITMQ_USER -u RABBITMQ_PASSWORD \
    docker compose -p "$(sed -n 's/^ENVIRONMENT=//p' .envs/.env.dev)" \
    --env-file .envs/.env.dev -f infra/docker-compose.yml \
    -f infra/docker-compose.dev.yml -f infra/docker-compose.verificacao.yml "$@"
}
```

No terminal 1, suba o RabbitMQ, seu inicializador e o Prometheus. Confirme o job `rabbitmq` com `health: up`, `lastError` vazio e URL interna em `rabbitmq:15692`. A inspeção da publicação da porta `15692/tcp` deve retornar `null`.

```bash
compose_rabbit up -d --wait --wait-timeout 180 rabbitmq prometheus
BASE_PROMETHEUS_RABBIT="http://127.0.0.1:$porta_rabbit"
curl -fsS "$BASE_PROMETHEUS_RABBIT/api/v1/targets" |
  jq '.data.activeTargets[] | select(.labels.job == "rabbitmq") | {health,lastError,lastScrape,scrapeUrl}'
docker inspect --format '{{json (index .HostConfig.PortBindings "15692/tcp")}}' \
  "$(compose_rabbit ps -q rabbitmq)"
```

Se o RabbitMQ sair na primeira tentativa, consulte `compose_rabbit logs rabbitmq`. O [registro de testes da tarefa 3](testes/observabilidade/observabilidade-03-coletar-conferir-metricas-backend.md#verificação-manual) descreve a recuperação do erro `.erlang.cookie: eacces` no volume descartável. Depois de retomar a subida, aguarde a próxima coleta.

**Terminal 1 — preparar as consultas.** A primeira consulta deve retornar `1`. A função `amostras_filas` imprime o nome da métrica, a fila, o horário UTC e o valor da última amostra. `estado_filas` traz a referência do broker nas colunas fila, total, prontas, sem ACK e consumidores.

```bash
consultar_rabbit() {
  curl -fsSG "$BASE_PROMETHEUS_RABBIT/api/v1/query" --data-urlencode "query=$1"
}
amostras_filas() {
  consultar_rabbit '{__name__=~"rabbitmq_detailed_queue_(messages|messages_ready|messages_unacked|consumers|messages_delivered_ack_total|messages_acked_total)",job="rabbitmq",vhost="/",queue=~"notificacoes[.]interna([.]dlq)?"}[30s]' |
    jq -r '.data.result[] | [.metric.__name__, .metric.queue,
      (.values[-1][0] | floor | todate), .values[-1][1]] | @tsv'
}
estado_filas() {
  compose_rabbit exec -T rabbitmq rabbitmqctl -q list_queues --no-table-headers -p / \
    name messages messages_ready messages_unacknowledged consumers |
    awk '$1 == "notificacoes.interna" || $1 == "notificacoes.interna.dlq"'
}
consultar_rabbit 'up{job="rabbitmq"}' | jq '.data.result'
estado_filas
```

**Terminal 2 — gerar as transições.** Entre no caminho da cópia exibido no terminal 1 e cole a definição de `compose_rabbit`. Crie e execute o cliente abaixo na cópia. O pacote Pika é instalado no container temporário. O cliente reutiliza as credenciais do inicializador presentes no ambiente do container.

```bash
cat > verificacao-amqp.py <<'PY'
import os
from queue import Queue

import pika

fila = "notificacoes.interna"
mensagens = Queue()
credenciais = pika.PlainCredentials(os.environ["RABBITMQ_USER"], os.environ["RABBITMQ_PASSWORD"])
conexao = pika.Connection(pika.ConnectionParameters(host="rabbitmq", credentials=credenciais))


def receber(_canal, metodo, _propriedades, corpo):
    mensagens.put((metodo.delivery_tag, corpo))


def entrega_esperada(corpo_esperado):
    tag, corpo = mensagens.get(timeout=30)
    if corpo != corpo_esperado:
        raise RuntimeError(f"Entrega inesperada: {corpo!r}")
    return tag


try:
    canal = conexao.channel()
    for corpo in (b"obs04-ack", b"obs04-dlq"):
        canal.basic_publish(exchange="notificacoes", routing_key="interna",
                            body=corpo, mandatory=True)
    input("Duas mensagens publicadas. Confira a etapa A e pressione Enter. ")

    canal.basic_qos(prefetch_count=1)
    canal.basic_consume(queue=fila, on_message_callback=receber, auto_ack=False)
    primeira = entrega_esperada(b"obs04-ack")
    input("Primeira mensagem entregue. Confira a etapa B e pressione Enter. ")

    canal.basic_ack(delivery_tag=primeira)
    segunda = entrega_esperada(b"obs04-dlq")
    input("Primeira confirmada e segunda entregue. Confira a etapa C e pressione Enter. ")

    canal.basic_nack(delivery_tag=segunda, requeue=False)
finally:
    conexao.close()

print("Segunda mensagem rejeitada e consumidor encerrado. Confira a etapa D.")
PY

compose_rabbit run --rm --no-deps --volume "$PWD/verificacao-amqp.py:/verificacao-amqp.py:ro,z" \
  --entrypoint sh rabbitmq-init -ec '
    python -m pip install --disable-pip-version-check --quiet --no-cache-dir pika==1.5.0
    exec python -u /verificacao-amqp.py
  '
```

Para cada etapa, rode `estado_filas` e `amostras_filas` no terminal 1. Aguarde uma amostra com horário posterior à ação, repetindo a consulta se necessário. Avance com Enter no terminal 2 depois de registrar os valores da etapa. A série do contador de ACK pode estar ausente antes da primeira entrega. Se interromper depois de publicar, use outra cópia descartável para repetir o cenário com filas vazias.

| Etapa | Fila `notificacoes.interna` | Confirmação de entrega | Fila `notificacoes.interna.dlq` |
| --- | --- | --- | --- |
| A. Publicação | Total 2, prontas 2, sem ACK 0, consumidores 0 | Nenhuma entrega confirmada pelo consumidor. | Total 0. |
| B. Entrega da primeira | Total 2, prontas 1, sem ACK 1, consumidores 1 | `messages_delivered_ack_total` chega a 1. | Total 0. |
| C. ACK da primeira, segunda entregue | Total 1, prontas 0, sem ACK 1, consumidores 1 | `messages_delivered_ack_total` chega a 2 e `messages_acked_total` sobe em 1. | Total 0. |
| D. NACK da segunda e encerramento do consumidor | Total 0, prontas 0, sem ACK 0, consumidores 0 | O total de ACK continua em 1. | Total 1, pronta 1. |

Para ver a taxa de consumo confirmado por fila em mensagens por segundo, consulte a expressão abaixo. A janela de cinco minutos usa as amostras disponíveis e a avaliação precisa de ao menos duas amostras da série. Para listar a profundidade das DLQs, filtre o nome da fila pelo sufixo `.dlq`.

```bash
consultar_rabbit 'rate(rabbitmq_detailed_queue_messages_acked_total{job="rabbitmq",vhost="/"}[5m])' |
  jq '.data.result'
consultar_rabbit 'rabbitmq_detailed_queue_messages{job="rabbitmq",vhost="/",queue=~".*[.]dlq"}' |
  jq '.data.result'
```

Ao terminar, encerre os recursos descartáveis com `compose_rabbit down -v` no terminal 1, dentro da cópia. O comando remove os volumes do projeto selecionado pela função.

## 3E. Coleta de métricas do ms-notificacoes ([observabilidade - 05])

Use Bash, Docker Compose, `curl`, `jq` e `openssl`. A cópia usa rede e volumes próprios e publica Prometheus, RabbitMQ Management e Mailpit somente no loopback, em portas livres escolhidas pelo Docker.

**Preparação.** Na raiz do backend, copie os dois repositórios. O caminho padrão do MS no Compose de dev é `../ms-notifications`. Inclua o novo Compose do MS na cópia mesmo se o arquivo ainda estiver fora do índice do Git.

```bash
copia_ms=$(mktemp -d /tmp/flowsla-obs05-XXXXXX)
sufixo_ms=${copia_ms##*-}
ambiente_ms=obs05-${sufixo_ms,,}
projeto_ms=flowsla-$ambiente_ms
mkdir "$copia_ms/backend" "$copia_ms/ms-notifications"
git ls-files -z | tar --null -T - -cf - | tar -xf - -C "$copia_ms/backend"
git -C ../ms-notifications ls-files --cached --others --exclude-standard -z |
  while IFS= read -r -d '' arquivo; do
    if [ -f "../ms-notifications/$arquivo" ]; then printf '%s\0' "$arquivo"; fi
  done |
  tar -C ../ms-notifications --null -T - -cf - | tar -xf - -C "$copia_ms/ms-notifications"

cd "$copia_ms/backend"
cp .envs/.env.dev.example .envs/.env.dev
chmod 600 .envs/.env.dev
sed -i -E '/^(ENVIRONMENT|KEYCLOAK_HOSTNAME_URL|KEYCLOAK_ISSUER_URI|KEYCLOAK_METRICS_CLIENT_SECRET|RABBITMQ_PASSWORD)=/d' .envs/.env.dev
printf 'ENVIRONMENT=%s\nKEYCLOAK_HOSTNAME_URL=http://keycloak:8080\nKEYCLOAK_ISSUER_URI=http://keycloak:8080/realms/flowsla\nKEYCLOAK_METRICS_CLIENT_SECRET=%s\nRABBITMQ_PASSWORD=%s\n' \
  "$ambiente_ms" "$(openssl rand -hex 24)" "$(openssl rand -hex 24)" >> .envs/.env.dev

cat > infra/docker-compose.verificacao.yml <<'YAML'
services:
  keycloak:
    ports: !reset []
  rabbitmq:
    ports: !override
      - "127.0.0.1::15672"
  mailpit:
    ports: !override
      - "127.0.0.1::8025"
  prometheus:
    ports: !override
      - "127.0.0.1::9090"
  ms-notificacoes:
    ports: !reset []
YAML

# Na cópia, empacote o JAR sem executar a suíte Maven durante o aceite manual.
sed -i 's/mvn -B verify/mvn -B -DskipTests package/' ../ms-notifications/Dockerfile
if command -v selinuxenabled >/dev/null && selinuxenabled; then
  chcon -R -t container_file_t infra/rabbitmq
fi

compose_ms_dev() {
  docker compose -p "$projeto_ms" --env-file .envs/.env.dev \
    -f infra/docker-compose.yml -f infra/docker-compose.dev.yml \
    -f infra/docker-compose.verificacao.yml --profile ms "$@"
}
compose_ms_dev up -d --wait --wait-timeout 300 ms-notificacoes prometheus
base_prom_ms="http://$(compose_ms_dev port prometheus 9090)"
base_rabbit_ms="http://$(compose_ms_dev port rabbitmq 15672)"
base_mail_ms="http://$(compose_ms_dev port mailpit 8025)"
```

**Descoberta DNS e saúde.** Execute as duas consultas abaixo. Espere um único alvo com `health: up`, `lastError` vazio e URL `http://<IP>:8081/actuator/prometheus`. A expressão `up` deve retornar `1`. Aguarde a descoberta e o primeiro scrape se a consulta estiver vazia.

```bash
alvos_ms() {
  curl -fsS "$base_prom_ms/api/v1/targets" |
    jq '.data.activeTargets[] | select(.labels.job == "ms-notificacoes") |
      {instance: .labels.instance, health, lastError, scrapeUrl}'
}
prom_ms() {
  curl -fsSG "$base_prom_ms/api/v1/query" --data-urlencode "query=$1"
}
alvos_ms
prom_ms 'up{job="ms-notificacoes"}' | jq '.data.result'
```

Remova apenas a instância de dev e execute o Compose de produção do MS na mesma rede descartável. O Mailpit simula o SMTP do deploy.

```bash
compose_ms_dev rm -sf ms-notificacoes
(
  umask 077
  {
    printf 'FLOWSLA_NETWORK_NAME=%s\n' "$projeto_ms"
    sed -n -e 's/^NOTIFICACOES_DB_USER=/DB_USERNAME=/p' \
      -e 's/^NOTIFICACOES_DB_PASSWORD=/DB_PASSWORD=/p' \
      -e 's/^RABBITMQ_USER=/RABBITMQ_USERNAME=/p' \
      -e '/^RABBITMQ_PASSWORD=/p' -e '/^KEYCLOAK_ISSUER_URI=/p' \
      -e '/^KEYCLOAK_JWK_SET_URI=/p' .envs/.env.dev
    printf '%s\n' 'CORS_ALLOWED_ORIGINS=http://localhost:4200' 'MAIL_HOST=mailpit' \
      'MAIL_PORT=1025' 'MAIL_FROM=notificacoes@example.test' 'MAIL_SMTP_AUTH=false' \
      'MAIL_STARTTLS_ENABLED=false'
  } > ../ms-notifications/.env.prod
)
compose_ms_prod() {
  docker compose -p "$projeto_ms-prod" --env-file ../ms-notifications/.env.prod \
    -f ../ms-notifications/compose.prod.yaml "$@"
}
compose_ms_prod up -d --wait --wait-timeout 300
ms_id=$(compose_ms_prod ps -q ms-notificacoes)
docker inspect -f '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}' "$ms_id"
alvos_ms
prom_ms 'up{job="ms-notificacoes"}' | jq '.data.result'
docker inspect -f '{{json .HostConfig.PortBindings}}' "$ms_id"
processo_ms() {
  docker inspect -f '{{.Id}} {{.State.StartedAt}} {{.RestartCount}}' \
    "$(compose_ms_prod ps -q ms-notificacoes)"
}
inicio_ms=$(processo_ms)
```

Confirme os mesmos resultados de descoberta no IP da nova instância e bindings vazios no container. Durante a troca, o alvo anterior pode ficar `down` até a próxima resolução bem-sucedida. Registre `inicio_ms` para a comparação após a recuperação.

**Publicação e coleta.** A função abaixo publica os exemplos de contrato no RabbitMQ descartável, com um UUID novo por evento e destinatários de e-mail fictícios. A resposta deve indicar `routed: true`. A função de amostras mostra o horário UTC de cada coleta com as respectivas etiquetas e valor.

```bash
rabbit_user_ms=$(sed -n 's/^RABBITMQ_USER=//p' .envs/.env.dev)
rabbit_senha_ms=$(sed -n 's/^RABBITMQ_PASSWORD=//p' .envs/.env.dev)
fixtures_ms=../ms-notifications/docs/contratos/exemplos/validos

publicar_ms() {
  local canal=$1 exemplo=$2 destinatario=${3:-} evento
  evento=$(jq -c --arg id "$(cat /proc/sys/kernel/random/uuid)" --arg destino "$destinatario" '
    .eventoId = $id | if $destino == "" then . else .destinatarios = [$destino] end
  ' "$fixtures_ms/$exemplo.json") || return
  jq -cn --arg rota "$canal" --arg payload "$evento" '
    {properties: {content_type: "application/json", delivery_mode: 2},
     routing_key: $rota, payload: $payload, payload_encoding: "string"}
  ' |
    curl -fsS --user "$rabbit_user_ms:$rabbit_senha_ms" -H 'Content-Type: application/json' \
      --data-binary @- "$base_rabbit_ms/api/exchanges/%2F/notificacoes/publish" |
    jq -e '.routed'
}
amostras_ms() {
  prom_ms '{job="ms-notificacoes",__name__=~"notificacoes_(eventos_processados_total|falhas_total|smtp_circuito_(estado|transicoes_total))"}[30s]' |
    jq -r '.data.result[] | select(.values | length > 0) |
      [(.values[-1][0] | floor | todate), .metric, .values[-1][1]] | map(tostring) | @tsv'
}
fila_email_ms() {
  compose_ms_dev exec -T rabbitmq rabbitmqctl -q list_queues --no-table-headers -p / \
    name messages messages_ready messages_unacknowledged consumers |
    awk '$1 == "notificacoes.email"'
}
emails_ms() {
  curl -fsS "$base_mail_ms/api/v1/messages" | jq -r '.messages[].To[].Address'
}
publicar_ms interna atribuicao
publicar_ms email resolucao inicial@example.com
```

Consulte `amostras_ms` e `emails_ms` após uma nova coleta. Espere contador de eventos igual a `1` para cada canal, circuito `CLOSED` com valor `1` e o endereço `inicial@example.com` capturado. A série de falhas aparece quando a primeira ocorrência é registrada.

**Indisponibilidade e recuperação.** Pare somente o Mailpit descartável e publique os dois eventos novos.

```bash
compose_ms_dev stop mailpit
publicar_ms email resolucao recuperacao@example.com
publicar_ms interna atribuicao
```

Após uma nova coleta, confira `amostras_ms` e `fila_email_ms`. Aguarde `OPEN = 1`, falha `canal="email",categoria="indisponibilidade_smtp"` acima de zero, contador interno em `2` e contador de e-mail ainda em `1`. Na fila de e-mail, espere uma mensagem pronta e zero consumidores. Guarde os valores antes de restaurar o Mailpit.

```bash
compose_ms_dev start mailpit
base_mail_ms="http://$(compose_ms_dev port mailpit 8025)"
```

A janela de abertura padrão é de 30 s, e a sonda roda a cada 5 s. Aguarde o consumo e uma coleta nova. Confira `CLOSED = 1`, contador interno em `2`, contador de e-mail em `2`, fila vazia com consumidor e `recuperacao@example.com` em `emails_ms`. Consulte as transições `OPEN → HALF_OPEN` e `HALF_OPEN → CLOSED` pelo contador, pois `HALF_OPEN` pode ocorrer entre dois scrapes. Compare o ID, a hora de início e o total de reinícios do container com o início do teste.

```bash
amostras_ms
fila_email_ms
emails_ms
test "$inicio_ms" = "$(processo_ms)"
```

Encerre os dois projetos descartáveis na mesma sessão. Remova primeiro o MS da rede externa e depois os volumes e a rede da cópia do backend.

```bash
compose_ms_prod down --rmi local
compose_ms_dev down -v --rmi local
docker ps -a --filter "label=com.docker.compose.project=$projeto_ms"
docker ps -a --filter "label=com.docker.compose.project=$projeto_ms-prod"
docker network ls --filter "name=^$projeto_ms$"
docker volume ls --filter "label=com.docker.compose.project=$projeto_ms"
cd -
rm -rf -- "$copia_ms"
```

## 3F. Dashboard consolidado ([observabilidade - 06])

Use Bash, `curl`, `jq`, `openssl`, Docker Compose e um navegador. Execute só esta seção para validar o painel. A cópia começa com banco e filas vazios e usa portas livres no loopback.

**Preparação.** Na raiz do backend, cole o bloco abaixo. Ele inclui o JSON do dashboard mesmo quando o arquivo ainda está fora do índice do Git. Deixe o MS para o passo seguinte, assim o Prometheus pode mostrar primeiro a ausência de amostras.

```bash
origem_obs06=$PWD
copia_obs06=$(mktemp -d /tmp/flowsla-obs06-XXXXXX)
sufixo_obs06=${copia_obs06##*-}
projeto_obs06=flowsla-obs06-${sufixo_obs06,,}
for repo in backend ms-notifications; do
  origem_repo="$origem_obs06/../$repo"
  mkdir "$copia_obs06/$repo"
  git -C "$origem_repo" ls-files --cached --others --exclude-standard -z |
    while IFS= read -r -d '' arquivo; do
      if [ -f "$origem_repo/$arquivo" ]; then printf '%s\0' "$arquivo"; fi
    done |
    tar -C "$origem_repo" --null -T - -cf - | tar -xf - -C "$copia_obs06/$repo"
done
cd "$copia_obs06/backend"
cp .envs/.env.dev.example .envs/.env.dev
chmod 600 .envs/.env.dev
sed -i -E '/^(ENVIRONMENT|KEYCLOAK_HOSTNAME_URL|KEYCLOAK_ISSUER_URI|KEYCLOAK_METRICS_CLIENT_SECRET|RABBITMQ_PASSWORD|GRAFANA_ADMIN_PASSWORD)=/d' .envs/.env.dev
printf 'ENVIRONMENT=%s\nKEYCLOAK_HOSTNAME_URL=http://keycloak:8080\nKEYCLOAK_ISSUER_URI=http://keycloak:8080/realms/flowsla\nKEYCLOAK_METRICS_CLIENT_SECRET=%s\nRABBITMQ_PASSWORD=%s\nGRAFANA_ADMIN_PASSWORD=%s\n' \
  "${projeto_obs06#flowsla-}" "$(openssl rand -hex 24)" "$(openssl rand -hex 24)" \
  "$(openssl rand -hex 24)" >> .envs/.env.dev

cat > infra/docker-compose.verificacao.yml <<'YAML'
services:
  backend-app:
    ports: !override
      - "127.0.0.1::8080"
    environment:
      SPRING_APPLICATION_JSON: '{"app.outbox.publicador.intervalo":"1h","app.chamado.rotina-violacao.cron":"*/10 * * * * *"}'
  keycloak:
    ports: !reset []
  rabbitmq:
    ports: !override
      - "127.0.0.1::15672"
  minio:
    ports: !reset []
  mailpit:
    ports: !override
      - "127.0.0.1::8025"
  prometheus:
    ports: !override
      - "127.0.0.1::9090"
  grafana:
    ports: !override
      - "127.0.0.1::3000"
  ms-notificacoes:
    ports: !reset []
    environment:
      SMTP_CIRCUIT_BREAKER_ENABLED: ${SMTP_CIRCUIT_BREAKER_ENABLED:-true}
YAML

sed -i 's/mvn -B verify/mvn -B -DskipTests package/' ../ms-notifications/Dockerfile
if command -v selinuxenabled >/dev/null && selinuxenabled; then
  chcon -R -t container_file_t infra/rabbitmq
fi

compose_dashboard() {
  docker compose -p "$projeto_obs06" --env-file .envs/.env.dev \
    -f infra/docker-compose.yml -f infra/docker-compose.dev.yml \
    -f infra/docker-compose.verificacao.yml --profile ms "$@"
}
compose_dashboard up -d --wait --wait-timeout 450 backend-app prometheus grafana
base_prom_ms="http://$(compose_dashboard port prometheus 9090)"
base_rabbit_ms="http://$(compose_dashboard port rabbitmq 15672)"
base_mail_ms="http://$(compose_dashboard port mailpit 8025)"
base_grafana="http://$(compose_dashboard port grafana 3000)"
printf 'Grafana em %s/d/flowsla-observabilidade\n' "$base_grafana"
```

Abra o endereço exibido e use as credenciais de Grafana do `.envs/.env.dev` da cópia. Após a primeira coleta bem-sucedida, os cartões de backend e RabbitMQ mostram **UP** e o cartão de notificações mostra **No data**. A outbox marca `0`. Em filas novas, as violações de SLA e a taxa de ACK ainda aparecem sem amostras.

**Gerar dados e validar o painel.** Defina a função abaixo, que aponta para o banco desta cópia.

```bash
psql_scrape() {
  compose_dashboard exec -T postgres sh -ec \
    'exec psql -XqAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d app_principal'
}
```

Use o bloco de massa de **Outbox e SLA** da seção 3C, da definição de `chamado_scrape` até o `printf`. Aguarde a outbox subir para `1`, a idade passar de zero e a série `RESOLUCAO` aparecer no painel de SLA com valor `1`. Depois, suba o MS.

```bash
compose_dashboard up -d --wait --wait-timeout 420 ms-notificacoes
```

Na seção 3E, cole o bloco de **Publicação e coleta** no mesmo terminal. Use este alias de função para que `fila_email_ms` aponte para o projeto 3F.

```bash
compose_ms_dev() { compose_dashboard "$@"; }
```

O bloco publica os eventos iniciais. Depois deles, publique também um evento inválido exclusivamente no RabbitMQ descartável para conferir a DLQ.

```bash
curl -fsS --user "$rabbit_user_ms:$rabbit_senha_ms" -H 'Content-Type: application/json' \
  --data '{"properties":{"content_type":"application/json","delivery_mode":2},"routing_key":"interna","payload":"{}","payload_encoding":"string"}' \
  "$base_rabbit_ms/api/exchanges/%2F/notificacoes/publish" | jq -e '.routed'
```

| Etapa | Ação | Resultado no Grafana |
| --- | --- | --- |
| Coleta e processamento | Atualize os painéis após os eventos iniciais e o evento inválido. | MS **UP**, um evento processado por canal, falha definitiva no canal interno e uma mensagem em `notificacoes.interna.dlq`. |
| Queda do SMTP | Siga **Indisponibilidade e recuperação** da seção 3E até antes de restaurar o Mailpit. | `OPEN` durante a maior parte da espera, falha de e-mail na categoria `indisponibilidade_smtp`, uma mensagem pronta e zero consumidores em `notificacoes.email`. O total interno sobe para `2`. |
| Recuperação | Restaure o Mailpit como na seção 3E, atualize `base_mail_ms` e confira a captura do e-mail. | `CLOSED`, consumidor e processamento de e-mail retomados, fila de e-mail vazia. O gráfico de transições mostra `OPEN → HALF_OPEN` e `HALF_OPEN → CLOSED`. A taxa de ACK de e-mail deve ficar positiva após uma coleta. |
| Falha de coleta | Execute `compose_dashboard stop ms-notificacoes` e aguarde um scrape. | O cartão de notificações mostra **DOWN**. |
| Circuito desligado | Execute `SMTP_CIRCUIT_BREAKER_ENABLED=false compose_dashboard up -d --no-deps --force-recreate --wait ms-notificacoes` e aguarde a coleta. | MS **UP** e circuito com o rótulo **Desabilitado** para a instância. |
| Ociosidade | Aguarde cinco minutos desde o último ACK e uma coleta adicional. | A última taxa das filas que confirmaram mensagens chega a `0`. As filas sem amostras suficientes continuam sem série. |
| Persistência | Anote o ID e o volume do Grafana. Execute `compose_dashboard up -d --no-deps --force-recreate --wait grafana` e atualize a porta com `compose_dashboard port grafana 3000`. | Novo ID de container, mesmo volume e mesmo dashboard provisionado pelo UID. |

**Consultar cada expressão.** Rode o bloco abaixo durante a recuperação, enquanto todas as métricas exercitadas ainda têm dados. Ele usa a API de consulta instantânea para os cartões e a API de intervalo para os gráficos. As etiquetas e os valores impressos devem corresponder aos cenários acima. A expressão `B` do circuito é vazia quando está habilitado. Repita após desabilitá-lo e confirme que `B` passa a retornar a instância com valor `0`.

```bash
(
  set -euo pipefail
  painel_json=infra/grafana/dashboards/flowsla-observabilidade.json
  agora=$(date +%s)
  jq -r '.panels[] | .title as $painel | .targets[]? |
    [$painel, .refId, (if .instant then "query" else "query_range" end), .expr] | @tsv' "$painel_json" |
  while IFS=$'\t' read -r painel ref metodo expressao; do
    parametros=()
    if [ "$metodo" = query_range ]; then
      parametros=(--data-urlencode "start=$((agora - 60))" --data-urlencode "end=$agora" --data-urlencode 'step=15')
    fi
    printf '%s (%s)\n' "$painel" "$ref"
    curl -fsSG "$base_prom_ms/api/v1/$metodo" --data-urlencode "query=$expressao" "${parametros[@]}" |
      jq -e 'if .status == "success" then
        [.data.result[] | {rotulos: .metric, valor: (.value // .values[-1])}]
      else error(.error) end'
  done
)
```

Ao terminar, encerre o projeto descartável com `compose_dashboard down -v --rmi local` na mesma cópia. Depois, volte à raiz com `cd "$origem_obs06"` e remova a cópia com `rm -rf -- "$copia_obs06"`.

## 3G. Alertas operacionais ([observabilidade - 07])

**Validar as regras.** Na raiz do backend, use a imagem fixada no Compose.

```bash
promtool_obs07() {
  docker run --rm --entrypoint /bin/promtool -v "$PWD/infra/prometheus:/work:ro,z" \
    -w /work prom/prometheus:v3.16.0 "$@"
}
promtool_obs07 check rules rules/operacionais.yml rules/ms-notificacoes.yml
promtool_obs07 test rules alertas.test.yml
```

**Preparar o dev isolado.** Use Bash, Docker Compose, `curl`, `jq`, `openssl` e um navegador. Na raiz do backend, copie os repositórios para um diretório descartável. O projeto abaixo tem rede, volumes, credenciais e portas próprios.

```bash
origem_obs07=$PWD
copia_obs07=$(mktemp -d /tmp/flowsla-obs07-XXXXXX)
sufixo_obs07=${copia_obs07##*-}
projeto_obs07=flowsla-obs07-${sufixo_obs07,,}
for repo in backend ms-notifications; do
  origem_repo="$origem_obs07/../$repo"
  mkdir "$copia_obs07/$repo"
  git -C "$origem_repo" ls-files --cached --others --exclude-standard -z |
    while IFS= read -r -d '' arquivo; do
      if [ -f "$origem_repo/$arquivo" ]; then printf '%s\0' "$arquivo"; fi
    done |
    tar -C "$origem_repo" --null -T - -cf - | tar -xf - -C "$copia_obs07/$repo"
done
cd "$copia_obs07/backend"
cp .envs/.env.dev.example .envs/.env.dev
chmod 600 .envs/.env.dev
sed -i -E '/^(ENVIRONMENT|KEYCLOAK_HOSTNAME_URL|KEYCLOAK_ISSUER_URI|KEYCLOAK_METRICS_CLIENT_SECRET|RABBITMQ_PASSWORD|GRAFANA_ADMIN_PASSWORD)=/d' .envs/.env.dev
printf 'ENVIRONMENT=%s\nKEYCLOAK_HOSTNAME_URL=http://keycloak:8080\nKEYCLOAK_ISSUER_URI=http://keycloak:8080/realms/flowsla\nKEYCLOAK_METRICS_CLIENT_SECRET=%s\nRABBITMQ_PASSWORD=%s\nGRAFANA_ADMIN_PASSWORD=%s\n' \
  "${projeto_obs07#flowsla-}" "$(openssl rand -hex 24)" "$(openssl rand -hex 24)" \
  "$(openssl rand -hex 24)" >> .envs/.env.dev

cat > infra/docker-compose.verificacao.yml <<'YAML'
services:
  backend-app:
    ports: !override ["127.0.0.1::8080"]
  keycloak:
    ports: !reset []
  rabbitmq:
    ports: !override ["127.0.0.1::15672"]
  minio:
    ports: !reset []
  mailpit:
    ports: !reset []
  prometheus:
    ports: !override ["127.0.0.1::9090"]
  grafana:
    ports: !override ["127.0.0.1::3000"]
  ms-notificacoes:
    ports: !reset []
YAML

sed -i 's/mvn -B verify/mvn -B -DskipTests package/' ../ms-notifications/Dockerfile
if command -v selinuxenabled >/dev/null && selinuxenabled; then
  chcon -R -t container_file_t infra/rabbitmq
fi
compose_obs07() {
  docker compose -p "$projeto_obs07" --env-file .envs/.env.dev \
    -f infra/docker-compose.yml -f infra/docker-compose.dev.yml \
    -f infra/docker-compose.verificacao.yml "$@"
}
compose_alertas_ms() {
  compose_obs07 -f infra/docker-compose.alertas-ms.yml "$@"
}
compose_obs07 up -d --wait --wait-timeout 450 backend-app prometheus grafana
```

Aguarde `Started BackendApplication` em `compose_obs07 logs backend-app` antes de gerar a massa. Se o RabbitMQ sair com `.erlang.cookie: eacces`, ajuste o cookie apenas no volume descartável e retome a subida.

```bash
compose_obs07 run --rm --no-deps --user root --entrypoint /bin/sh rabbitmq -ec \
  'chown rabbitmq:rabbitmq /var/lib/rabbitmq/.erlang.cookie && chmod 400 /var/lib/rabbitmq/.erlang.cookie'
compose_obs07 up -d --wait --wait-timeout 450 backend-app prometheus grafana
```

Se o Keycloak ou o Grafana atingirem o limite do healthcheck durante a inicialização, acompanhe `compose_obs07 logs -f keycloak grafana` e retome a subida quando estiverem prontos.

**Conferir os estados.** Resolva os endereços com o bloco abaixo e abra `$base_grafana_obs07/alerting/list` com a conta do Grafana da cópia. Selecione **List** para ver os indicadores **Normal**, **Pending** e **Firing** junto às regras. A API mostra o estado de cada regra, os rótulos das instâncias ativas e quando ficaram pendentes. Atualize a tela após cada mudança. Depois que backend e RabbitMQ tiverem `up=1` e terminar a janela de recuperação de eventuais alertas da subida, confira apenas as regras padrão inativas (nove desde a [observabilidade - 09]).

```bash
base_prom_obs07="http://$(compose_obs07 port prometheus 9090)"
base_rabbit_obs07="http://$(compose_obs07 port rabbitmq 15672)"
base_grafana_obs07="http://$(compose_obs07 port grafana 3000)"
rules_obs07() {
  curl -fsS "$base_prom_obs07/api/v1/rules?type=alert" |
    jq '.data.groups[] | {grupo: .name, intervalo: .interval, regras: [
      .rules[] | {name, state, health, alerts: [.alerts[] | {state, activeAt, labels}]}]}'
}
```

| Etapa | Ação | Esperado na API e no Grafana |
| --- | --- | --- |
| Alvo obrigatório | Execute `compose_obs07 stop rabbitmq`. Quando a regra disparar, execute `compose_obs07 start rabbitmq`. Aguarde a saúde do alvo antes das etapas seguintes. | `AlvoIndisponivel` pendente e disparado depois de 1 min, com `job=rabbitmq` e `instance=rabbitmq:15692`. Volta ao estado normal 30 s depois da primeira avaliação com coleta saudável. |
| Outbox | Insira o evento do bloco abaixo com uma rota ainda sem fila. Depois do disparo, ligue a rota à fila descartável para o publicador drenar o evento. | `OutboxAntiga` pendente quando a idade passar de 300 s e disparado depois de 2 min. A idade volta a 0 e o disparo permanece por 30 s. |
| DLQ | Publique e retire a mensagem do bloco abaixo. | `MensagemEmDlq` pendente e disparado depois de 1 min só para `notificacoes.interna.dlq` no vhost `/`. Após esvaziar a fila, permanece disparado por 30 s. |
| MS obrigatório | Aplique o overlay com o MS ausente, conforme o bloco abaixo. Quando o alerta disparar, suba o serviço com `--profile ms`. | Aparece a quarta regra, `MsNotificacoesIndisponivel`, pendente e disparada depois de 1 min. O primeiro scrape saudável inicia os 30 s para voltar ao estado normal. |

A janela de recuperação começa na primeira avaliação que observa o fim da condição. Inclua na espera a coleta e a avaliação, ambas a cada 15 s. Se sumir a série de outbox ou DLQ, confira `up` e **Targets** antes de concluir que a fila esvaziou.

**Dados de teste.** Os comandos abaixo operam apenas na cópia. Execute cada ação de recuperação depois de observar o disparo correspondente.

```bash
psql_obs07() {
  compose_obs07 exec -T postgres sh -ec \
    'exec psql -XqAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d app_principal'
}
rabbit_obs07() {
  local arquivo=.envs/.env.dev usuario senha
  usuario=$(sed -n 's/^RABBITMQ_USER=//p' "$arquivo")
  senha=$(sed -n 's/^RABBITMQ_PASSWORD=//p' "$arquivo")
  curl -fsS -u "$usuario:$senha" -H 'Content-Type: application/json' "$@"
}

# Outbox: evento de seis minutos com uma rota ainda sem fila.
psql_obs07 <<'SQL'
INSERT INTO outbox_eventos (id, evento_id, tipo, exchange, routing_key, payload, criado_em)
VALUES (gen_random_uuid(), gen_random_uuid(), 'TESTE_OBS07', 'notificacoes',
        'obs07.outbox', '{}', now() - interval '6 minutes');
SQL
# Depois de disparar: criar a fila e ligar a rota. O publicador pode drenar o evento.
rabbit_obs07 -X PUT -d '{"durable":false}' "$base_rabbit_obs07/api/queues/%2F/obs07.outbox"
rabbit_obs07 -X POST -d '{"routing_key":"obs07.outbox"}' \
  "$base_rabbit_obs07/api/bindings/%2F/e/notificacoes/q/obs07.outbox"
psql_obs07 <<< "SELECT publicado_em FROM outbox_eventos WHERE tipo = 'TESTE_OBS07';"

# DLQ: publicar pela DLX existente.
rabbit_obs07 -X POST -d '{"properties":{},"routing_key":"interna","payload":"obs07-dlq","payload_encoding":"string"}' \
  "$base_rabbit_obs07/api/exchanges/%2F/notificacoes.dlx/publish"
# Depois de disparar: retirar a mensagem da fila descartável.
rabbit_obs07 -X POST -d '{"count":1,"ackmode":"ack_requeue_false","encoding":"auto"}' \
  "$base_rabbit_obs07/api/queues/%2F/notificacoes.interna.dlq/get"

# MS obrigatório: recriar os dois serviços com os mesmos volumes da cópia.
compose_alertas_ms up -d --no-deps --force-recreate --wait prometheus grafana
base_prom_obs07="http://$(compose_alertas_ms port prometheus 9090)"
base_grafana_obs07="http://$(compose_alertas_ms port grafana 3000)"
rules_obs07
# Depois de disparar com o MS ausente:
compose_alertas_ms --profile ms up -d --wait --wait-timeout 300 ms-notificacoes
```

Ao terminar, execute `compose_alertas_ms --profile ms down -v --rmi local` na cópia para remover os recursos do projeto descartável. Volte à origem com `cd "$origem_obs07"`.

## 3H. Validação da operação completa ([observabilidade - 08])

Use dev e test para repetir os quatro cenários. Em cada ambiente, registre o horário e o identificador de teste, a amostra anterior e a primeira amostra posterior à ação. No Prometheus, a coleta ocorre a cada 15 s. Use dados de teste identificados e filas de teste com nome próprio. [Convenções de observabilidade](tasks/observabilidade/CONVENÇÕES_OBSERVABILIDADE.md)

### 3H.1. Preparar o ambiente

1. Na raiz do backend, escolha `dev` ou `test`. Use o arquivo local de ambiente e o nome do projeto Compose correspondente. Para descobrir o nome de um ambiente já criado, consulte `docker compose ls --all`. Se o Compose apontar uma variável obrigatória ausente, consulte o `.example` correspondente e acrescente a variável ao arquivo local com o valor do ambiente.
2. Reaproveite a stack se já estiver em execução. Se precisar subi-la, use o mesmo projeto e os volumes existentes. O PostgreSQL de test usa `tmpfs`. Mantenha o container rodando para conservar sua massa. Se dev e test coexistirem, ajuste as portas de backend, Prometheus e Grafana e confirme redes e nomes de projetos distintos. Mantenha as portas de operação de test em loopback.
3. Para o caminho pelo navegador, abra Swagger UI em `/swagger-ui/index.html`. Em test, o Swagger vem desabilitado. Para exercitá-lo localmente, habilite `API_DOCS_ENABLED=true`, configure `SWAGGER_URL` com a origem pela qual o navegador alcança o backend e registre o callback `<SWAGGER_URL>/swagger-ui/oauth2-redirect.html` no client `flowsla-swagger`. Publique o Keycloak em uma porta local acessível ao navegador e alinhe `KEYCLOAK_HOSTNAME_URL` e `KEYCLOAK_ISSUER_URI`. Preserve o JWKS interno e habilite o backchannel dinâmico no overlay local de test. Em um realm existente, confira o callback e a origem pela administração do Keycloak. [Configuração do Swagger e dos clients](../README.md#autenticação-e-autorização)

**Terminal para dev ou test.** Ajuste `ambiente` e `projeto` antes de executar. Em dev, use o profile `ms` para a parte de notificações. Test pode começar com o MS ausente.

```bash
ambiente=dev
projeto=infra
arquivo_env=".envs/.env.$ambiente"
compose_obs() {
  local perfil=()
  if [ "$ambiente" = dev ]; then perfil=(--profile ms); fi
  docker compose -p "$projeto" --env-file "$arquivo_env" \
    -f infra/docker-compose.yml -f "infra/docker-compose.$ambiente.yml" \
    "${perfil[@]}" "$@"
}
compose_obs config --quiet
compose_obs ps -a
# Execute se o ambiente selecionado ainda precisar subir:
# compose_obs up -d --wait --wait-timeout 450
compose_obs logs --tail 100 backend-app | grep -F 'Started BackendApplication'
base_api="http://$(compose_obs port backend-app 8080)"
base_api=${base_api/0.0.0.0/127.0.0.1}
base_prom="http://$(compose_obs port prometheus 9090)"
base_grafana="http://$(compose_obs port grafana 3000)"
psql_obs() {
  compose_obs exec -T postgres sh -ec \
    'exec psql -XqAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d app_principal'
}
amostra_obs() {
  curl -fsSG "$base_prom/api/v1/query" --data-urlencode "query=$1" |
    jq '.data.result[] | {rotulos: .metric, valor: .value[1]}'
}
```

Se test precisar das interfaces locais e elas ainda não estiverem publicadas, acrescente um último `-f caminho/do/overlay-local.yml` à função acima. Este é um exemplo de portas compatíveis com dev na mesma máquina. Em test, use `PROMETHEUS_LOCAL_PORT=29090`, `GRAFANA_LOCAL_PORT=23000`, `SWAGGER_URL=http://127.0.0.1:28080`, `KEYCLOAK_HOSTNAME_URL=http://127.0.0.1:28081`, `KEYCLOAK_ISSUER_URI=http://127.0.0.1:28081/realms/flowsla` e `API_DOCS_ENABLED=true` no arquivo local antes da primeira subida com esse overlay. Selecione portas livres no seu host.

O inicializador de RabbitMQ escreve `infra/rabbitmq/definitions.json`. Para subir test ao lado de dev no mesmo checkout, separe esse arquivo usando o diretório local do exemplo. Guarde o caminho enquanto o ambiente existir e reutilize-o ao retomar test.

```bash
export OBS_TEST_RABBIT_DIR=$(mktemp -d)
cp infra/rabbitmq/topologia.json "$OBS_TEST_RABBIT_DIR/"
printf '{}\n' > "$OBS_TEST_RABBIT_DIR/definitions.json"
```

```yaml
services:
  backend-app:
    ports: !override ["127.0.0.1:28080:8080"]
  keycloak:
    ports: ["127.0.0.1:28081:8080"]
    environment:
      KC_HOSTNAME_BACKCHANNEL_DYNAMIC: "true"
  rabbitmq-init:
    volumes:
      - "${OBS_TEST_RABBIT_DIR:?Defina OBS_TEST_RABBIT_DIR}:/rabbitmq:z"
  rabbitmq:
    ports: ["127.0.0.1:25672:15672"]
    volumes:
      - "${OBS_TEST_RABBIT_DIR:?Defina OBS_TEST_RABBIT_DIR}/definitions.json:/etc/rabbitmq/definitions.json:ro,z"
```

Se a subida parar no healthcheck, confira `compose_obs ps -a` e os logs do serviço e retome no mesmo projeto quando estiver pronto. Para `.erlang.cookie: eacces`, identifique o volume do container antes de corrigir a permissão. [Roteiro de alertas operacionais](#3g-alertas-operacionais-observabilidade---07)

### 3H.2. Conferir a stack e os alvos

```bash
curl -fsS "$base_api/actuator/health" | jq '.status'
curl -fsS "$base_prom/-/ready"
curl -fsS "$base_grafana/api/health" | jq '{database,version}'
curl -fsS "$base_prom/api/v1/targets" |
  jq '.data.activeTargets[] | {job: .labels.job, instance: .labels.instance, health, lastError}'
amostra_obs 'up'
curl -fsS "$base_prom/api/v1/rules?type=alert" |
  jq '.data.groups[].rules[] | {name,state,health}'
psql_obs <<< 'SELECT version, success FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank DESC LIMIT 1;'
```

| Pelo terminal | Pelo navegador | Resultado esperado |
| --- | --- | --- |
| Consulte `/actuator/health` do backend, `/-/ready`, `/api/health` e `/api/v1/targets`. | Abra `/targets` no Prometheus e **FlowSLA → FlowSLA — Observabilidade** no Grafana. | Backend `UP`, banco do Grafana `ok` e jobs `prometheus`, `backend` e `rabbitmq` saudáveis. O MS aparece quando conectado. |
| Consulte `/api/v1/rules?type=alert`. | Abra **Alerting → Alert rules** e selecione **List**. | Nove regras padrão. Se o deploy aplicar o overlay de MS obrigatório, aparecem mais quatro. Em uma stack ociosa e saudável as regras voltam a **Normal** após a janela de recuperação. |
| Consulte a versão mais recente em `flyway_schema_history` no banco `app_principal`. | No Swagger, faça **Authorize** como gestor e execute `GET /api/usuarios/me`. | Última migração aplicada com sucesso e HTTP 200 para o usuário autenticado. |

Em test, primeiro consulte `amostra_obs 'up{job="ms-notificacoes"}'` com o MS ausente. O resultado esperado é vazio. Para conferir a coleta, prepare um arquivo local do MS com `FLOWSLA_NETWORK_NAME` igual à rede **de test**, credenciais do banco `notificacoes` e broker de test, emissor do Keycloak de test e SMTP do Mailpit. O `compose.prod.yaml` do repositório irmão cria só o MS e o conecta à rede informada. Use um nome de projeto próprio para essa instância.

```bash
arquivo_ms_test=/caminho/para/arquivo-local-ms-test
ms_obs() {
  docker compose -p flowsla-ms-observabilidade-test --env-file "$arquivo_ms_test" \
    -f ../ms-notifications/compose.prod.yaml "$@"
}
ms_obs config --quiet
ms_obs up -d --wait --wait-timeout 300
amostra_obs 'up{job="ms-notificacoes"}'
amostra_obs 'notificacoes_smtp_circuito_estado{job="ms-notificacoes"} == 1'
```

Após o DNS e a primeira coleta, cada instância saudável retorna `up=1`. Consulte as etapas de descoberta e SMTP para verificar os rótulos e os sinais em mais detalhe. [Integração e coleta do MS](#3e-coleta-de-métricas-do-ms-notificacoes-observabilidade---05)

### 3H.3. Exercitar outbox, fila e DLQ

Prepare uma fila e uma DLQ com nome exclusivo no vhost `/`. Use o exchange `notificacoes` com duas chaves exclusivas. A fila normal usa esse exchange como DLX, com a chave da DLQ. Deixe o binding da fila normal para depois do scrape da pendência da outbox.

```bash
nome="obs08-$ambiente-$(openssl rand -hex 4)"
base_rabbit="http://$(compose_obs port rabbitmq 15672)"
base_rabbit=${base_rabbit/0.0.0.0/127.0.0.1}
rabbit_obs() {
  local usuario senha
  usuario=$(sed -n 's/^RABBITMQ_USER=//p' "$arquivo_env")
  senha=$(sed -n 's/^RABBITMQ_PASSWORD=//p' "$arquivo_env")
  curl -fsS -u "$usuario:$senha" -H 'Content-Type: application/json' "$@"
}
fila_obs() {
  amostra_obs "rabbitmq_detailed_queue_messages{job=\"rabbitmq\",vhost=\"/\",queue=\"$1\"}"
}
```

**Outbox pelo Bash.** Primeiro consulte `outbox_eventos_pendentes{job="backend"}` e `outbox_pendente_mais_antigo_idade_seconds{job="backend"}`. Insira um evento de seis minutos com a chave ainda sem binding. Guarde o UUID devolvido.

```bash
evento=$(psql_obs <<SQL
INSERT INTO outbox_eventos (id, evento_id, tipo, exchange, routing_key, payload, criado_em)
VALUES (gen_random_uuid(), gen_random_uuid(), 'TESTE_OBS08', 'notificacoes', '$nome',
        '{}', now() - interval '6 minutes')
RETURNING evento_id;
SQL
)
printf 'Evento de teste %s\n' "$evento"
psql_obs <<< "SELECT publicado_em, tentativas FROM outbox_eventos WHERE evento_id='$evento';"
amostra_obs 'outbox_eventos_pendentes{job="backend"}'
amostra_obs 'outbox_pendente_mais_antigo_idade_seconds{job="backend"}'
```

Aguarde um scrape enquanto `publicado_em` estiver nulo. A idade do mais antigo deve ficar acima de 300 s. Depois crie as duas filas e seus bindings.

```bash
rabbit_obs -X PUT -d '{"durable":false,"arguments":{}}' "$base_rabbit/api/queues/%2F/$nome.dlq"
rabbit_obs -X PUT -d "$(jq -nc --arg dlq "$nome.dlq" \
  '{durable:false,arguments:{"x-dead-letter-exchange":"notificacoes","x-dead-letter-routing-key":$dlq}}')" \
  "$base_rabbit/api/queues/%2F/$nome"
for destino in "$nome.dlq" "$nome"; do
  rabbit_obs -X POST -d "$(jq -nc --arg chave "$destino" '{routing_key:$chave}')" \
    "$base_rabbit/api/bindings/%2F/e/notificacoes/q/$destino"
done
psql_obs <<< "SELECT publicado_em IS NOT NULL FROM outbox_eventos WHERE evento_id='$evento';"
fila_obs "$nome"
```

Após o próximo ciclo do publicador, o banco deve retornar `t`, a fila de teste deve ter uma mensagem e os gauges da outbox devem voltar ao patamar anterior na ausência de outras pendências.

**Outbox pela interface.** No Swagger, use um chamado de teste. Como gestor, execute a atribuição a um técnico cadastrado com `POST /api/chamados/{CH}/atribuicao` e a versão atual de `GET /api/chamados/{CH}`. Acompanhe o painel de outbox e a entrega de notificação. Um evento publicado entre dois scrapes pode passar pelo fluxo sem aparecer como pendente no painel. Use a rota inicialmente sem binding do cenário Bash quando precisar observar a pendência. [Roteiro de atribuição](#7e-posicionamento-e-atribuição-chamado---06-e-chamado---07)

**Fila e DLQ pelo Bash.** Faça uma ação por vez, com um scrape entre elas. A primeira retirada confirma a mensagem produzida pela outbox. A segunda entrega testa a rejeição.

```bash
get_obs() {
  rabbit_obs -X POST -d "$(jq -nc --arg modo "$2" '{count:1,ackmode:$modo,encoding:"auto"}')" \
    "$base_rabbit/api/queues/%2F/$1/get"
}
# Confira o message_id e observe 1 → 0 na fila.
get_obs "$nome" ack_requeue_false | jq '.[0].properties.message_id'
fila_obs "$nome"

# Observe 0 → 1 na fila antes de rejeitar.
rabbit_obs -X POST -d "$(jq -nc --arg chave "$nome" \
  '{properties:{},routing_key:$chave,payload:"teste-dlq-obs08",payload_encoding:"string"}')" \
  "$base_rabbit/api/exchanges/%2F/notificacoes/publish" | jq '.routed'
fila_obs "$nome"

# Rejeite sem requeue. Confira fila em 0 e DLQ em 1 após o scrape.
get_obs "$nome" reject_requeue_false | jq '.[0].payload'
fila_obs "$nome"
fila_obs "$nome.dlq"

# Confirme na DLQ o motivo da rejeição e observe a volta a 0.
get_obs "$nome.dlq" ack_requeue_false | jq '.[0].properties.headers["x-death"]'
fila_obs "$nome.dlq"
```

**Fila e DLQ pela interface.** No RabbitMQ Management, abra **Queues and Streams**. Crie duas filas com os nomes de teste e, na fila normal, preencha os argumentos `x-dead-letter-exchange` e `x-dead-letter-routing-key`. Em **Exchanges → notificacoes**, faça os dois bindings e publique uma mensagem de teste para a chave da fila normal. Abra sua página e confirme a primeira mensagem com **Get messages**, modo **Ack message requeue false**. Publique a segunda mensagem e use **Reject requeue false**. Abra a DLQ, confira `x-death` e confirme só a mensagem de teste. Compare a profundidade em **Grafana → RabbitMQ · Filas e DLQs** ou pelo Prometheus. Para observar um consumidor com mensagem em voo e a taxa de ACK, use o cenário específico. [Coleta do RabbitMQ](#3d-coleta-de-métricas-do-rabbitmq-observabilidade---04) · [RabbitMQ HTTP API](https://www.rabbitmq.com/docs/4.1/http-api-reference)

### 3H.4. Validar violação de SLA

| Pelo Bash | Pelo Swagger UI |
| --- | --- |
| Use o bloco de massa de **Outbox e SLA** do roteiro 3C com `psql_obs` no lugar de `psql_scrape`. Ele cria um chamado de teste com o relógio de resolução vencido. Use um código de contrato exclusivo se a massa já tiver sido usada. | Como gestor, cadastre uma política de teste com prazos curtos e em ordem crescente, como resposta 2, campo 4 e resolução 6 min para a prioridade usada. Vincule a política a um contrato vigente de um cliente de teste. Como usuário desse cliente, abra um chamado pelo Swagger e aguarde o prazo do relógio que permanecer aberto e a próxima execução da rotina. |
| Registre `sla_violacoes_total{job="backend",relogio="RESOLUCAO"}` antes e depois. No banco, confira `violado_em = vence_em` e o evento `VIOLACAO` identificado pelo chamado. | Em `GET /api/chamados/{CH}`, confira o relógio em `VIOLADO` e `comViolacao: true`. Compare com o painel de violações do Grafana ou consulte a série por tipo de relógio no Prometheus. |

Os prazos da política contam minutos da janela comercial. A rotina padrão roda a cada 15 min. O teste pelo Swagger aguarda o prazo real, e o relógio vencido criado pelo Bash agiliza a preparação. [Massa SQL do SLA](#3c-coleta-de-métricas-do-backend-observabilidade---03) · [Políticas de SLA](#4b-políticas-de-sla-versionadas-cadastro---03) · [Abertura de chamado](#7d-chamados-abertura-consulta-e-prioridade-chamado---03-a-chamado---05) · [Rotina de violação](#7l-rotinas-de-violação-e-de-validação-automática-chamado---14-e-chamado---15)

### 3H.5. Conferir produção em leitura

Valide o modelo usando o arquivo autorizado de ambiente. Inclua `-f infra/docker-compose.alertas-ms.yml` antes de `config` se ele fizer parte do deploy. Se usar o exemplo, registre que a validação cobre o modelo com valores ilustrativos.

```bash
docker compose --env-file .envs/.env.prod -f infra/docker-compose.yml \
  -f infra/docker-compose.prod.yml config --quiet
```

Se produção já estiver acessível pelo caminho autorizado, consulte `/-/ready`, `/api/v1/targets`, `/api/v1/rules` e o dashboard. Registre ausência de acesso ou stack desligada como execução não verificada. Reserve as ações que geram massa ou alteram a stack para dev e test.

## 3I. Grafana instalado no host ([observabilidade - 09])

Use quando o Grafana já estiver instalado na máquina (pacote do sistema, porta 3000), em vez do Grafana do Compose. O Prometheus e o Alertmanager continuam no Compose, publicados em loopback.

1. Suba a stack com o overlay de MS. Para não tocar nos volumes de dev, use um projeto próprio: `projeto=flowsla-observabilidade`. Em um realm novo, o client `flowsla-metrics` já nasce com as duas audiências. Para usar um realm existente, faça antes o passo de atualização da [observabilidade-09](tasks/observabilidade/observabilidade-09-correcoes-revisao.md#atenção-ao-atualizar-um-ambiente-existente).

   ```bash
   docker compose -p flowsla-observabilidade --env-file .envs/.env.dev \
     -f infra/docker-compose.yml -f infra/docker-compose.dev.yml -f infra/docker-compose.alertas-ms.yml \
     --profile ms up -d --build --wait
   ```

2. Copie o datasource e o dashboard para o Grafana do host e reinicie o serviço. O datasource usa as portas padrão `19090` e `19093`. Se `PROMETHEUS_LOCAL_PORT` ou `ALERTMANAGER_LOCAL_PORT` forem outras, ajuste a cópia em `/etc/grafana`.

   ```bash
   sudo cp infra/grafana/local/prometheus.yml /etc/grafana/provisioning/datasources/flowsla.yml
   sudo cp infra/grafana/provisioning/dashboards/flowsla.yml /etc/grafana/provisioning/dashboards/flowsla.yml
   sudo install -D -m 644 -o root -g grafana infra/grafana/dashboards/flowsla-observabilidade.json \
     /var/lib/grafana/dashboards/flowsla-observabilidade.json
   sudo systemctl restart grafana-server
   ```

3. Abra `http://localhost:3000`, entre com a conta do seu Grafana e abra **Dashboards → FlowSLA → FlowSLA — Observabilidade**. Repita o `install` do JSON sempre que o dashboard mudar no repositório. O provider relê a pasta a cada 30 s.

| Verificação | Resultado esperado |
| --- | --- |
| **Connections → Data sources** | `Prometheus` passa em **Save & test**. O `Alertmanager` não tem teste de conexão no Grafana: a verificação dele é a linha de **Silences** abaixo. |
| Linha **Saúde da coleta** | Backend, RabbitMQ, Notificações, Keycloak e MinIO em **UP**. |
| **Alerting → Alert rules**, datasource Prometheus | Treze regras, nove padrão e quatro do overlay, todas **Normal** com a stack saudável. |
| **Alerting → Silences**, Alertmanager `Alertmanager` | Tela do Alertmanager carrega, sem silêncios. |

Para desfazer, remova os dois arquivos de `/etc/grafana/provisioning` e o JSON de `/var/lib/grafana/dashboards` e reinicie o `grafana-server`.

## 3J. Alertas entregues por e-mail ([observabilidade - 09])

Continue com a stack da 3I. Os e-mails chegam ao Mailpit (`http://localhost:8025` em dev) com assunto `[FIRING:1] <alerta>` e, na recuperação, `[RESOLVED]`. O Alertmanager agrupa por 30 s antes do primeiro envio. Acompanhe também `http://127.0.0.1:19093` e o Prometheus em `http://127.0.0.1:19090/alerts`.

```bash
compose_obs() {
  docker compose -p flowsla-observabilidade --env-file .envs/.env.dev \
    -f infra/docker-compose.yml -f infra/docker-compose.dev.yml -f infra/docker-compose.alertas-ms.yml \
    --profile ms "$@"
}
alertas() { curl -fsS http://127.0.0.1:19090/api/v1/alerts | jq -r '.data.alerts[] | "\(.state)\t\(.labels.alertname)\t\(.labels.queue // .labels.instance // "")"'; }
```

| Ação | Alerta esperado | Volta ao normal |
| --- | --- | --- |
| Bloquear só o usuário do backend no banco (bloco abaixo) | `BackendSemBanco` firing em 2 a 3 min: a leitura agendada espera o timeout do pool, e a regra exige 1 min de `NaN`. O backend continua `UP` e o painel de idade da outbox fica sem pontos. | Devolver o `LOGIN` ao usuário. O gauge volta a ter valor, e o e-mail `[RESOLVED]` chega no próximo agrupamento, em até 5 min. |
| `compose_obs stop postgres` | O Keycloak usa o mesmo PostgreSQL. O Prometheus não obtém token, e `AlvoIndisponivel` dispara para `backend` (e `MsNotificacoesIndisponivel`), com erro `oauth2` em **Targets**. | `compose_obs start postgres`. |
| `compose_obs stop ms-notificacoes` | `MsNotificacoesIndisponivel` e `FilasNotificacaoSemConsumidor` (email e interna) após 1 a 2 min. | `compose_obs start ms-notificacoes`. |
| `docker pause flowsla-observabilidade-mailpit-1` e um e-mail para algum cliente (atribua ou resolva um chamado pelo Swagger) | O circuito abre na primeira falha e alterna `OPEN`/`HALF_OPEN`. `CircuitoSmtpAberto` e `FilasNotificacaoSemConsumidor` (email) disparam em cerca de 5 min. Os e-mails de alerta só saem quando o Mailpit voltar. | `docker unpause flowsla-observabilidade-mailpit-1`. O circuito fecha em segundos, e a fila de e-mail drena. |
| `compose_obs stop minio` | `AlvoIndisponivel` com `job=minio` após 1 min. | `compose_obs start minio`. |
| `compose_obs stop keycloak` | `AlvoIndisponivel` com `job=keycloak` e, quando o token em cache do Prometheus expirar, também com `job=backend` e `job=ms-notificacoes`. | `compose_obs start keycloak`. |

**Backend sem banco.** Bloqueia só o usuário do backend e derruba as conexões dele; Keycloak e MS seguem normais.

```bash
usuario_app=$(grep '^DATABASE_USER=' .envs/.env.dev | cut -d= -f2)
psql_admin() { compose_obs exec -T postgres sh -c 'psql -XqAt -U "$POSTGRES_USER" -d postgres'; }
printf 'ALTER ROLE "%s" NOLOGIN;\nSELECT count(pg_terminate_backend(pid)) FROM pg_stat_activity WHERE usename = %s;\n' "$usuario_app" "'$usuario_app'" | psql_admin
# Depois de conferir o alerta e o e-mail:
printf 'ALTER ROLE "%s" LOGIN;\n' "$usuario_app" | psql_admin
```

**Scrape do MS com token.** Sem token, o MS responde 401. Pelo Prometheus, o job continua `UP`.

```bash
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:8082/actuator/prometheus   # 401
curl -fsS http://127.0.0.1:19090/api/v1/targets | jq -r '.data.activeTargets[] | "\(.labels.job)\t\(.health)\t\(.lastError)"'
```

Ao terminar, derrube só esse projeto: `compose_obs down -v`. O `-v` apaga apenas os volumes `flowsla-observabilidade_*`.

## 4. Cadastro de clientes ([cadastro - 01])

Pelo Swagger (tag **Cadastro**), logado como gestor:

| #    | Passo                                                                                                        | Resultado esperado                                                                                                           |
| ---- | ------------------------------------------------------------------------------------------------------------ | ---------------------------------------------------------------------------------------------------------------------------- |
| 4.1  | `POST /api/clientes` com **CA**                                                                              | 201, `ativo: true`, `version: 0`; anote o `id`                                                                               |
| 4.2  | `POST /api/clientes` com **CB**                                                                              | 201; anote o `id`                                                                                                            |
| 4.3  | `POST /api/clientes` com **CA**, mas `emailContato: "contato.norte.com.br"`                                  | 400 `VALIDACAO`, `erros[0].campo: emailContato`                                                                              |
| 4.4  | `POST` com **CA**, mas `uf: "ce"` e `cep: "60150-160"`                                                       | 400 com `endereco.uf` e `endereco.cep` em `erros`                                                                            |
| 4.5  | `GET /api/clientes` (sem filtros)                                                                            | `content` com CB ("Clima Sul…") e depois CA ("Refrigeração…"), em ordem de razão social; `page.size: 20`, `totalElements: 2` |
| 4.6  | `GET /api/clientes?razaoSocial=NORTE`                                                                        | Só CA (filtro sem diferenciar maiúsculas)                                                                                    |
| 4.7  | `GET /api/clientes?size=1&page=1`                                                                            | Só CA (a 2ª página de 1 item); `totalPages: 2`                                                                               |
| 4.8  | `GET /api/clientes?sort=senha`                                                                               | 400 `VALIDACAO` "Campo de ordenação inválido: senha."                                                                        |
| 4.9  | `PUT /api/clientes/{id de CB}` com os dados de CB, `razaoSocial: "Clima Sul Serviços EIRELI"` e `version: 0` | 200, `version: 1`                                                                                                            |
| 4.10 | Repetir o 4.9 com `razaoSocial: "Clima Sul Outro Nome"` e **ainda** `version: 0`                             | 409 `CONFLITO_VERSAO` (outro gestor já tinha salvo)                                                                          |
| 4.11 | `POST /api/clientes/{id de CB}/inativacao` (duas vezes)                                                      | 204 nas duas                                                                                                                 |
| 4.12 | `GET /api/clientes?ativo=false`                                                                              | Só CB, com `ativo: false` (continua no histórico)                                                                            |
| 4.13 | `POST /api/clientes/00000000-0000-0000-0000-000000000000/inativacao`                                         | 404 `RECURSO_NAO_ENCONTRADO`                                                                                                 |

## 4A. Cadastro de contratos ([cadastro - 02])

Logado como gestor. "Hoje" é a data do sistema no fuso `America/Fortaleza`.

| #    | Passo                                                                                                                          | Resultado esperado                                  |
| ---- | ------------------------------------------------------------------------------------------------------------------------------ | --------------------------------------------------- |
| 4A.1 | `POST /api/contratos` com `clienteId` = CA, `codigo: "CT-NORTE-01"`, início 1º de janeiro e fim 31 de dezembro do ano corrente | 201; anote o `id` (**KA**)                          |
| 4A.2 | `POST /api/contratos` com `clienteId` = CA, `codigo: "CT-NORTE-00"`, vigência no ano passado inteiro                           | 201 (**KV**, vencido); RN-06: CA tem dois contratos |
| 4A.3 | Repetir o 4A.1                                                                                                                 | 409 `CODIGO_CONTRATO_JA_EXISTE`                     |
| 4A.4 | `POST` com `codigo: "CT-X"`, início `2026-02-01` e fim `2026-01-31`                                                            | 400 `VALIDACAO`, `erros[0].campo: fimVigencia`      |
| 4A.5 | `POST` com `clienteId` = CB (inativo desde o 4.11), `codigo: "CT-SUL-01"`                                                      | 422 `CLIENTE_INATIVO`                               |
| 4A.6 | `POST` com `clienteId: "00000000-0000-0000-0000-000000000000"`                                                                 | 422 `CLIENTE_INEXISTENTE`                           |
| 4A.7 | `GET /api/contratos?clienteId={CA}`                                                                                            | KV e KA, nessa ordem (por código)                   |
| 4A.8 | `GET /api/contratos?clienteId={CA}&vigente=true` e depois `vigente=false`                                                      | Só KA; depois só KV                                 |

## 4B. Políticas de SLA versionadas ([cadastro - 03])

Logado como gestor. Prazos em minutos de janela (540 = 1 dia útil).

| #    | Passo                                                                                                                                                                                         | Resultado esperado                                                                                                           |
| ---- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------- |
| 4B.1 | `GET /api/politicas`                                                                                                                                                                          | A política `Padrão` (seed), versão 1: alta 120/540/1080, normal 540/1620/2700, `prioridadePadrao: NORMAL`, `criadaPor: null` |
| 4B.2 | `POST /api/politicas` com `nome: "Ouro"`, `prioridadePadrao: "ALTA"` e `prazos` `{"alta":{"resposta":60,"campo":300,"resolucao":900},"normal":{"resposta":300,"campo":900,"resolucao":1800}}` | 201, `versaoAtual.numero: 1`; anote o `id` (**PO**)                                                                          |
| 4B.3 | Repetir o 4B.2                                                                                                                                                                                | 409 `NOME_POLITICA_JA_EXISTE`                                                                                                |
| 4B.4 | `POST /api/politicas` com outro nome e `alta.resposta` igual a `alta.campo` (ex.: 300 e 300)                                                                                                  | 422 `ORDEM_PRAZOS_INVALIDA`, mensagem citando `ALTA`                                                                         |
| 4B.5 | `POST /api/politicas/{PO}/versoes` com `prioridadePadrao: "NORMAL"` e `normal.campo` maior que `normal.resolucao`                                                                             | 422 `ORDEM_PRAZOS_INVALIDA`, citando `NORMAL`                                                                                |
| 4B.6 | `POST /api/politicas/{PO}/versoes` com os prazos do 4B.2 trocando `alta.resposta` para 90                                                                                                     | 201, `numero: 2`                                                                                                             |
| 4B.7 | `GET /api/politicas/{PO}/versoes`                                                                                                                                                             | Versões 2 e 1, nessa ordem; a 1 ainda com `alta.resposta: 60`                                                                |
| 4B.8 | No psql: `update politica_sla_versao set resposta_alta = 1;`                                                                                                                                  | Erro "Versão de política de SLA não pode ser alterada nem removida (RN-04)."                                                 |
| 4B.9 | No psql: `select operacao, entidade_tipo, dados from auditoria where entidade_id = '{PO}';`                                                                                                   | 2 linhas `ALTERACAO_POLITICA` / `POLITICA_SLA`, com `versao` 1 e 2                                                           |

## 4C. Política do contrato ([cadastro - 04])

Logado como gestor; usa KA (4A.1) e PO (4B.2).

| #    | Passo                                                                                                                  | Resultado esperado                                                             |
| ---- | ---------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------ |
| 4C.1 | `GET /api/contratos?clienteId={CA}`                                                                                    | KA com `politicaId: null` (ainda não recebe chamados, RN-03)                   |
| 4C.2 | `PUT /api/contratos/{KA}/politica` com `{"politicaId": "0199a000-0000-7000-8000-00000000c001"}` (Padrão)               | 200, `politicaId` da Padrão                                                    |
| 4C.3 | Repetir o 4C.2                                                                                                         | 200, sem novo registro de auditoria                                            |
| 4C.4 | `PUT /api/contratos/{KA}/politica` com `{"politicaId": "{PO}"}`                                                        | 200, `politicaId` = PO (substitui a Padrão)                                    |
| 4C.5 | `PUT /api/contratos/{KA}/politica` com um `politicaId` aleatório                                                       | 422 `POLITICA_INEXISTENTE`                                                     |
| 4C.6 | `PUT /api/contratos/00000000-0000-0000-0000-000000000000/politica` com a Padrão                                        | 404 `RECURSO_NAO_ENCONTRADO`                                                   |
| 4C.7 | No psql: `select dados from auditoria where entidade_tipo = 'CONTRATO' and entidade_id = '{KA}' order by ocorrido_em;` | 2 linhas `ALTERACAO_POLITICA`: `politicaAnterior` nula → Padrão, e Padrão → PO |

## 5. Cadastro de usuários ([autenticação - 04] + [autenticação - 03])

Pelo Swagger (tag **Identidade**), `POST /api/usuarios`:

| #    | Passo                                                                                                | Resultado esperado                                                                                                                   |
| ---- | ---------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------ |
| 5.1  | Corpo **UT**                                                                                         | 201; `email: "ana.tecnica@flowsla.local"` (em minúsculas); `perfil: TECNICO`; `emailDefinicaoSenhaEnviado: true`. Anote `id` e `sub` |
| 5.2  | Corpo **UG**                                                                                         | 201                                                                                                                                  |
| 5.3  | Corpo **UC** (com `clienteId` de CA)                                                                 | 201 com `clienteId` de CA                                                                                                            |
| 5.4  | **UT** de novo, com `email: "ANA.TECNICA@flowsla.local"`                                             | 409 `USUARIO_JA_EXISTE`                                                                                                              |
| 5.5  | `{"nome":"Sem Empresa","email":"sem.empresa@x.local","perfil":"CLIENTE"}`                            | 422 `CLIENTE_OBRIGATORIO`                                                                                                            |
| 5.6  | Igual ao 5.5 com `"clienteId":"00000000-0000-0000-0000-000000000000"`                                | 422 `CLIENTE_INEXISTENTE`                                                                                                            |
| 5.7  | Igual ao 5.5 com `clienteId` de **CB** (inativo)                                                     | 422 `CLIENTE_INATIVO`                                                                                                                |
| 5.8  | `{"nome":"Técnico Errado","email":"tec.errado@x.local","perfil":"TECNICO","clienteId":"<id de CA>"}` | 422 `CLIENTE_NAO_PERMITIDO`                                                                                                          |
| 5.9  | `{"nome":"","email":"invalido","perfil":null}`                                                       | 400 `VALIDACAO` com `nome`, `email` e `perfil`                                                                                       |
| 5.10 | Keycloak → **Users**                                                                                 | `ana.tecnica@flowsla.local`, `bruno.gestor@flowsla.local`, `carla@norte.com.br`, e **nenhum** dos e-mails de 5.5 a 5.8               |
| 5.11 | Keycloak → `ana.tecnica@...` → **Role mapping**                                                      | `TECNICO`                                                                                                                            |
| 5.12 | Mailpit                                                                                              | 3 e-mails "Update Your Account" (Ana, Bruno, Carla)                                                                                  |
| 5.13 | No e-mail da **Ana**, clicar no link e definir a senha `Teste@12345`                                 | Keycloak confirma a atualização                                                                                                      |
| 5.14 | No e-mail da **Carla**, definir `Teste@12345`                                                        | idem                                                                                                                                 |

**Conta órfã (conferência opcional):** no console do Keycloak, crie à mão o usuário `orfa@flowsla.local` (username e e-mail iguais). Depois faça `POST /api/usuarios` com `{"nome":"Conta Órfã","email":"orfa@flowsla.local","perfil":"TECNICO"}`. Esperado: 201, e o `sub` igual ao ID do usuário criado no console (a conta foi reaproveitada, não duplicada).

## 6. Auditoria imutável ([auditoria - 01])

No psql:

```sql
-- 6.1 o cadastro ficou registrado com o sub do gestor, sem dado pessoal
select ocorrido_em, ator_sub, perfil, operacao, entidade_tipo, dados from auditoria order by ocorrido_em;
-- 6.2 não pode alterar
update auditoria set operacao = 'CANCELAMENTO';
-- 6.3 não pode apagar (menos de 5 anos)
delete from auditoria;
-- 6.4 não pode esvaziar
truncate auditoria;
```

| #   | Resultado esperado                                                                                                                                                                                       |
| --- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 6.1 | Uma linha `CADASTRO_USUARIO` por usuário criado na seção 5 (mais a órfã, se fez), `ator_sub = 0199a000-...-000000000001`, `perfil = GESTOR`, `dados` só com `perfil` e `clienteId` (sem nome nem e-mail) |
| 6.2 | `ERROR: Registro de auditoria não pode ser alterado (RN-124).`                                                                                                                                           |
| 6.3 | `ERROR: Registro de auditoria ... ainda está no período de retenção de 5 anos (RN-124).`                                                                                                                 |
| 6.4 | `ERROR: A trilha de auditoria não pode ser esvaziada (RN-124).`                                                                                                                                          |

Conectado como `postgres` (superusuário), o 6.2 e o 6.4 são barrados pelo trigger. Como `app_principal`, já dariam `permission denied`.

## 6A. Consultar a trilha de auditoria ([auditoria - 02])

Use o Swagger (seção 1) autenticado como o gestor, ou a tela **Auditoria** do frontend. Antes, gere alguns registros: cadastre um usuário (seção 5), abra e atribua um chamado (seção 7D e 7E).

| #    | Como                                                                         | Resultado esperado                                                                                                        |
| ---- | ---------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------- |
| 6A.1 | `GET /api/auditoria` como gestor                                             | 200, `PagedModel`, do mais recente ao mais antigo; cada item com ator (nome e perfil), operação, entidade, chamado e `dados` |
| 6A.2 | `GET /api/auditoria?ator=<sub do gestor>`                                    | só registros desse gestor                                                                                                 |
| 6A.3 | `GET /api/auditoria?atorTipo=SISTEMA`                                        | só registros das rotinas (ator sem nome nem sub); vazio se nenhuma rotina rodou                                           |
| 6A.4 | `GET /api/auditoria?entidade=CHAMADO&operacao=ATRIBUICAO`                    | só atribuições; `entidade.rotulo` = `#número`                                                                             |
| 6A.5 | `GET /api/auditoria?de=<agora - 1h>&ate=<agora>`                             | só o que aconteceu na janela (inclusive nas bordas)                                                                       |
| 6A.6 | `?size=2&page=1`                                                             | segunda página de 2, `page.totalElements` igual ao total sem paginação                                                    |
| 6A.7 | `?de=2026-12-02T00:00:00Z&ate=2026-12-01T00:00:00Z`, `?entidade=XYZ`, `?size=0` | 400                                                                                                                       |
| 6A.8 | A mesma chamada como técnico, como cliente e sem token                       | 403, 403 e 401                                                                                                            |
| 6A.9 | Tela **Auditoria** do gestor                                                 | registros reais, filtros de usuário, entidade e período e paginação refletem a API; nenhuma menção a "demonstração"      |

## 7. Login dos usuários novos e regras por papel ([autenticação - 02], [autenticação - 04] e [autenticação - 05])

| #    | Passo                                                                                                                                                                                                                                                                             | Resultado esperado                                                           |
| ---- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------- |
| 7.1  | Swagger → **Authorize** → **Logout**. Encerrar também a sessão do Keycloak no navegador: abrir http://localhost:8081/realms/flowsla/protocol/openid-connect/logout e confirmar (ou usar uma janela anônima). Depois **Authorize** com `ana.tecnica@flowsla.local` / `Teste@12345` | Tela de login do Keycloak aparece; logado como a técnica                     |
| 7.2  | `GET /api/usuarios/me`                                                                                                                                                                                                                                                            | 200, `perfil: TECNICO`, `clienteId: null`                                    |
| 7.3  | `GET /api/clientes`, `GET /api/usuarios` e `GET /api/tecnicos`                                                                                                                                                                                                                    | **403** `ACESSO_NEGADO` nos três (só gestor)                                 |
| 7.4  | `POST /api/usuarios` com qualquer corpo                                                                                                                                                                                                                                           | **403**                                                                      |
| 7.5  | Logout no Swagger e no Keycloak (como no 7.1); login como `carla@norte.com.br` / `Teste@12345`; `GET /api/usuarios/me`                                                                                                                                                            | 200, `perfil: CLIENTE`, `clienteId` = id de CA                               |
| 7.5a | Ainda como Carla: `GET /api/me/contratos` e depois `GET /api/contratos`                                                                                                                                                                                                           | Só KA (o vencido KV não aparece) ([cadastro - 02]); depois **403**           |
| 7.6  | **Usuário inativo:** com a Carla ainda logada, no psql: `update usuario set ativo = false where email = 'carla@norte.com.br';` e repetir o `/me`                                                                                                                                  | **401** `NAO_AUTENTICADO`, mesmo com o token ainda válido                    |
| 7.7  | Voltar: `update usuario set ativo = true where email = 'carla@norte.com.br';` e repetir                                                                                                                                                                                           | 200                                                                          |
| 7.8  | Ainda como Carla: `GET /api/usuarios` e `GET /api/tecnicos`                                                                                                                                                                                                                       | **403** `ACESSO_NEGADO` nos dois                                             |
| 7.9  | Logout (como no 7.1); login como gestor; `GET /api/usuarios?perfil=GESTOR&ativo=true`                                                                                                                                                                                             | 200, paginado; só gestores ativos, incluindo `Gestor Inicial` e Bruno        |
| 7.10 | `GET /api/usuarios` com `clienteId` = id de CA                                                                                                                                                                                                                                    | 200, com a Carla                                                             |
| 7.11 | `GET /api/usuarios?perfil=ADMIN`                                                                                                                                                                                                                                                  | **400** `VALIDACAO`                                                          |
| 7.12 | `GET /api/tecnicos?ativos=true`                                                                                                                                                                                                                                                   | 200, paginado; a Ana aparece com `sub`, `nome` e `chamadosNaoFinalizados: 0` |

## 7A. Inativação de usuário ([autenticação - 06])

Faça logado como gestor. Cadastre antes um técnico descartável e anote o `id` dele (`TD`); guarde também o `id` do gestor em `/api/usuarios/me`.

| #    | Passo                                                                                                                      | Resultado esperado                                |
| ---- | -------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------- |
| 7A.1 | `POST /api/usuarios/{id do gestor}/inativacao`                                                                             | **422** `AUTOINATIVACAO_NAO_PERMITIDA`            |
| 7A.2 | `POST /api/usuarios/{TD}/inativacao` com `{"substitutoId":"<TD>"}`                                                         | **422** `SUBSTITUTO_INVALIDO`                     |
| 7A.3 | `POST /api/usuarios/{TD}/inativacao` sem corpo                                                                             | 204                                               |
| 7A.4 | Repetir o 7A.3                                                                                                             | 204, sem nova linha na auditoria                  |
| 7A.5 | Keycloak → **Users** → o técnico                                                                                           | **Enabled** desligado                             |
| 7A.6 | psql: `select ativo from usuario where id = '<TD>';` e `select operacao, dados from auditoria where entidade_id = '<TD>';` | `ativo = f`; uma linha `INATIVACAO_USUARIO`       |
| 7A.7 | Inativar um cliente com usuários e repetir o 7A.5 e o 7A.6 para um deles                                                   | Conta desabilitada; auditoria com `ator_sub` nulo |

## 7B. Topologia do RabbitMQ ([outbox - 02])

Management em http://localhost:15672, com `RABBITMQ_USER`/`RABBITMQ_PASSWORD` de `.envs/.env.dev`. O ms-notificacoes não precisa estar rodando.

| #    | Passo                                                                                           | Resultado esperado                                                                                                   |
| ---- | ----------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------- |
| 7B.1 | **Exchanges**                                                                                   | `notificacoes`, `notificacoes.dlx`, `evidencias` e `evidencias.dlx`, todas `direct`                                  |
| 7B.2 | **Queues and Streams**                                                                          | As 6 filas; as DLQs de notificação com `x-message-ttl` 604800000; as 3 filas principais com `x-dead-letter-exchange` |
| 7B.3 | Exchange `notificacoes` → **Publish message**, routing key `email`, _Delivery mode_ persistente | `Message published.`; `notificacoes.email` com 1 mensagem                                                            |
| 7B.4 | `docker compose ... restart rabbitmq` e conferir a fila                                         | A mensagem continua lá                                                                                               |
| 7B.5 | Fila `notificacoes.email` → **Purge Messages**                                                  | Fila vazia (limpeza do teste)                                                                                        |

## 7C. Publicador da outbox ([outbox - 03])

Nenhum módulo grava eventos ainda; o evento entra direto pelo psql (`<ID>` = um UUID qualquer):

```sql
insert into outbox_eventos (id, evento_id, tipo, exchange, routing_key, payload, criado_em)
values (gen_random_uuid(), '<ID>', 'ATRIBUICAO', 'notificacoes', 'interna', '{"eventoId":"<ID>"}', now());
```

| #    | Passo                                                                                                   | Resultado esperado                                                                                                                                                                                                     |
| ---- | ------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 7C.1 | Inserir o evento e esperar 5 s                                                                          | `publicado_em` preenchido; `notificacoes.interna` com 1 mensagem, `message_id` = `<ID>`                                                                                                                                |
| 7C.2 | `docker compose ... stop rabbitmq`, inserir outro evento (routing key `email`) e esperar 10 s           | `publicado_em` nulo, `tentativas` ≥ 1, `ultimo_erro` preenchido                                                                                                                                                        |
| 7C.3 | `docker compose ... start rabbitmq` e esperar                                                           | O evento é publicado; `notificacoes.email` com 1 mensagem                                                                                                                                                              |
| 7C.4 | Inserir um evento com routing key `inexistente` e, depois, um com routing key `interna` ([outbox - 05]) | O primeiro fica pendente com `ultimo_erro` "Sem fila de destino" e `tentativas` crescendo a cada ciclo; o `interna` é publicado mesmo assim. Apague o primeiro (`delete from outbox_eventos where evento_id = '<ID>'`) |
| 7C.5 | Esvaziar as filas usadas (como no 7B.5)                                                                 | Filas vazias                                                                                                                                                                                                           |

As métricas `outbox_*` estão em `/actuator/prometheus`, que exige o token `TM` da conta de métricas (seção 3A). Token de gestor recebe 403.

## 7D. Chamados: abertura, consulta e prioridade ([chamado - 03] a [chamado - 05])

Usa KA (vigente, com a política PO desde o 4C.4), KV (vencido), UC (cliente de CA) e UT (técnico). Os prazos esperados dependem dos minutos da PO e da hora da abertura; confira-os pela regra da janela (segunda a sexta, 08h às 17h).

| #     | Passo                                                                                                                                                                               | Resultado esperado                                                                                                                            |
| ----- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------- |
| 7D.1  | Logado como **UC**: `POST /api/chamados` com `{"contratoId": "{KA}", "titulo": "Ar-condicionado parado", "descricao": "Não liga", "local": "Sala 3", "prioridadeSugerida": "ALTA"}` | 201; `numero`, `estado: ABERTO`, `prioridadeSugerida: ALTA`, `prioridade` = a padrão da PO; 3 `relogios` com `venceEm`. Anote o `id` (**CH**) |
| 7D.2  | Como **UC**, o mesmo corpo com `contratoId` = KV                                                                                                                                    | 422 `CONTRATO_FORA_VIGENCIA`                                                                                                                  |
| 7D.3  | Como **UC**, `contratoId` de um contrato de CB (crie um no 4A, se preciso)                                                                                                          | 404 `RECURSO_NAO_ENCONTRADO`                                                                                                                  |
| 7D.4  | Como **UC**: `GET /api/chamados` e `GET /api/chamados/contagem`                                                                                                                     | Só os chamados de CA; `ABERTO` ≥ 1                                                                                                            |
| 7D.5  | Como **UT**: `GET /api/chamados/{CH}`                                                                                                                                               | 404 (não está atribuído a ele)                                                                                                                |
| 7D.6  | No psql: `update chamado set tecnico_sub = '<sub de UT>', estado = 'ATRIBUIDO' where id = '{CH}';` e repetir o 7D.5                                                                 | 200, sem `contratoId`, `politicaVersaoId` nem `prioridadePadrao`                                                                              |
| 7D.7  | Como gestor: `PUT /api/chamados/{CH}/prioridade` com `{"prioridade": "ALTA"}` (ou `NORMAL`, se a padrão da PO for ALTA)                                                             | 200; os relógios ainda correndo com os prazos da nova prioridade                                                                              |
| 7D.8  | Repetir o 7D.7                                                                                                                                                                      | 200, sem novo registro de auditoria `ALTERACAO_PRIORIDADE`                                                                                    |
| 7D.9  | `GET /api/chamados/{CH}/historico` como gestor e como **UC**                                                                                                                        | Gestor: `ABERTURA` e `ALTERACAO_PRIORIDADE`; UC: só `ABERTURA`                                                                                |
| 7D.10 | Como gestor: `GET /api/chamados?clienteId={CA}&prioridade=ALTA` e `GET /api/chamados?sort=proximoVencimento,asc`                                                                    | CH na primeira; na segunda, ordenados pelo prazo mais próximo                                                                                 |
| 7D.11 | `GET /api/chamados/{CH}/sla` como gestor, **UC** e **UT**                                                                                                                           | 200 `{"apurado": false}` para os três (ainda não encerrado)                                                                                   |
| 7D.12 | No psql: `update chamado set estado = 'RESOLVIDO' where id = '{CH}';` e repetir o 7D.7                                                                                              | 422 `TRANSICAO_INVALIDA`                                                                                                                      |

## 7E. Posicionamento e atribuição ([chamado - 06] e [chamado - 07])

Usa CH (7D.1, volte-o para `ABERTO` e `tecnico_sub` nulo pelo psql, se preciso), UT e um segundo técnico (**UT2**, cadastrado como no 5.1). Os eventos ficam em `outbox_eventos` e são publicados no RabbitMQ (seção 7C); o e-mail só chega ao Mailpit com o ms-notificacoes rodando.

| #    | Passo                                                                                                                                       | Resultado esperado                                                                                 |
| ---- | ------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------- |
| 7E.1 | Como gestor: `POST /api/chamados/{CH}/posicionamento` com `{"texto": "Recebemos e enviaremos um técnico."}`                                 | 200; `posicionamento` preenchido; relógio RESPOSTA `CUMPRIDO` (ou `VIOLADO`, se o prazo já passou) |
| 7E.2 | Repetir o 7E.1                                                                                                                              | 422 `POSICIONAMENTO_JA_REGISTRADO`                                                                 |
| 7E.3 | No psql: `select tipo, routing_key, payload->>'textoPosicionamento' from outbox_eventos where payload->'chamado'->>'id' = '{CH}';`          | 1 linha `POSICIONAMENTO` / `email` com o texto                                                     |
| 7E.4 | `GET /api/chamados/{CH}` (anote `version`) e `POST /api/chamados/{CH}/atribuicao` com `{"tecnicoSub": "<sub de UT>", "version": <version>}` | 200; `estado: ATRIBUIDO`, `tecnicoSub` = UT; os `venceEm` dos relógios iguais aos de antes         |
| 7E.5 | Repetir o 7E.4 com a mesma `version`                                                                                                        | 409 `CONFLITO_VERSAO`                                                                              |
| 7E.6 | Atribuir de novo, com a `version` atual, a UT                                                                                               | 422 `REATRIBUICAO_NAO_PERMITIDA` (mesmo técnico)                                                   |
| 7E.7 | Atribuir, com a `version` atual, a UT2                                                                                                      | 200, `tecnicoSub` = UT2; na outbox, `ATRIBUICAO` para UT2 e `REMOCAO` para UT                      |
| 7E.8 | Como **UT**: `GET /api/chamados/{CH}`                                                                                                       | 404 (foi removido)                                                                                 |
| 7E.9 | Como gestor: `GET /api/tecnicos`                                                                                                            | UT2 com `chamadosNaoFinalizados` ≥ 1                                                               |

## 7F. Preferência, início do atendimento e cancelamento ([chamado - 08] a [chamado - 10])

Usa CH atribuído a UT2 (7E.7), um segundo gestor (**UG**, do 5) e um chamado novo (**CH2**, aberto como no 7D.1).

| #    | Passo                                                                                                   | Resultado esperado                                                                                     |
| ---- | ------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------ |
| 7F.1 | Como gestor: `PUT /api/chamados/{CH}/preferencia-notificacao` e depois `GET /api/chamados/{CH}`         | 204; `notificarConclusao: true`                                                                        |
| 7F.2 | Como **UG**: `GET /api/chamados/{CH}`                                                                   | `notificarConclusao: false` (a preferência é individual)                                               |
| 7F.3 | Repetir o 7F.1; depois `DELETE`                                                                         | 204 nos dois; no psql, 2 linhas `ALTERACAO_PREFERENCIA_NOTIFICACAO` para CH (a repetição não audita)   |
| 7F.4 | Como **UT2**: `PUT /api/chamados/{CH}/atendimento/descricao` com `{"descricao": "Trocado o capacitor"}` | 422 `TRANSICAO_INVALIDA` (atendimento não iniciado)                                                    |
| 7F.5 | Como **UT2**: `POST /api/chamados/{CH}/atendimento/inicio`                                              | 200; `estado: EM_ATENDIMENTO`; relógio CAMPO `CUMPRIDO`; 1 atendimento `EM_ANDAMENTO`                  |
| 7F.6 | Repetir o 7F.4                                                                                          | 200; `atendimentos[0].descricaoTecnica` preenchida                                                     |
| 7F.7 | Como **UT** (não atribuído): `POST /api/chamados/{CH}/atendimento/inicio`                               | 404                                                                                                    |
| 7F.8 | Como gestor: `POST /api/chamados/{CH2}/cancelamento` com `{"motivo": "Aberto por engano"}`              | 200; `estado: CANCELADO`, `estadoFinalEm` preenchido; `GET /api/chamados/{CH2}/sla` → `apurado: false` |
| 7F.9 | Repetir o 7F.8                                                                                          | 422 `CANCELAMENTO_NAO_PERMITIDO`                                                                       |

## 7G. Enviar evidência ([evidência - 02])

Usa CH em EM_ATENDIMENTO com o atendimento EM_ANDAMENTO de **UT2** (7F.5) e o token de UT2 em `T2`. Antes, crie as imagens (Python com Pillow; a primeira é uma foto "de celular": 400x200, metade vermelha e metade azul, orientação 6 e GPS no EXIF):

```bash
python3 -c "
from PIL import Image
im=Image.new('RGB',(400,200),'red'); im.paste('blue',(200,0,400,200))
e=im.getexif(); e[0x0112]=6
g=e.get_ifd(0x8825); g[1]='S'; g[2]=(3.0,43.0,56.0); g[3]='W'; g[4]=(38.0,31.0,38.0)
im.save('foto-celular.jpg', exif=e)"
printf '%%PDF-1.7\n1 0 obj\n<< >>\nendobj\n' > falso.jpg      # PDF disfarçado de JPEG
head -c 11000000 /dev/zero > grande.jpg                          # 11 MB
```

| #     | Passo                                                                                                                                                                                                                                                                                      | Resultado esperado                                                                                                                                                                                                              |
| ----- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 7G.1  | Como **UT2**: `curl -i -X POST http://localhost:8080/api/chamados/{CH}/evidencias -H "Authorization: Bearer $T2" -F "arquivo=@foto-celular.jpg;type=image/jpeg"`                                                                                                                           | 202 `{"id": "...", "estado": "RECEBIDA"}`. Anote o `id` (**EV**)                                                                                                                                                                |
| 7G.2  | No psql: `select estado, tipo_conteudo, tamanho, hash_sha256, chave_original from evidencia where id = '{EV}';`                                                                                                                                                                            | `RECEBIDA`, `image/jpeg`, hash de 64 caracteres, chave `evidencias/{CH}/{EV}/original.jpg`                                                                                                                                      |
| 7G.3  | No console do MinIO (http://localhost:9001, `MINIO_ROOT_USER`/`MINIO_ROOT_PASSWORD` do `.env.dev`), bucket `evidencias`: baixe o objeto e rode `python3 -c "from PIL import Image; i=Image.open('original.jpg'); print(i.size, i.getexif())"`; confira o hash com `sha256sum original.jpg` | Tamanho `(200, 400)` (em pé), EXIF vazio (`{}`), `sha256sum` igual ao `hash_sha256` do 7G.2; a metade vermelha no topo e a azul embaixo                                                                                         |
| 7G.4  | No psql: `select operacao, entidade_tipo, dados from auditoria where entidade_id = '{EV}';` e `select exchange, routing_key, payload from outbox_eventos where payload->>'evidenciaId' = '{EV}';`                                                                                          | Auditoria `ENVIO_EVIDENCIA`/`EVIDENCIA` com tipo, tamanho e hash (sem o nome do arquivo); evento na exchange `evidencias`, routing key `processamento`, payload só com `evidenciaId`, `chamadoId`, `chaveOriginal` e `eventoId` |
| 7G.5  | Repetir o 7G.1 com `-F "arquivo=@falso.jpg;type=image/jpeg"`                                                                                                                                                                                                                               | 422 `FORMATO_NAO_SUPORTADO`                                                                                                                                                                                                     |
| 7G.6  | Repetir o 7G.1 com `-F "arquivo=@grande.jpg;type=image/jpeg"`                                                                                                                                                                                                                              | 413 `ARQUIVO_MUITO_GRANDE`                                                                                                                                                                                                      |
| 7G.7  | Como **UT** (não atribuído): repetir o 7G.1                                                                                                                                                                                                                                                | 404                                                                                                                                                                                                                             |
| 7G.8  | Como gestor: repetir o 7G.1                                                                                                                                                                                                                                                                | 403                                                                                                                                                                                                                             |
| 7G.9  | Como gestor: `GET /api/chamados/{CH}`                                                                                                                                                                                                                                                      | O atendimento EM_ANDAMENTO traz `evidencias: 1`                                                                                                                                                                                 |
| 7G.10 | Num chamado ATRIBUIDO (ainda sem início do atendimento), como o técnico dele: repetir o 7G.1                                                                                                                                                                                               | 422 `TRANSICAO_INVALIDA`                                                                                                                                                                                                        |

## 7H. Processamento das evidências ([evidência - 03])

Segue o 7G.1 (evidência **EV** enviada; use uma foto grande, por exemplo 4000x3000) com a aplicação e o broker no ar. O publicador roda a cada 5 s.

| #    | Passo                                                                                                                                                                                                                                                                                                                                         | Resultado esperado                                                                                                                                                                                                                                                                                                                                                                |
| ---- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 7H.1 | Em até ~10 s: `select estado, chave_miniatura, chave_visualizacao from evidencia where id = '{EV}';`                                                                                                                                                                                                                                          | `DISPONIVEL` e as chaves `.../miniatura.jpg` e `.../visualizacao.jpg`                                                                                                                                                                                                                                                                                                             |
| 7H.2 | No console do MinIO, bucket `evidencias`, pasta de EV: baixe os dois derivados e rode `python3 -c "from PIL import Image; print(Image.open('miniatura.jpg').size, Image.open('visualizacao.jpg').size)"`                                                                                                                                      | Lado maior 320 e 1280, mesma proporção; o `original.jpg` com o mesmo `sha256sum` de antes                                                                                                                                                                                                                                                                                         |
| 7H.3 | No console do RabbitMQ (http://localhost:15672), fila `evidencias.processamento`                                                                                                                                                                                                                                                              | Vazia (0 ready, 0 unacked)                                                                                                                                                                                                                                                                                                                                                        |
| 7H.4 | `curl -s -H "Authorization: Bearer $TM" http://localhost:8080/actuator/prometheus \| grep '^evidencias'` (token de métricas da seção 3A)                                                                                                                                                                                                                    | Uma linha por estado, `DISPONIVEL` com a contagem certa                                                                                                                                                                                                                                                                                                                           |
| 7H.5 | Falha: envie outra foto (**EV2**, 202) e, **logo em seguida**, antes de o publicador rodar, pare o MinIO (`docker stop infra-minio-1`); espere ~25 s, veja o log da aplicação e `select estado from evidencia where id = '{EV2}'`. (Parar o MinIO **antes** de enviar dá 503 `SERVICO_INDISPONIVEL` no envio, e nada chega ao processamento.) | 3 tentativas no log (1 s e 2 s de espera), depois `FALHA`; no console do RabbitMQ a `evidencias.processamento.dlq` tem 1 mensagem a mais (as estatísticas atualizam com alguns segundos de atraso) e a principal está vazia. Religue o MinIO (`docker start infra-minio-1`) e espere uns 10 s: a JVM guarda por esse tempo a falha de DNS de `minio` e responde 503 enquanto isso |
| 7H.6 | `select estado from chamado where id = '{CH}'` e o atendimento                                                                                                                                                                                                                                                                                | Inalterados pela falha (RN-89)                                                                                                                                                                                                                                                                                                                                                    |

## 7I. Listar e baixar evidências ([evidência - 04])

Segue o 7H: EV (DISPONIVEL) no chamado CH, `TG` (gestor), `T2` (UT2, técnico atribuído), `TC` (cliente da empresa do chamado) e `TC2` (cliente de outra empresa). `U=http://localhost:8080`.

| #     | Passo                                                                                                                                     | Resultado esperado                                                                                                                                                                                      |
| ----- | ----------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 7I.1  | `curl -s -H "Authorization: Bearer $TG" $U/api/chamados/{CH}/evidencias` (repetir com `$T2` e `$TC`)                                      | 200; lista por atendimento com `atendimentoId` e `evidencias[]` (id, nome, tipoConteudo, tamanho, hashSha256, estado `DISPONIVEL`, enviadaEm, expurgadaEm nulo)                                         |
| 7I.2  | Repetir o 7I.1 com `$TC2` e com o token de um técnico não atribuído                                                                       | 404                                                                                                                                                                                                     |
| 7I.3  | `curl -s -D - -o visualizacao.jpg -H "Authorization: Bearer $TG" $U/api/evidencias/{EV}/conteudo`                                         | 200; `Content-Type: image/jpeg`, `Content-Length`, `ETag: "{hash}-visualizacao"`, `Cache-Control: private, no-cache`, `Content-Disposition: inline`, `X-Content-Type-Options: nosniff`; lado maior 1280 |
| 7I.4  | Repetir com `?variante=miniatura` (`-o miniatura.jpg`) e `?variante=original` (`-o original.jpg`)                                         | Lado maior 320; o original com `sha256sum` igual ao `hashSha256` da lista                                                                                                                               |
| 7I.5  | Repetir o 7I.3 com `-H 'If-None-Match: "{hash}-visualizacao"'`                                                                            | 304, sem corpo                                                                                                                                                                                          |
| 7I.6  | Repetir com `?variante=gigante`                                                                                                           | 400 `VALIDACAO`                                                                                                                                                                                         |
| 7I.7  | Evidência ainda `RECEBIDA` (envie outra e baixe antes do publicador rodar, ou use a de falha do 7H.5): `curl -D - -o x.jpg ... /conteudo` | 200 com o original (`ETag` terminando em `-original`)                                                                                                                                                   |
| 7I.8  | Com `$TC2`: `curl -i $U/api/evidencias/{EV}/conteudo`                                                                                     | 404                                                                                                                                                                                                     |
| 7I.9  | Em massa descartável, use uma evidência `EXPURGADA` com `expurgadaEm` preenchido e repita 7I.3 e 7I.1                                     | Conteúdo retorna 410 `EVIDENCIA_EXPURGADA`. A listagem inclui o item apenas para o gestor, com estado e data do expurgo, sem miniatura.                                                                 |
| 7I.10 | `curl -i -X DELETE -H "Authorization: Bearer $TG" $U/api/evidencias/{EV}`                                                                 | 405                                                                                                                                                                                                     |
| 7I.11 | `curl -i -H "Authorization: Bearer $TG" $U/api/evidencias/{EV}` com a evidência expurgada de 7I.9. Repita com `$T2` e `$TC`.              | Para gestor, 200 com id, atendimentoId, chamadoId, enviadaEm, expurgadaEm, hashSha256 e estado. Para técnico e cliente, 403.                                                                            |

## 7J. Reprocessar evidência ([evidência - 05])

Usa a evidência **EV2** em `FALHA` do 7H.5 (MinIO já religado).

| #    | Passo                                                                                                                                                                                   | Resultado esperado                                                                            |
| ---- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------- |
| 7J.1 | Como técnico ou cliente: `curl -i -X POST $U/api/evidencias/{EV2}/reprocessamento -H "Authorization: Bearer $T2"`                                                                       | 403                                                                                           |
| 7J.2 | Como gestor: mesmo `POST` com `$TG`                                                                                                                                                     | 202 `{"id": "{EV2}", "estado": "RECEBIDA"}`                                                   |
| 7J.3 | `select operacao, dados from auditoria where entidade_id = '{EV2}' and operacao = 'REPROCESSAMENTO';` e `select evento_id from outbox_eventos where payload->>'evidenciaId' = '{EV2}';` | Auditoria com `{"de": "FALHA", "para": "RECEBIDA"}`; dois eventos, com `evento_id` diferentes |
| 7J.4 | Em até ~10 s: `select estado from evidencia where id = '{EV2}';`                                                                                                                        | `DISPONIVEL`                                                                                  |
| 7J.5 | Repetir o 7J.2                                                                                                                                                                          | 422 `REPROCESSAMENTO_NAO_PERMITIDO` (já não está em `FALHA`)                                  |
| 7J.6 | `POST` com um id inexistente                                                                                                                                                            | 404                                                                                           |
| 7J.7 | No console do RabbitMQ, mova a mensagem antiga da `evidencias.processamento.dlq` de volta à fila (shovel/move)                                                                          | Descartada com ack; a evidência segue `DISPONIVEL` e nada é regravado no MinIO                |

## 7K. Conclusão, validação, reabertura e chamados a transferir ([chamado - 11] a [chamado - 13])

Usa o chamado **CH** do 7G (EM_ATENDIMENTO, com a evidência **EV** enviada por **UT2**), o cliente **TC** da empresa de CH, um cliente **TC2** de outra empresa e um chamado **CH3**, aberto como no 7D.1, atribuído a UT2 e iniciado (7F.5), sem evidência.

| #     | Passo                                                                                                                                                     | Resultado esperado                                                                                                                                      |
| ----- | --------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 7K.1  | Como **UT2**: `POST /api/chamados/{CH3}/atendimento/conclusao`                                                                                            | 422 `EVIDENCIA_OBRIGATORIA`; CH3 segue `EM_ATENDIMENTO`                                                                                                 |
| 7K.2  | Como **UT2**, em CH (com evidência e ainda sem descrição): `POST /api/chamados/{CH}/atendimento/conclusao`                                                | 422 `DESCRICAO_TECNICA_OBRIGATORIA`                                                                                                                     |
| 7K.3  | Como gestor: `PUT /api/chamados/{CH}/preferencia-notificacao`. Como **UT2**: `PUT .../atendimento/descricao` e repetir o 7K.2                             | 200; `estado: RESOLVIDO`, `resolvidoEm` preenchido; relógio RESOLUCAO `CUMPRIDO`; atendimento `CONCLUIDO`                                               |
| 7K.4  | `select tipo, routing_key, payload->'destinatarios' from outbox_eventos where payload->'chamado'->>'id' = '{CH}' and tipo in ('RESOLUCAO', 'CONCLUSAO');` | `RESOLUCAO`/`email` com o e-mail de contato da empresa; `CONCLUSAO`/`interna` só com o sub do gestor do 7K.3                                            |
| 7K.5  | Como **TC**: `GET /api/chamados/{CH}` e anote `version` (**V**)                                                                                           | `version` presente na visão do cliente                                                                                                                  |
| 7K.6  | Como **TC2**: `POST /api/chamados/{CH}/reabertura` com `{"justificativa": "x", "version": V}`                                                             | 404                                                                                                                                                     |
| 7K.7  | Como **TC**: `POST /api/chamados/{CH}/reabertura` com `{"justificativa": "Voltou a falhar", "version": V - 1}`                                            | 409 `CONFLITO_VERSAO`                                                                                                                                   |
| 7K.8  | Como **TC**: o mesmo com `"version": V`                                                                                                                   | 200; `estado: ATRIBUIDO`, mesmo técnico, `resolvidoEm` ausente; um atendimento novo `PENDENTE`; relógios CAMPO e RESOLUCAO no ciclo 2, RESPOSTA intacto |
| 7K.9  | `select operacao, ator_sub, dados from auditoria where chamado_id = '{CH}' and operacao = 'REABERTURA';` e o `REABERTURA` em `outbox_eventos`             | Auditoria com o sub de TC, `justificativa`, `de: RESOLVIDO`, `para: ATRIBUIDO`; evento `REABERTURA` para UT2                                            |
| 7K.10 | **UT2** inicia (7F.5), descreve e conclui CH de novo; **TC** valida com `POST /api/chamados/{CH}/validacao` e a `version` atual                           | 200; `estado: ENCERRADO`, `estadoFinalEm` preenchido; `GET /api/chamados/{CH}/sla` → `apurado: true`                                                    |
| 7K.11 | Como **TC**: reabrir CH                                                                                                                                   | 422 `REABERTURA_NAO_PERMITIDA`                                                                                                                          |
| 7K.12 | Como gestor: `GET /api/usuarios/{id de UT2}/chamados-a-transferir`                                                                                        | 200 com `ATRIBUIDO`, `EM_ATENDIMENTO` e `RESOLVIDO`, conforme os chamados não finalizados de UT2 (CH3 conta em `EM_ATENDIMENTO`)                        |

## 7L. Rotinas de violação e de validação automática ([chamado - 14] e [chamado - 15])

As rotinas rodam sozinhas: a de violação a cada 15 minutos (:00, :15, :30 e :45) e a de validação automática na hora cheia. Os passos adiantam os prazos por SQL, no banco `app_principal`, e esperam a próxima passada. Usa o chamado **CH3** do 7K (EM_ATENDIMENTO, de UT2) e um chamado **CHR**, aberto, atribuído, iniciado e concluído como no 7K.3, que fica RESOLVIDO.

| #    | Passo                                                                                                                                                                                                      | Resultado esperado                                                                                                                                                                         |
| ---- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| 7L.1 | `update relogio_sla set vence_em = now() - interval '1 minute' where chamado_id = '{CH3}' and tipo = 'RESOLUCAO' and ativo;` e esperar a próxima passada de 15 minutos                                     | `violado_em` igual ao `vence_em` gravado; `GET /api/chamados/{CH3}` mostra `comViolacao: true` e o relógio RESOLUCAO `VIOLADO`                                                             |
| 7L.2 | `select routing_key, payload->>'relogio', payload->'destinatarios' from outbox_eventos where tipo = 'VIOLACAO' and payload->'chamado'->>'id' = '{CH3}';` e o histórico `GET /api/chamados/{CH3}/historico` | Um evento `interna`, `RESOLUCAO`, com os gestores ativos e UT2; no histórico, `VIOLACAO_SLA` sem ator                                                                                      |
| 7L.3 | Esperar mais uma passada                                                                                                                                                                                   | Nenhum evento `VIOLACAO` novo para CH3                                                                                                                                                     |
| 7L.4 | `curl -s -H "Authorization: Bearer $TM" http://localhost:8080/actuator/prometheus \| grep '^sla_violacoes'`                                                                                                | `sla_violacoes_total{relogio="RESOLUCAO",...}` com pelo menos 1                                                                                                                            |
| 7L.5 | `update chamado set resolvido_em = now() - interval '7 days' where id = '{CHR}';` e esperar a próxima hora cheia                                                                                           | `aviso_enviado_em` preenchido; um `AVISO_ENCERRAMENTO` (`email`) para o e-mail de contato da empresa, com `encerramentoPrevistoEm` 1 dia útil depois do aviso; CHR segue RESOLVIDO         |
| 7L.6 | `update chamado set aviso_enviado_em = now() - interval '7 days' where id = '{CHR}';` e esperar a próxima hora cheia                                                                                       | CHR `ENCERRADO`, com `estadoFinalEm`; `GET /api/chamados/{CHR}/sla` → `apurado: true`; auditoria `VALIDACAO_AUTOMATICA` e `MUDANCA_ESTADO` com `ator_sub` nulo; um só `AVISO_ENCERRAMENTO` |

## 7M. Retenção da outbox e da auditoria

Use um ambiente descartável com dados sintéticos. Configure `app.retencao.cron`
para iniciar um ciclo no horário de teste e acompanhe o log da etapa `outbox`.

| #    | Passo                                                                                                                                     | Resultado esperado                                                                                                                                                              |
| ---- | ----------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 7K.1 | Prepare três linhas: uma publicada há oito dias, outra há seis dias e uma pendente criada há oito dias. Aguarde o ciclo.                  | Só a publicação de oito dias é removida.                                                                                                                                        |
| 7K.2 | Confira o log e as métricas da etapa `outbox`.                                                                                            | O log e `retencao.itens` mostram um item removido. `retencao.duracao` registra a execução.                                                                                      |
| 7K.3 | Prepare um registro de auditoria com cinco anos e um dia e outro a um dia de completar cinco anos. Aguarde o ciclo.                       | O registro vencido é removido, o mais recente permanece e a etapa `auditoria` conta uma remoção.                                                                                |
| 7K.4 | Prepare uma evidência com original e derivados em chamado cancelado há 181 dias e outra em chamado resolvido há um ano. Aguarde o ciclo.  | O prefixo da primeira fica vazio no MinIO. A consulta mantém os metadados e o conteúdo responde 410. A auditoria registra `EXPIRACAO_RETENCAO`. A segunda permanece disponível. |
| 7K.5 | Em bucket descartável, prepare órfãos com 25 e 23 horas e um objeto antigo no prefixo de uma evidência em processamento. Aguarde o ciclo. | Só o órfão de 25 horas é removido. A etapa `orfaos` conta a remoção.                                                                                                            |

## 7N. Relatório de cumprimento de SLA ([relatório - 01])

O relatório lê somente `apuracao_sla` e filtra por `congelada_em`, com início e fim inclusivos. `clienteId` é o `cliente.id`; `tecnicoSub` é o `usuario.sub` (o mesmo valor de `chamado.tecnico_sub`). A quebra por técnico exclui o relógio `RESPOSTA`. Use o token de GESTOR da seção 0.

No psql, insira a massa abaixo. A tabela é imutável por trigger: para limpar, recrie o ambiente com `make run-dev-down`.

```sql
INSERT INTO cliente (id, created_at, updated_at, razao_social, email_contato, logradouro, numero, bairro, cidade, uf, cep, ativo, version)
VALUES
 ('11111111-1111-1111-1111-111111111111', now(), now(), 'Cliente A', 'a@a.com', 'Rua A', '1', 'Centro', 'Fortaleza', 'CE', '60000000', true, 0),
 ('22222222-2222-2222-2222-222222222222', now(), now(), 'Cliente B', 'b@b.com', 'Rua B', '2', 'Centro', 'Fortaleza', 'CE', '60000001', true, 0);

INSERT INTO contrato (id, created_at, updated_at, cliente_id, codigo, inicio_vigencia, fim_vigencia, politica_id)
VALUES
 ('33333333-3333-3333-3333-333333333333', now(), now(), '11111111-1111-1111-1111-111111111111', 'CT-A', '2000-01-01', '2100-12-31', '0199a000-0000-7000-8000-00000000c001'),
 ('44444444-4444-4444-4444-444444444444', now(), now(), '22222222-2222-2222-2222-222222222222', 'CT-B', '2000-01-01', '2100-12-31', '0199a000-0000-7000-8000-00000000c001');

INSERT INTO chamado (id, created_at, updated_at, contrato_id, cliente_id, politica_versao_id, prioridade_padrao, titulo, descricao, local, estado, tecnico_sub, aberto_em, version)
VALUES
 ('55555555-5555-5555-5555-555555555555', now(), now(), '33333333-3333-3333-3333-333333333333', '11111111-1111-1111-1111-111111111111', '0199a000-0000-7000-8000-00000000c002', 'NORMAL', 'Chamado A1', 'Teste', 'Sala 1', 'ENCERRADO', 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', now(), 0),
 ('66666666-6666-6666-6666-666666666666', now(), now(), '33333333-3333-3333-3333-333333333333', '11111111-1111-1111-1111-111111111111', '0199a000-0000-7000-8000-00000000c002', 'NORMAL', 'Chamado A2', 'Teste', 'Sala 1', 'ENCERRADO', 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', now(), 0),
 ('77777777-7777-7777-7777-777777777777', now(), now(), '33333333-3333-3333-3333-333333333333', '11111111-1111-1111-1111-111111111111', '0199a000-0000-7000-8000-00000000c002', 'NORMAL', 'Chamado A3', 'Teste', 'Sala 1', 'ENCERRADO', 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', now(), 0),
 ('88888888-8888-8888-8888-888888888888', now(), now(), '44444444-4444-4444-4444-444444444444', '22222222-2222-2222-2222-222222222222', '0199a000-0000-7000-8000-00000000c002', 'NORMAL', 'Chamado B1', 'Teste', 'Sala 2', 'ENCERRADO', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb', now(), 0),
 ('12121212-1212-1212-1212-121212121212', now(), now(), '33333333-3333-3333-3333-333333333333', '11111111-1111-1111-1111-111111111111', '0199a000-0000-7000-8000-00000000c002', 'NORMAL', 'Chamado A-B', 'Teste', 'Sala 1', 'ENCERRADO', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb', now(), 0);

INSERT INTO apuracao_sla (id, chamado_id, tipo, cliente_id, prioridade, tecnico_sub, prazo_minutos, vence_em, cumprido_em, violado_em, resultado, violou_em_ciclo_anterior, congelada_em)
VALUES
 ('99999999-9999-9999-9999-999999999991', '55555555-5555-5555-5555-555555555555', 'RESPOSTA',  '11111111-1111-1111-1111-111111111111', 'NORMAL', 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', 60, '2026-11-18T11:00:00Z', '2026-11-18T10:30:00Z', NULL, 'CUMPRIDO', false, '2026-11-18T12:00:00Z'),
 ('99999999-9999-9999-9999-999999999992', '66666666-6666-6666-6666-666666666666', 'CAMPO',     '11111111-1111-1111-1111-111111111111', 'NORMAL', 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', 60, '2026-11-18T11:00:00Z', '2026-11-18T10:45:00Z', NULL, 'CUMPRIDO', false, '2026-11-18T12:00:00Z'),
 ('99999999-9999-9999-9999-999999999993', '77777777-7777-7777-7777-777777777777', 'RESOLUCAO', '11111111-1111-1111-1111-111111111111', 'NORMAL', 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', 60, '2026-11-18T11:00:00Z', NULL, '2026-11-18T11:30:00Z', 'VIOLADO', false, '2026-11-18T12:00:00Z'),
 ('99999999-9999-9999-9999-999999999994', '88888888-8888-8888-8888-888888888888', 'RESPOSTA',  '22222222-2222-2222-2222-222222222222', 'NORMAL', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb', 60, '2026-11-18T11:00:00Z', NULL, '2026-11-18T11:30:00Z', 'VIOLADO', false, '2026-11-18T12:00:00Z'),
 ('99999999-9999-9999-9999-999999999995', '12121212-1212-1212-1212-121212121212', 'CAMPO',     '11111111-1111-1111-1111-111111111111', 'NORMAL', 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb', 60, '2026-11-18T11:00:00Z', '2026-11-18T10:50:00Z', NULL, 'CUMPRIDO', false, '2026-11-18T12:00:00Z');
```

Período de todas as chamadas: `inicio=2026-11-18T00:00:00Z&fim=2026-11-18T23:59:59Z`.

| #    | Passo                                                                                                      | Resultado esperado                                                                                                                                              |
| ---- | ---------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 7N.1 | `GET /api/relatorios/sla` com período sem dados (`2020-01-01T00:00:00Z` a `2020-01-02T00:00:00Z`)           | `200`, listas vazias e `mensagemSemResultados` preenchida                                                                                                        |
| 7N.2 | `GET` sem filtros, no período da massa                                                                     | `geral`: `RESPOSTA` 1/1 50,00; `CAMPO` 2/0 100,00; `RESOLUCAO` 0/1 0,00. `porCliente`: A com 3 relógios e B com `RESPOSTA`. `porTecnico`: A com `CAMPO` e `RESOLUCAO`; B com `CAMPO` |
| 7N.3 | Acrescente `clienteId=11111111-1111-1111-1111-111111111111`                                                 | `porCliente` só com A; `porTecnico` continua com A e B (o filtro de cliente não elimina o técnico B)                                                            |
| 7N.4 | Acrescente `tecnicoSub=bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb`                                                | `geral`: `RESPOSTA` 0/1 e `CAMPO` 1/0; `porCliente` com A (`CAMPO`) e B (`RESPOSTA`); `porTecnico` só com B (`CAMPO`, sem `RESPOSTA`)                             |
| 7N.5 | Combine `clienteId=22222222-2222-2222-2222-222222222222&tecnicoSub=aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa`   | `200` com listas vazias e `mensagemSemResultados`                                                                                                                |
| 7N.6 | Inverta as datas (`inicio` depois de `fim`)                                                                | `400`                                                                                                                                                           |
| 7N.7 | Chame sem token e depois com token de `TECNICO`/`CLIENTE`                                                   | `401` e `403`, respectivamente                                                                                                                                  |

### 7O. Exportar relatório gerencial ([relatorio - 02])

Logado no Swagger como GESTOR, com a massa da seção 7N:

| # | Passo | Resultado esperado |
| --- | --- | --- |
| 7O.1 | Chame `GET /api/relatorios/sla.csv` com `inicio=2026-11-18T00:00:00Z` e `fim=2026-11-18T23:59:59Z` | Download `relatorio-sla_2026-11-18_a_2026-11-18.csv`; `Content-Disposition: attachment`; abra no Excel e confira acentos, separador `;`, decimal com vírgula e nomes/UUIDs nas seções geral, cliente e técnico. |
| 7O.2 | Repita com `GET /api/relatorios/sla.pdf` e os mesmos filtros | Download PDF A4 retrato com período, filtros, geração e três tabelas; cliente e técnico aparecem com nome e UUID; compare as métricas com 7N.2. |
| 7O.3 | Repita as duas rotas com `clienteId` ou `tecnicoSub` da seção 7N | Exportações respeitam os filtros e apresentam os mesmos números que `/api/relatorios/sla`. |
| 7O.4 | Inverta as datas e depois chame sem token | `400` para período inválido e `401` sem autenticação. |

## 8. Desfecho

| #   | Passo                                                       | Resultado esperado                                            |
| --- | ----------------------------------------------------------- | ------------------------------------------------------------- |
| 8.1 | `make unit-test`                                            | Todos passam                                                  |
| 8.2 | `make integration-test` (Docker ligado)                     | Todos passam; o `OpenApiContratoTest` passa (contrato em dia) |
| 8.3 | Opcional: `make run-dev-down` para limpar os dados de teste | —                                                             |

Se `make` reclamar de permissão no `target/` (parte dele é do root, criada pelo container de dev), rode `sudo chown -R $USER target` uma vez.

## 9. Ensaio local de carga com k6

Em um host Linux dedicado, com Docker local, Docker Compose 2.24.4+ e Python 3.10+, rode a partir do backend. O checkout do `ms-notifications` fica no diretório irmão por padrão.

| Passo | Resultado esperado |
| --- | --- |
| `make load-test-smoke` | Um chamado, quatro respostas `201, 200, 200, 200` em ordem, um e-mail de posicionamento e uma notificação interna de atribuição. |
| `make load-test` | Duas rodadas, cada uma em stack nova. Aquecimento de 30 s a 1 chamado/s, seguido de 60 s por patamar a 1, 2 e 4 chamados/s. |
| Abra o `resultado.json` e os resultados de cada patamar na pasta impressa pelo executor. | O resultado resume p95 em ms por operação, erros por status, chamados iniciados e concluídos, iterações descartadas e duração da drenagem. |
| Confira `entregas.json`, `outbox-eventos.jsonl` e `recursos.jsonl`. | Uma entrega de cada tipo por chamado com a respectiva operação aceita. Filas de falha vazias e amostras dos recursos do host e dos containers. |
| Confira `compose-down.log` e `configuracao.json` de cada rodada. | O log registra a remoção dos recursos de cada projeto. A configuração guarda os parâmetros, os SHAs e os IDs das imagens para repetir a medição. |

O terminal mostra o projeto, a rodada e as etapas da subida à desmontagem. Quando a etapa fica sem saída por 30 s, o executor informa o tempo decorrido. A saída da construção e da subida também fica em `compose-up.log`. Se o Compose indicar um serviço com falha, confira os detalhes em `compose.log` da rodada.

Para verificar o cancelamento, execute `make load-test-smoke`, pressione Ctrl+C durante a subida e aguarde a desmontagem. A saída no shell deve ser 130 e o `resultado.json` deve registrar `cancelada: true`, `sinal: "SIGINT"` e `stackRemovida: true` na rodada. Com `SIGTERM`, a saída do executor é 143. Use o projeto em `configuracao.json` para conferir no Docker que os recursos daquela rodada foram removidos.

`operacoes.jsonl` guarda cada status HTTP com o ID do chamado e da operação. `k6.json` guarda o resumo completo. `entregas.json` relaciona as operações aceitas aos IDs de notificação e registra as sondagens da drenagem. A drenagem é medida da última resposta HTTP até a primeira leitura estável com as entregas presentes e a outbox e as filas de trabalho vazias. A confirmação exige mais um ciclo de estatísticas do broker.

Se `taxaPlanejadaAtingida` for `false`, compare `descartadas` e a ocupação dos VUs no resumo com o uso de CPU, memória, espera por I/O, I/O de blocos e profundidade das filas no `recursos.jsonl`. CPU do host é medida como percentual sobre todos os núcleos lógicos. CPU, memória e I/O de cada container vêm do `docker stats`. Compare as diferenças entre amostras do mesmo dispositivo em `discos`. Cada vetor vem de `/proc/diskstats` após o nome do dispositivo, com setores lidos na terceira posição e setores gravados na sétima. O resultado registra separadamente a vazão planejada e a conclusão das jornadas e entregas observadas.

## O que este plano não cobre

- **Compensação** (conta removida quando o banco falha) e **e-mail que falha depois do commit:** precisam de falha simulada; estão nos testes automáticos (`CadastroUsuarioTest`).
- **Timeout e retry da Admin API do Keycloak:** precisam de um Keycloak lento; estão no `KeycloakAdminAdapterTest`.
- **Swagger desligado** em test/prod: `OpenApiDesligadoTest`.
- **Falha no banco depois da gravação no storage (objeto órfão), teto de megapixels e as oito orientações do EXIF ([evidência - 02]):** precisam de falha simulada ou de imagens montadas à mão; estão no `RecepcaoEvidenciaTest` e no `SanitizadorImagemTest`.
- **SLA ([sla - 01] a [sla - 05]):** a abertura e a prioridade já acionam os relógios (seção 7D); a reabertura e a apuração ainda não têm operação que as acione e estão nos testes automáticos (`RelogiosSlaTest`, `ApuracaoSlaTest`, `ConsultaChamadoTest`).
- **Transições, histórico de estado e atendimentos ([chamado - 01] e [chamado - 02]):** a atribuição, o início do atendimento e o cancelamento já mudam o estado (seções 7E e 7F); a resolução, a reabertura e o encerramento ainda não existem; estão no `ChamadoModeloTest` e no `AtendimentoChamadoTest`. Na seção 7D o estado é alterado por SQL só para exercitar as consultas.
