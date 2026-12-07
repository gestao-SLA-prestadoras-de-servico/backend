#!/usr/bin/env python3
"""Executa um ensaio descartável de carga do FlowSLA no Docker Compose local."""

import argparse
import base64
import json
import os
import secrets
import shutil
import signal
import subprocess
import sys
import tempfile
import threading
import time
from collections import Counter
from contextlib import contextmanager, suppress
from datetime import datetime, timedelta
from functools import partial
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import ProxyHandler, Request, build_opener
from zoneinfo import ZoneInfo

from entregas import conferir, drenar, emails, notificacoes
from recursos import Recursos, host

SCRIPTS = Path(__file__).resolve().parent
BACKEND = SCRIPTS.parents[1]
CLIENTE_K6 = "flowsla-k6"
REALM = "/realms/flowsla"
LIMITE_DRENAGEM = 120
INTERVALO_AMOSTRAS = 5
INTERVALO_PROGRESSO = 30
TIMEOUT_PREPARACAO = 15
FASES = {
    "smoke": [("smoke", 1, 0, 1)],
    "baseline": [("aquecimento", 1, 30, 8), ("1-cps", 1, 60, 8),
                 ("2-cps", 2, 60, 16), ("4-cps", 4, 60, 32)],
}
HTTP = build_opener(ProxyHandler({}))
PORTAS = {"backend-app": 8080, "keycloak": 8080, "mailpit": 8025, "ms-notificacoes": 8081, "rabbitmq": 15672}


def gravar(arquivo, dados):
    arquivo.write_text(json.dumps(dados, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def comando(*args):
    return subprocess.check_output(args, text=True, timeout=15, start_new_session=True).strip()


def fonte(repo, caminhos):
    return {"sha": comando("git", "-C", repo, "rev-parse", "HEAD"),
            "alteracoesNoBuild": comando("git", "-C", repo, "status", "--porcelain", "--", *caminhos).splitlines()}


class Cancelamento(Exception):
    pass


class Interrupcao:
    def __init__(self):
        self.sinal = None

    def registrar(self, sinal, _):
        # A desmontagem também precisa terminar se o usuário repetir Ctrl+C.
        if self.sinal is None:
            self.sinal = signal.Signals(sinal)

    def verificar(self):
        if self.sinal is not None:
            raise Cancelamento


@contextmanager
def acompanhar(etapa):
    inicio = ultima_saida = time.monotonic()
    terminou = threading.Event()

    def mostrar(linha):
        nonlocal ultima_saida
        with suppress(BrokenPipeError):
            print(linha, end="", flush=True)
        ultima_saida = time.monotonic()

    def informar_espera():
        while not terminou.wait(max(0, ultima_saida + INTERVALO_PROGRESSO - time.monotonic())):
            agora = time.monotonic()
            if agora - ultima_saida >= INTERVALO_PROGRESSO:
                mostrar(f"{etapa} em andamento há {int(agora - inicio)} s.\n")

    mostrar(f"{etapa}\n")
    relogio = threading.Thread(target=informar_espera)
    relogio.start()
    try:
        yield mostrar
    finally:
        terminou.set()
        relogio.join()


class Stack:
    def __init__(self, trabalho, ms, interrupcao):
        self.projeto = "flowsla-carga-" + secrets.token_hex(5)
        self.trabalho = trabalho
        self.interrupcao = interrupcao
        env_original = BACKEND / ".envs/.env.dev.example"
        self.env = dict(linha.split("=", 1) for linha in env_original.read_text().splitlines()
                        if linha.strip() and not linha.lstrip().startswith("#"))
        for chave in self.env:
            if chave.endswith(("_PASSWORD", "_SECRET")):
                self.env[chave] = secrets.token_hex(24)
        self.env.update(
            ENVIRONMENT=self.projeto, JPA_SHOW_SQL="false", API_DOCS_ENABLED="false",
            KEYCLOAK_ISSUER_URI="http://keycloak:8080" + REALM,
            KEYCLOAK_JWK_SET_URI="http://keycloak:8080" + REALM + "/protocol/openid-connect/certs",
            MINIO_SECRET_KEY=self.env["MINIO_ROOT_PASSWORD"],
        )
        self.senha_usuarios = secrets.token_hex(24)
        self.segredo_k6 = secrets.token_hex(24)
        realm_dir = trabalho / "keycloak"
        realm_dir.mkdir()
        realm = json.loads((BACKEND / "infra/keycloak/realm-flowsla.json").read_text())
        frontend = next(cliente for cliente in realm["clients"] if cliente["clientId"] == "flowsla-frontend")
        realm["clients"].append({
            "clientId": CLIENTE_K6, "enabled": True, "protocol": "openid-connect", "publicClient": False,
            "standardFlowEnabled": False, "directAccessGrantsEnabled": True, "serviceAccountsEnabled": False,
            "secret": self.segredo_k6, "protocolMappers": frontend["protocolMappers"],
            "attributes": {"access.token.lifespan": "600"},
        })
        gravar(realm_dir / "realm-flowsla.json", realm)

        rabbitmq = trabalho / "rabbitmq"
        shutil.copytree(BACKEND / "infra/rabbitmq", rabbitmq, ignore=shutil.ignore_patterns("definitions.json"))
        (rabbitmq / "definitions.json").touch()
        self.filas_esperadas = {fila["name"] for fila in json.loads((rabbitmq / "topologia.json").read_text())["queues"]}
        env_file = trabalho / "stack.env"
        env_file.write_text("".join(f"{k}={v}\n" for k, v in self.env.items()))
        self.compose_env = {
            **os.environ, **self.env, "CARGA_ENV_FILE": str(env_file), "CARGA_SCRIPTS_DIR": str(SCRIPTS),
            "CARGA_MS_DIR": str(ms), "CARGA_RABBITMQ_DIR": str(rabbitmq), "CARGA_REALM_DIR": str(realm_dir),
            "CARGA_UID_GID": f"{os.getuid()}:{os.getgid()}", "CARGA_WORK_DIR": str(trabalho),
            "CARGA_ETAPA_DIR": str(trabalho),
        }
        self.urls = {}
        self.base = ["docker", "compose", "--ansi", "never", "-p", self.projeto, "--env-file", env_file,
                     "-f", BACKEND / "infra/docker-compose.yml", "-f", SCRIPTS / "compose.yaml"]

    def compose(self, *args, **kwargs):
        return subprocess.run([*self.base, *args], env=self.compose_env, text=True, start_new_session=True, **kwargs)

    def compose_acompanhado(self, arquivo, etapa, *args, timeout=None, desmontando=False):
        if not desmontando:
            self.interrupcao.verificar()
        comando = [*self.base, *args]
        with arquivo.open("a", encoding="utf-8") as log, acompanhar(etapa) as mostrar, subprocess.Popen(
                comando, env=self.compose_env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                text=True, encoding="utf-8", errors="replace", start_new_session=True) as processo:
            def copiar_saida():
                for linha in processo.stdout:
                    log.write(linha)
                    log.flush()
                    mostrar(linha)

            leitor = threading.Thread(target=copiar_saida)
            leitor.start()
            prazo = None if timeout is None else time.monotonic() + timeout
            try:
                while processo.poll() is None:
                    if not desmontando:
                        self.interrupcao.verificar()
                    restante = 1 if prazo is None else min(1, prazo - time.monotonic())
                    if restante <= 0:
                        raise subprocess.TimeoutExpired(comando, timeout)
                    with suppress(subprocess.TimeoutExpired):
                        processo.wait(timeout=restante)
            except (Cancelamento, subprocess.TimeoutExpired):
                # Docker chama o plugin Compose como subprocesso, no mesmo grupo.
                with suppress(ProcessLookupError):
                    os.killpg(processo.pid, signal.SIGTERM)
                leitor.join(timeout=10)
                if leitor.is_alive() or processo.poll() is None:
                    with suppress(ProcessLookupError):
                        os.killpg(processo.pid, signal.SIGKILL)
                processo.wait()
                raise
            finally:
                leitor.join()
        if not desmontando:
            self.interrupcao.verificar()
        return processo.returncode

    def requisitar(self, servico, caminho, *, token=None, dados=None, form=None, metodo=None, esperado=200, prazo=None,
                   json_resposta=True, basic=False, timeout=5):
        headers = {}
        if token:
            headers["Authorization"] = "Bearer " + token
        if basic:
            credenciais = f'{self.env["RABBITMQ_USER"]}:{self.env["RABBITMQ_PASSWORD"]}'
            headers["Authorization"] = "Basic " + base64.b64encode(credenciais.encode()).decode()
        corpo = None
        if dados is not None:
            corpo = json.dumps(dados).encode()
            headers["Content-Type"] = "application/json"
        if form is not None:
            corpo = urlencode(form).encode()
            headers["Content-Type"] = "application/x-www-form-urlencoded"
        if prazo is not None:
            timeout = min(timeout, prazo - time.monotonic())
        if timeout <= 0:
            raise TimeoutError("Prazo de drenagem atingido")
        requisicao = Request(self.urls[servico] + caminho, corpo, headers, method=metodo)
        try:
            with HTTP.open(requisicao, timeout=timeout) as resposta:
                if resposta.status != esperado:
                    raise RuntimeError(f"{servico} {caminho}: HTTP {resposta.status}, esperado {esperado}")
                if esperado == 204:
                    return None
                return json.load(resposta) if json_resposta else resposta.read().decode()
        except HTTPError as erro:
            codigo = None
            with erro:
                try:
                    problema = json.load(erro)
                    codigo = problema.get("codigo") or problema.get("error")
                except (OSError, ValueError, AttributeError):
                    pass
            motivo = f" ({codigo})" if codigo else ""
            raise RuntimeError(
                f"{requisicao.get_method()} {servico} {caminho}: HTTP {erro.code}{motivo}, esperado {esperado}"
            ) from erro
        except OSError as erro:
            raise RuntimeError(f"{requisicao.get_method()} {servico} {caminho}: {erro}") from erro

    def iniciar(self, saida, config):
        log = saida / "compose-up.log"
        codigo = self.compose_acompanhado(log, "Obtendo a imagem do k6", "--profile", "carga", "pull", "k6")
        if codigo:
            raise RuntimeError(f"Falha ao obter a imagem do k6 (código {codigo}). Log em {log}")
        codigo = self.compose_acompanhado(log, "Construindo e subindo os serviços (Compose)", "--progress", "plain",
                                           "up", "-d", "--build", "--wait", "--wait-timeout", "600", *PORTAS, "minio")
        if codigo:
            raise RuntimeError(f"Falha ao subir os serviços indicados pelo Compose (código {codigo}). Log em {log}")
        for servico, porta in PORTAS.items():
            self.interrupcao.verificar()
            endereco = self.compose("port", servico, str(porta), capture_output=True,
                                    check=True, timeout=15).stdout.strip()
            self.urls[servico] = "http://" + endereco

        probes = [
            ("backend-app", "/actuator/health"), ("keycloak", REALM + "/.well-known/openid-configuration"),
            ("ms-notificacoes", "/actuator/health/readiness"), ("mailpit", "/api/v1/info"), ("rabbitmq", "/api/overview"),
        ]
        for servico, rota in probes:
            with acompanhar(f"Conferindo a prontidão de {servico}"):
                prazo = time.monotonic() + 90
                while True:
                    self.interrupcao.verificar()
                    try:
                        self.requisitar(servico, rota, basic=servico == "rabbitmq")
                        break
                    except (OSError, RuntimeError) as erro:
                        if time.monotonic() >= prazo:
                            raise RuntimeError(f"{servico} não ficou pronto. Log em {log}. {erro}") from erro
                        time.sleep(2)
        ids = self.compose("ps", "-aq", capture_output=True, check=True, timeout=15).stdout.split()
        config["imagens"] = [json.loads(linha) for linha in comando(
            "docker", "inspect", "--format", '{"container":{{json .Name}},"tag":{{json .Config.Image}},"id":{{json .Image}}}',
            *ids).splitlines()]
        config["imagemK6Id"] = comando("docker", "image", "inspect", "--format", "{{.Id}}", "grafana/k6:1.6.1")
        gravar(saida / "configuracao.json", config)

    def token(self, client_id, **campos):
        self.interrupcao.verificar()
        return self.requisitar("keycloak", REALM + "/protocol/openid-connect/token",
                               form={"client_id": client_id, **campos}, timeout=TIMEOUT_PREPARACAO)["access_token"]

    def usuario(self, nome, senha):
        return self.token(CLIENTE_K6, grant_type="password", client_secret=self.segredo_k6, username=nome, password=senha)

    def gestor(self):
        return self.usuario("gestor", self.env["KEYCLOAK_GESTOR_PASSWORD"])

    def preparar(self):
        requisitar = partial(self.requisitar, timeout=TIMEOUT_PREPARACAO)
        gestor = self.gestor()
        admin = requisitar("keycloak", "/realms/master/protocol/openid-connect/token", form={
            "client_id": "admin-cli", "grant_type": "password", "username": self.env["KEYCLOAK_ADMIN_USER"],
            "password": self.env["KEYCLOAK_ADMIN_PASSWORD"],
        })["access_token"]
        hoje = datetime.now(ZoneInfo(self.env["FUSO_HORARIO"])).date()
        politicas = requisitar("backend-app", "/api/politicas", token=gestor)["content"]
        politica = next((item["id"] for item in politicas if item["nome"] == "Padrão"), None)
        if politica is None:
            raise RuntimeError("Política de SLA Padrão não encontrada")

        def cadastrar(caminho, dados):
            self.interrupcao.verificar()
            return requisitar("backend-app", "/api/" + caminho, token=gestor, dados=dados, esperado=201)

        empresas = []
        for indice in range(1, 5):
            contato = f"contato-{indice}@example.com"
            empresa = cadastrar("clientes", {
                "razaoSocial": f"Empresa Sintética {indice}", "emailContato": contato,
                "endereco": {"logradouro": "Rua de Ensaio", "numero": "1", "bairro": "Centro", "cidade": "Fortaleza",
                             "uf": "CE", "cep": "60000000"},
            })
            contrato = cadastrar("contratos", {
                "clienteId": empresa["id"], "codigo": f"CARGA-{indice}", "inicioVigencia": str(hoje - timedelta(days=1)),
                "fimVigencia": str(hoje + timedelta(days=30)),
            })
            requisitar("backend-app", f'/api/contratos/{contrato["id"]}/politica', token=gestor,
                       metodo="PUT", dados={"politicaId": politica})
            conta = {"empresaId": empresa["id"], "contratoId": contrato["id"], "emailContato": contato}
            for perfil in ("CLIENTE", "TECNICO"):
                chave = perfil.lower()
                email = f"{chave}-{indice}@example.com"
                dados = {"nome": f"{perfil.title()} Carga {indice}", "email": email, "perfil": perfil}
                if perfil == "CLIENTE":
                    dados["clienteId"] = empresa["id"]
                usuario = cadastrar("usuarios", dados)
                rota = "/admin/realms/flowsla/users/" + usuario["sub"]
                requisitar("keycloak", rota + "/reset-password", token=admin, metodo="PUT", esperado=204,
                           dados={"type": "password", "value": self.senha_usuarios, "temporary": False})
                requisitar("keycloak", rota, token=admin, metodo="PUT", esperado=204,
                           dados={"emailVerified": True, "requiredActions": []})
                conta[chave] = email
                conta[chave + "Sub"] = usuario["sub"]
            empresas.append(conta)
        return empresas

    def filas(self, prazo=None):
        filas = self.requisitar("rabbitmq", "/api/queues/%2F?disable_stats=false", basic=True, prazo=prazo)
        if not self.filas_esperadas <= {fila["name"] for fila in filas}:
            raise RuntimeError("Filas esperadas não encontradas no RabbitMQ")
        return [{"nome": fila["name"], "mensagens": fila["messages"], "prontas": fila["messages_ready"],
                 "semAck": fila["messages_unacknowledged"], "consumidores": fila["consumers"],
                 "estatisticas": fila.get("message_stats", {})} for fila in filas]

    def consultar_outbox(self, sql, prazo=None):
        restante = 5 if prazo is None else min(5, prazo - time.monotonic())
        if restante <= 0:
            raise TimeoutError("Prazo de drenagem atingido")
        try:
            resultado = self.compose("exec", "-T", "postgres", "psql", "-XAt", "-v", "ON_ERROR_STOP=1", "-U",
                                     self.env["POSTGRES_ADMIN_USER"], "-d", "app_principal", "-c", sql,
                                     capture_output=True, timeout=restante, check=True)
        except subprocess.SubprocessError as erro:
            raise RuntimeError("Falha ao consultar a outbox no PostgreSQL") from erro
        return resultado.stdout

    def outbox(self, prazo):
        return json.loads(self.consultar_outbox("""
            select json_build_object('pendentes', count(*) filter (where publicado_em is null),
                'publicados', count(publicado_em), 'tentativasComFalha', coalesce(sum(tentativas), 0),
                'pendenteMaisAntigoSegundos', extract(epoch from
                    (now() - min(criado_em) filter (where publicado_em is null))))
            from outbox_eventos
        """, prazo))

    def eventos_outbox(self):
        return self.consultar_outbox("""
            select json_build_object('eventoId', evento_id, 'chamadoId', payload #>> '{chamado,id}',
                'tipo', tipo, 'routingKey', routing_key, 'tentativasComFalha', tentativas,
                'criadoEm', criado_em, 'publicadoEm', publicado_em)
            from outbox_eventos
            order by criado_em, id
        """)

    def medir(self, token):
        coleta = {}
        for servico, prefixo in (("backend-app", "outbox_"), ("ms-notificacoes", "notificacoes_")):
            dados = self.requisitar(servico, "/actuator/prometheus", token=token, json_resposta=False)
            coleta[servico] = [linha for linha in dados.splitlines() if linha.startswith(prefixo)]
        coleta["filas"] = self.filas()
        return coleta

    def recursos_da_stack(self):
        filtro = f"label=com.docker.compose.project={self.projeto}"
        return [f"{tipo} {recurso}" for tipo, opcoes in (("container", "-aq"), ("volume", "-q"), ("network", "-q"))
                for recurso in comando("docker", tipo, "ls", opcoes, "--filter", filtro).splitlines()]

    def fechar(self, saida):
        with acompanhar("Recolhendo os logs da stack"):
            for arquivo, args in (("compose-ps.log", ["ps", "-a"]), ("compose.log", ["logs", "--no-color"])):
                with (saida / arquivo).open("w") as log:
                    try:
                        self.compose(*args, stdout=log, stderr=subprocess.STDOUT, timeout=30)
                    except (OSError, subprocess.TimeoutExpired) as erro:
                        log.write(f"Falha ao recolher o log. {erro}\n")
        log = saida / "compose-down.log"
        for tentativa in range(3):
            acao = "Desmontando" if tentativa == 0 else "Repetindo a desmontagem do"
            codigo = self.compose_acompanhado(log, f"{acao} projeto {self.projeto}", "--profile", "carga", "down", "-v",
                                              "--remove-orphans", "--rmi", "local", desmontando=True)
            recursos = self.recursos_da_stack()
            if not recursos and self.interrupcao.sinal is not None:
                # O daemon ainda pode concluir operações de criação já aceitas.
                time.sleep(5)
                recursos = self.recursos_da_stack()
            if codigo == 0 and not recursos:
                return True
            mensagem = f"Desmontagem incompleta (código {codigo}, {len(recursos)} recursos restantes). Log em {log}"
            print(mensagem, file=sys.stderr, flush=True)
            with log.open("a", encoding="utf-8") as arquivo:
                arquivo.write(mensagem + "\n")
        return False


def executar_etapa(stack, saida, etapa, empresas, operacoes, dlqs, fase):
    nome, taxa, duracao, vus = fase
    print(f"{saida.parent.name}/{saida.name}/{nome}", flush=True)
    etapa.mkdir()
    with acompanhar("Obtendo os tokens do patamar"):
        gestor = stack.gestor()
        clientes = [{"contratoId": empresa["contratoId"], "tecnicoSub": empresa["tecnicoSub"],
                     "cliente": stack.usuario(empresa["cliente"], stack.senha_usuarios)} for empresa in empresas]
        tecnicos = [stack.usuario(empresa["tecnico"], stack.senha_usuarios) for empresa in empresas]
        metricas = stack.token("flowsla-metrics", grant_type="client_credentials",
                               client_secret=stack.env["KEYCLOAK_METRICS_CLIENT_SECRET"])
    gravar(stack.trabalho / "patamar.json", {"etapa": nome, "taxa": taxa, "duracao": duracao, "vus": vus,
                                            "tokens": {"gestor": gestor, "empresas": clientes}})
    stack.compose_env["CARGA_ETAPA_DIR"] = str(etapa)
    coleta = Recursos(nome, stack.projeto, etapa / "recursos.jsonl", INTERVALO_AMOSTRAS,
                      lambda: stack.medir(metricas))
    arquivo_operacoes = etapa / "operacoes.jsonl"

    def observar(prazo):
        stack.interrupcao.verificar()

        def mail(rota):
            stack.interrupcao.verificar()
            return stack.requisitar("mailpit", rota, prazo=prazo)

        def ms(rota, token):
            stack.interrupcao.verificar()
            return stack.requisitar("ms-notificacoes", rota, token=token, prazo=prazo)

        outbox = stack.outbox(prazo)
        filas = stack.filas(prazo)
        entregas = conferir(operacoes, empresas, list(emails(mail)),
                            [list(notificacoes(ms, token)) for token in [*tecnicos, gestor]])
        return {"outbox": outbox, "filas": filas, "entregas": entregas}

    with coleta:
        codigo_k6 = stack.compose_acompanhado(etapa / "k6.log", f"Executando o k6 no patamar {nome}",
                                              "--profile", "carga", "run", "--no-deps", "-T", "k6", "run",
                                              "--quiet", "--log-format", "raw", "--console-output",
                                              "/artefatos/operacoes.jsonl", "/carga/fluxo.js", timeout=duracao + 120)
        registros = [json.loads(linha) for linha in arquivo_operacoes.read_text().splitlines()] if arquivo_operacoes.exists() else []
        operacoes.extend(registros)
        fim_trafego = max((op["fimMs"] / 1000 for op in registros), default=time.time())
        with acompanhar(f"Aguardando a drenagem do patamar {nome} por até {LIMITE_DRENAGEM} s"):
            entregas = drenar(observar, fim_trafego, LIMITE_DRENAGEM)
            gravar(etapa / "entregas.json", entregas)

    resumo = etapa / "k6.json"
    metricas_k6 = json.loads(resumo.read_text())["metrics"] if resumo.exists() else {}

    def metrica(nome, campo="count"):
        return metricas_k6.get(nome, {}).get("values", {}).get(campo)

    iniciadas = metrica("chamados_iniciados") or 0
    concluidas = metrica("chamados_concluidos") or 0
    descartadas = metrica("dropped_iterations") or 0
    erros = metrica("erros_http") or 0
    planejadas = taxa * duracao if duracao else 1
    enviados = Counter(op["operacao"] for op in registros)
    aceitos = Counter(op["operacao"] for op in registros if op["aceito"])
    erros_por_status = Counter(f'{op["operacao"]}:{op["status"]}' for op in registros if not op["aceito"])
    dlqs.update(entregas["filasDeFalha"])
    amostras = [json.loads(linha) for linha in (etapa / "recursos.jsonl").read_text().splitlines()]
    amostras_containers = [a["containers"] for a in amostras if isinstance(a["containers"], list) and a["containers"]]
    amostras_k6 = sum(any("-k6-run-" in item["Name"] for item in containers) for containers in amostras_containers)
    amostras_aplicacao = [a["aplicacao"] for a in amostras if "filas" in a["aplicacao"]]
    for amostra in amostras_aplicacao:
        for fila in amostra["filas"]:
            if fila["nome"].endswith(".dlq") and fila["mensagens"]:
                dlqs[fila["nome"]] = max(dlqs.get(fila["nome"], 0), fila["mensagens"])

    resultado = {
        "etapa": nome, "planejadas": planejadas, "iniciadas": iniciadas, "concluidas": concluidas,
        "descartadas": descartadas, "taxaPlanejadaAtingida": descartadas == 0 and iniciadas >= planejadas,
        "taxaEfetivaCps": round(iniciadas / duracao, 3) if duracao else None,
        "taxaConcluidaCps": round(concluidas / duracao, 3) if duracao else None,
        "p95Ms": {op: metrica(op + "_ms", "p(95)") for op in ("abertura", "prioridade", "posicionamento", "atribuicao")},
        "errosHttp": erros, "errosPorStatus": erros_por_status, "operacoesEnviadas": enviados,
        "operacoesAceitas": aceitos, "codigoSaidaK6": codigo_k6, "drenagemSegundos": entregas["segundos"],
        "filasDeFalha": dlqs.copy(), "errosDaColeta": coleta.erros, "amostrasHost": len(amostras),
        "amostrasContainers": len(amostras_containers), "amostrasK6": amostras_k6,
        "amostrasAplicacao": len(amostras_aplicacao),
        "ok": bool(codigo_k6 == 0 and iniciadas > 0 and concluidas == iniciadas and not erros and
                   entregas["ok"] and not dlqs and len(registros) == 4 * iniciadas and
                   amostras_containers and amostras_aplicacao and (nome == "smoke" or amostras_k6)),
    }
    if nome == "smoke":
        resultado["ok"] = resultado["ok"] and concluidas == 1 and len(entregas["entregas"]) == 2
    gravar(etapa / "resultado.json", resultado)
    (stack.trabalho / "patamar.json").unlink()
    print(f"  {concluidas}/{planejadas} chamados, {descartadas} descartadas, "
          f"drenagem {entregas['segundos']} s, {'OK' if resultado['ok'] else 'FALHA'}", flush=True)
    if not resultado["taxaPlanejadaAtingida"]:
        print("  A taxa planejada não foi atingida. Consulte recursos.jsonl e k6.json.", flush=True)
    return resultado


def rodada(ms, modo, saida, fontes, interrupcao):
    saida.mkdir()
    with tempfile.TemporaryDirectory(prefix="flowsla-carga-") as temporario:
        stack = Stack(Path(temporario), ms, interrupcao)
        print(f"{saida.name} do modo {modo} no projeto {stack.projeto}", flush=True)
        config = {
            "modo": modo, "projeto": stack.projeto, "inicioUtc": datetime.now(ZoneInfo("UTC")).isoformat(),
            "fontes": fontes, "host": host(saida), "docker": comando("docker", "version", "--format", "{{.Server.Version}}"),
            "compose": comando("docker", "compose", "version", "--short"),
            "containersAtivosAntes": comando("docker", "ps", "--format", "{{.Names}} {{.Image}}").splitlines(),
            "drainTimeoutSegundos": LIMITE_DRENAGEM, "amostrasIntervaloSegundos": INTERVALO_AMOSTRAS,
            "fuso": stack.env["FUSO_HORARIO"],
            "fases": [{"nome": nome, "taxaCps": taxa if duracao else None, "duracaoSegundos": duracao or None,
                       "vus": vus, "iteracoes": taxa * duracao if duracao else 1} for nome, taxa, duracao, vus in FASES[modo]],
        }
        gravar(saida / "configuracao.json", config)
        operacoes = []
        resultados = []
        dlqs = {}
        resultado = {"etapas": resultados, "ok": False}
        try:
            stack.iniciar(saida, config)
            with acompanhar("Preparando empresas, contratos e usuários"):
                empresas = stack.preparar()
            gravar(saida / "massa.json", empresas)
            for fase in FASES[modo]:
                interrupcao.verificar()
                resultados.append(executar_etapa(stack, saida, saida / fase[0], empresas, operacoes, dlqs, fase))
            resultado["ok"] = all(item["ok"] for item in resultados)
        except Cancelamento:
            print(f"Cancelamento por {interrupcao.sinal.name}. Encerrando a rodada.", file=sys.stderr, flush=True)
        except (OSError, KeyError, ValueError, RuntimeError, subprocess.SubprocessError) as erro:
            resultado["erro"] = str(erro)
            print(f"{stack.projeto}: {erro}. Veja os registros em {saida}", file=sys.stderr)
        finally:
            if resultados:
                try:
                    (saida / "outbox-eventos.jsonl").write_text(stack.eventos_outbox())
                except (OSError, RuntimeError) as erro:
                    resultado["erroOutbox"] = str(erro)
                    resultado["ok"] = False
            try:
                resultado["stackRemovida"] = stack.fechar(saida)
            except (OSError, subprocess.SubprocessError) as erro:
                resultado.update(stackRemovida=False, erroDesmontagem=str(erro))
                print(f"Falha ao desmontar {stack.projeto}. {erro}", file=sys.stderr, flush=True)
            if interrupcao.sinal is not None:
                resultado.update(cancelada=True, sinal=interrupcao.sinal.name)
            resultado["ok"] = resultado["ok"] and resultado["stackRemovida"] and interrupcao.sinal is None
            gravar(saida / "resultado.json", resultado)
    return resultado


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("modo", choices=FASES)
    parser.add_argument("--ms", type=Path, default=BACKEND.parent / "ms-notifications",
                        help="checkout do microsserviço (padrão: diretório irmão)")
    parser.add_argument("--saida", type=Path, default=BACKEND / "artefatos/carga",
                        help="diretório pai para os resultados")
    args = parser.parse_args()
    ms = args.ms.resolve()
    if not (ms / "Dockerfile").is_file() or not (ms / ".git").exists():
        parser.error("--ms deve indicar o checkout Git do ms-notifications")
    interrupcao = Interrupcao()
    for sinal in (signal.SIGINT, signal.SIGTERM):
        signal.signal(sinal, interrupcao.registrar)
    fontes = {
        "api": fonte(BACKEND, ["Dockerfile", ".dockerignore", ".mvn", "mvnw", "pom.xml", "src"]),
        "ms": fonte(ms, ["Dockerfile", ".dockerignore", ".mvn", "pom.xml", "src", "infra/keycloak", "docs"]),
    }
    args.saida.mkdir(parents=True, exist_ok=True)
    prefixo = datetime.now(ZoneInfo("UTC")).strftime(f"%Y%m%dT%H%M%SZ-{args.modo}-")
    saida = Path(tempfile.mkdtemp(prefix=prefixo, dir=args.saida.resolve()))
    print(f"Artefatos em {saida}", flush=True)
    rodadas = 2 if args.modo == "baseline" else 1
    resultados = []
    for i in range(rodadas):
        if interrupcao.sinal is not None:
            break
        resultados.append(rodada(ms, args.modo, saida / f"rodada-{i + 1}", fontes, interrupcao))
    ok = all(item["ok"] for item in resultados)
    resultado = {"modo": args.modo, "rodadas": resultados, "ok": ok}
    if interrupcao.sinal is not None:
        resultado.update(ok=False, cancelada=True, sinal=interrupcao.sinal.name)
        gravar(saida / "resultado.json", resultado)
        return 128 + interrupcao.sinal
    gravar(saida / "resultado.json", resultado)
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
