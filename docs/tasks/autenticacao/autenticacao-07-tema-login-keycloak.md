# [autenticação - 07] Tema de login FlowSLA no Keycloak

> Requisitos: RF-01 (autenticação por IdP externo) · Depende de: [autenticação - 01] · Par do frontend: FE-36 (`feature/FE-36-kc-visual`)

## Contexto

O FE-36 trouxe o visual FLOWSLA às telas de acesso do Angular, com o `access-shell.css` preparado para o Keycloak (`#kc-header`). Mas a tela de login é servida pelo próprio Keycloak, na porta 8081, e o realm usava o tema padrão `keycloak.v2`: escuro, em inglês e sem nenhum CSS do front. O CSS nunca chegava lá porque não existia tema próprio nem `loginTheme` no realm.

## Problemática: critérios de aceite × solução

| Critério de aceite | Como foi resolvido |
| --- | --- |
| A tela de login do Keycloak segue o visual das telas de acesso do frontend | Tema `flowsla` em `infra/keycloak/themes/flowsla/login`, herdando `keycloak.v2`. O `theme.properties` troca as classes do layout (`kcLogin`, `kcLoginContainer`, `kcLoginMain`, `kcLoginMainTitle`, `kcButtonPrimaryClass`) pelas classes `flowsla-access*`, e carrega o `access-shell.css` do front mais o `flowsla.css`, que tem só os ajustes do HTML do Keycloak. |
| O realm usa o tema e fala português | `realm-flowsla.json`: `loginTheme: flowsla`, `displayName: FLOWSLA`, `internationalizationEnabled`, `supportedLocales: [pt-BR]`, `defaultLocale: pt-BR`. |
| O tema sobe junto com o Keycloak em qualquer ambiente | `infra/docker-compose.yml` monta `./keycloak/themes` em `/opt/keycloak/themes`. O import passou a montar só o `realm-flowsla.json`, para a pasta de temas não ficar dentro de `data/import`. |

## Passos técnicos realizados

- [x] **Tema `flowsla` com herança de `keycloak.v2`**
  Só `theme.properties` e CSS, sem `.ftl` próprio: o template do Keycloak continua o oficial e muda só por classes.
- [x] **CSS compartilhado com o frontend**
  `resources/css/access-shell.css` é cópia de `frontend/src/app/features/access/access-shell.css`. A foto de apoio virou `::after` do `.flowsla-access`, porque o template do Keycloak não tem o elemento de imagem do Angular.
- [x] **Ativos locais**
  Manrope (`fonts/`), símbolo e foto de apoio (`img/`), copiados do frontend. Nenhuma chamada externa na tela de login.
- [x] **Realm e compose**
  Ver tabela acima.

## Decisões

| Tema | Decisão | Motivo |
| --- | --- | --- |
| Onde mora o tema | No backend, junto do realm | Escolha do usuário. O Keycloak é infraestrutura do backend, então dev e prod sobem o tema sem depender do repositório do frontend. O custo é manter o `access-shell.css` em cópia. |
| Template | Herdar `keycloak.v2` e trocar classes | Sem `.ftl` copiado, a atualização do Keycloak não exige reaplicar mudanças no template. |
| CSS do `keycloak.v2` | Não carregado (`styles` sem `css/styles.css`) | Ele força o fundo escuro, o cabeçalho branco com `!important` e a borda azul do cartão, tudo contrário ao visual FLOWSLA. O PatternFly (`stylesCommon`) continua. |
| Idioma | Só `pt-BR` | Com um idioma só, o seletor de idioma não aparece. |

## Atenção ao atualizar um ambiente existente

- O realm só é importado quando não existe. Num ambiente já criado, aplique pela Admin API (sem apagar dados):

  ```bash
  docker exec infra-keycloak-1 bash -c '/opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080 --realm master --user "$KC_BOOTSTRAP_ADMIN_USERNAME" --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" && /opt/keycloak/bin/kcadm.sh update realms/flowsla -s displayName=FLOWSLA -s loginTheme=flowsla -s internationalizationEnabled=true -s "supportedLocales=[\"pt-BR\"]" -s defaultLocale=pt-BR'
  ```

- O volume novo exige recriar o container: `docker compose ... up -d keycloak`.
- Em prod (`start`), o Keycloak guarda o tema em cache: mudança no CSS pede reinício do container.
- Ao mudar `frontend/src/app/features/access/access-shell.css`, copie o arquivo para `infra/keycloak/themes/flowsla/login/resources/css/`.

## Como verificar

Suba o frontend e o Keycloak, abra `http://localhost:4200/login` e clique em **Entrar**. A tela do Keycloak deve mostrar o símbolo, "FLOWSLA", "Entrar na sua conta", campos em português e a foto à direita a partir de 960 px.
