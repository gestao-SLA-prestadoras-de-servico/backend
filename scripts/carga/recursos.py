"""Amostras do host Linux e dos containers do ensaio."""

import json
import os
import platform
import subprocess
import threading
import time
from pathlib import Path


def cpu():
    with Path("/proc/stat").open() as arquivo:
        return list(map(int, arquivo.readline().split()[1:9]))


def dados_host(caminho):
    with Path("/proc/diskstats").open() as arquivo:
        discos = {campos[2]: list(map(int, campos[3:])) for linha in arquivo
                  if (campos := linha.split())}
    with Path("/proc/meminfo").open() as arquivo:
        memoria = {campo.rstrip(":"): int(valor) for campo, valor, *_ in map(str.split, arquivo)
                   if campo in ("MemTotal:", "MemAvailable:", "SwapTotal:", "SwapFree:")}
    espaco = os.statvfs(caminho)
    return {
        "memoriaKiB": memoria, "carga": os.getloadavg(), "discos": discos,
        "espacoLivreBytes": espaco.f_bavail * espaco.f_frsize,
    }


def host(caminho):
    with Path("/proc/cpuinfo").open() as arquivo:
        modelo = next((linha.split(":", 1)[1].strip() for linha in arquivo
                       if linha.startswith(("model name", "Hardware"))), platform.machine())
    return {"sistema": platform.platform(), "cpu": modelo, "cpusLogicas": os.cpu_count(), **dados_host(caminho)}


class Recursos:
    def __init__(self, etapa, projeto, arquivo, intervalo, metricas):
        self.etapa = etapa
        self.projeto = projeto
        self.arquivo = arquivo
        self.intervalo = intervalo
        self.metricas = metricas
        self.fim = threading.Event()
        self.thread = threading.Thread(target=self.coletar)
        self.erros = []

    def __enter__(self):
        self.thread.start()
        return self

    def __exit__(self, *_):
        self.fim.set()
        self.thread.join()

    def coletar(self):
        anterior = cpu()
        with self.arquivo.open("w") as arquivo:
            while not self.fim.wait(0):
                inicio = time.monotonic()
                atual = cpu()
                delta = [a - b for a, b in zip(atual, anterior)]
                total = sum(delta)
                anterior = atual
                amostra = {"timestamp": time.time(), "etapa": self.etapa, **dados_host(self.arquivo.parent),
                           "cpuJiffies": atual,
                           "cpuOcupadaPct": round(100 * (total - delta[3] - delta[4]) / total, 2) if total else None,
                           "cpuEsperaIoPct": round(100 * delta[4] / total, 2) if total else None}
                amostra["containers"] = self.capturar("docker stats", self.containers)
                amostra["aplicacao"] = self.capturar("métricas da aplicação", self.metricas)
                arquivo.write(json.dumps(amostra) + "\n")
                arquivo.flush()
                self.fim.wait(max(0, self.intervalo - (time.monotonic() - inicio)))

    def capturar(self, origem, consulta):
        try:
            return consulta()
        except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as erro:
            mensagem = f"{origem}: {erro}"
            self.erros.append(mensagem)
            return {"erro": mensagem}

    def containers(self):
        ids = subprocess.check_output(["docker", "ps", "-q", "--filter",
                                       f"label=com.docker.compose.project={self.projeto}"], text=True, timeout=10).split()
        if not ids:
            return []
        saida = subprocess.check_output(["docker", "stats", "--no-stream", "--format", "{{json .}}", *ids],
                                        text=True, timeout=15)
        return [json.loads(linha) for linha in saida.splitlines()]
