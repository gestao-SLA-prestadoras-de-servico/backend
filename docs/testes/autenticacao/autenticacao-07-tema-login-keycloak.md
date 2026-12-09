# Testes — [autenticação - 07] Tema de login FlowSLA no Keycloak

> Executados em 07/12/2026, na branch `feat/autenticacao-07` (alterações ainda não commitadas). Frontend na `feature/FE-36-kc-visual`, servido com `ng serve` na 4200.

## Resultados

| # | O que foi testado | Como | Resultado esperado | Resultado obtido | Status |
| --- | --- | --- | --- | --- | --- |
| 1 | Import limpo com o tema | Projeto compose separado `-p flowsla-verificacao` (base + test, `.env.dev`), só `keycloak`; `kcadm get realms/flowsla`; derrubado com `down -v` | realm com `loginTheme flowsla`, `pt-BR` e `displayName FLOWSLA` | os cinco campos conforme o JSON | ✅ |
| 2 | HTML do login usa o tema | No mesmo projeto, `GET /realms/flowsla/protocol/openid-connect/auth` com PKCE | 200; classes `flowsla-access*`; `access-shell.css` e `flowsla.css` carregados | 200, `<title>Entrar em FLOWSLA`, as cinco classes e os dois CSS | ✅ |
| 3 | Ambiente dev existente | Keycloak recriado (`up -d keycloak`) e realm atualizado com o `kcadm update` da task | tema aplicado sem apagar dados | aplicado; volumes `infra_*` intactos | ✅ |
| 4 | Visual no navegador (desktop) | `localhost:4200/login` → **Entrar** | mesmo layout do Angular: símbolo, FLOWSLA, título centralizado, campos em português, foto à direita | conforme o esperado | ✅ |
| 5 | Estado de erro | Usuário inexistente, senha vazia | mensagem em português no campo | "Nome de usuário ou senha inválida." em vermelho | ✅ |
| 6 | Celular (375 × 812) | Emulação de viewport | coluna única sem foto, sem rolagem lateral | conforme o esperado | ✅ |

## Observações

- Nenhum código Java mudou, então a suíte Maven não foi rodada.
- Login com credencial válida até o retorno ao `/app` não foi verificado nesta task. O fluxo de autenticação não mudou, só o CSS e as classes.
- Telas de recuperação de senha e de definição de senha (e-mail de RN-138) usam o mesmo template e não foram abertas.
