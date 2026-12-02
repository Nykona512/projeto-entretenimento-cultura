"""Amostragem diagnóstica opcional, sem dependências Python externas."""
import json
import subprocess
import time
from datetime import datetime
from threading import Event, Thread


SQL = """
SELECT json_build_object(
    'conexoes_cliente', count(*),
    'conexoes_ativas', count(*) FILTER (WHERE state = 'active'),
    'esperando_lock', count(*) FILTER (WHERE wait_event_type = 'Lock'),
    'esperando_advisory_lock', count(*) FILTER (
        WHERE wait_event_type = 'Lock' AND wait_event = 'advisory'),
    'outbox_sem_publicacao', (SELECT count(*) FROM evento_outbox WHERE publicado_em IS NULL),
    'publicados_sem_recibo', (SELECT count(*) FROM evento_outbox o
        LEFT JOIN evento_processado p ON p.evento_id = o.id
        WHERE o.publicado_em IS NOT NULL AND p.evento_id IS NULL))
FROM pg_stat_activity
WHERE datname = current_database() AND backend_type = 'client backend'
  AND pid <> pg_backend_pid();
"""


def executar(*args):
    return subprocess.run(args, check=True, capture_output=True, text=True,
                          encoding='utf-8', errors='replace', timeout=8).stdout.strip()


class MonitorCarga:
    """Amostras esparsas: não mede diretamente fila de espera do Hikari nem picos exatos."""

    def __init__(self, containers):
        self.containers = tuple(containers)
        self.fase = 'preparacao'
        self.amostras = []
        self.parar = Event()
        self.thread = Thread(target=self._coletar, name='monitor-carga', daemon=True)

    def start(self):
        self.thread.start()

    def stop(self):
        self.parar.set()
        self.thread.join(timeout=18)
        return {'amostras': list(self.amostras), 'coleta_encerrada': not self.thread.is_alive(),
                'limite_amostras': 1000}

    def _coletar(self):
        while not self.parar.is_set() and len(self.amostras) < 1000:
            inicio = time.monotonic()
            amostra = {'instante': datetime.now().isoformat(), 'fase': self.fase}
            try:
                raw = executar('docker', 'compose', 'exec', '-T', 'postgres', 'psql',
                               '-X', '-qAt', '-v', 'ON_ERROR_STOP=1', '-U', 'projeto',
                               '-d', 'projeto', '-c', SQL)
                amostra['postgres'] = json.loads(raw)
            except (OSError, subprocess.SubprocessError, ValueError) as exc:
                amostra['erro_postgres'] = str(exc)[:500]
            if not self.parar.is_set():
                try:
                    if not self.containers:
                        raise ValueError('Nenhum ID de container encontrado')
                    raw = executar('docker', 'stats', '--no-stream', '--format', '{{json .}}',
                                   *self.containers)
                    amostra['docker'] = [json.loads(linha) for linha in raw.splitlines() if linha.strip()]
                except (OSError, subprocess.SubprocessError, ValueError) as exc:
                    amostra['erro_docker'] = str(exc)[:500]
            amostra['fase_ao_final'] = self.fase
            amostra['duracao_coleta_s'] = round(time.monotonic() - inicio, 3)
            self.amostras.append(amostra)
            self.parar.wait(max(0, 2 - (time.monotonic() - inicio)))
