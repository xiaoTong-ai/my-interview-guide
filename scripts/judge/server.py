"""Dedicated local judge. Never source the platform .env. Python 3 stdlib only.
Each compile/run pair owns a fresh, unprivileged, networkless Docker container.
"""
import http.server
import json
import logging
import os
import secrets
import subprocess
import threading
import time
import uuid

TOKEN = os.environ.get('JUDGE_TOKEN', '')
IMAGE = os.environ.get('JUDGE_IMAGE', 'eclipse-temurin@sha256:52caa0722fa695e3a66e032aaae9d3aac46662fdb8b63dfa81456050226eed75')
JOBS = {}
LOCK = threading.RLock()
SLOT = threading.BoundedSemaphore(1)
LIMIT = 32768


def command(args, data=None, seconds=10):
    process = subprocess.Popen(['docker', *args], stdin=subprocess.PIPE,
                               stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    buffers = [bytearray(), bytearray()]
    overflow = threading.Event()

    def drain(stream, target):
        while chunk := stream.read(4096):
            if len(target) + len(chunk) > LIMIT:
                overflow.set()
                process.kill()
                break
            target.extend(chunk)
    readers = [threading.Thread(target=drain, args=(stream, buffers[i]), daemon=True)
               for i, stream in enumerate([process.stdout, process.stderr])]
    for reader in readers:
        reader.start()
    timed_out = False
    try:
        def write_input():
            try:
                if data:
                    process.stdin.write(data)
                process.stdin.close()
            except (BrokenPipeError, OSError):
                pass  # The sandbox may exit before consuming all input.
        threading.Thread(target=write_input, daemon=True).start()
        process.wait(timeout=seconds)
    except subprocess.TimeoutExpired:
        timed_out = True
        process.kill()
        process.wait()
    except BrokenPipeError:
        process.wait(timeout=seconds)
    finally:
        for reader in readers:
            reader.join(timeout=2)
        process.stdout.close()
        process.stderr.close()
    return dict(code=process.returncode, out=buffers[0].decode('utf-8', 'replace'),
                err=buffers[1].decode('utf-8', 'replace'), timeout=timed_out,
                overflow=overflow.is_set())


def remove(job):
    with LOCK:
        container = JOBS.pop(job, (None, 0))[0]
    if container:
        command(['rm', '-f', container])


def compile_code(code):
    with LOCK:
        if len(JOBS) >= 2:
            return dict(status='SYSTEM_ERROR', diagnostic='判题服务容量已满')
    job = uuid.uuid4().hex
    container = 'interview-judge-' + job
    result = command(['run', '--rm', '-d', '--name', container, '--network', 'none', '--read-only',
                      '--tmpfs', '/work:rw,exec,nosuid,size=64m,mode=1777',
                      '--user', '65534:65534', '--cap-drop', 'ALL',
                      '--security-opt', 'no-new-privileges', '--pids-limit', '64',
                      '--memory', '384m', '--memory-swap', '384m', '--cpus', '1',
                      '--ulimit', 'nofile=64:64', '--ulimit', 'fsize=16777216:16777216',
                      '--env', 'HOME=/work', '--workdir', '/work', IMAGE,
                      'sh', '-c', 'exec sleep 70'])
    if result['code'] != 0:
        command(['rm', '-f', container])
        return dict(status='SYSTEM_ERROR', diagnostic='判题容器启动失败')
    with LOCK:
        JOBS[job] = (container, time.monotonic() + 60)
    result = command(['exec', '-i', container, 'sh', '-c',
                      'cat > Main.java && exec javac -J-Xmx192m -J-Djava.io.tmpdir=/work -J-XX:ActiveProcessorCount=1 -proc:none -encoding UTF-8 Main.java'],
                     code.encode(), 15)
    if result['code'] != 0 or result['timeout'] or result['overflow']:
        remove(job)
        return dict(status='COMPILE_ERROR' if not result['timeout'] else 'TIME_LIMIT',
                    diagnostic=result['err'][:4000] or '编译超过资源限制')
    return dict(id=job, status='READY', diagnostic='')


def run(job, value):
    with LOCK:
        entry = JOBS.get(job)
    if not entry:
        return dict(status='SYSTEM_ERROR', output='', diagnostic='判题任务已过期')
    try:
        result = command(['exec', '-i', entry[0], 'java', '-Xmx192m', '-Xss256k',
                          '-XX:ActiveProcessorCount=1', '-XX:+UseSerialGC',
                          '-XX:ReservedCodeCacheSize=32m', '-Djava.io.tmpdir=/work', 'Main'], value.encode(), 3)
        inspect = command(['inspect', '--format', '{{.State.OOMKilled}}', entry[0]])
        status = ('OUTPUT_LIMIT' if result['overflow'] else 'TIME_LIMIT' if result['timeout']
                  else 'MEMORY_LIMIT' if inspect['out'].strip() == 'true' or result['code'] == 137 or 'OutOfMemoryError' in result['err']
                  else 'RUNTIME_ERROR' if result['code'] != 0 else 'OK')
        return dict(status=status, output=result['out'], diagnostic=result['err'][:4000])
    finally:
        remove(job)


class Handler(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path != '/health':
            self.send_error(404)
            return
        data = b'{"status":"ok"}'
        self.send_response(200)
        self.send_header('Content-Length', str(len(data)))
        self.send_header('Content-Type', 'application/json')
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *_):
        pass

    def do_POST(self):
        if not secrets.compare_digest(self.headers.get('X-Judge-Token', ''), TOKEN):
            self.send_error(403)
            return
        if not SLOT.acquire(blocking=False):
            self.send_error(503)
            return
        try:
            size = int(self.headers.get('Content-Length', '0'))
            if size <= 0 or size > 150000:
                raise ValueError('Invalid body size')
            body = json.loads(self.rfile.read(size))
            if self.path == '/compile' and isinstance(body.get('code'), str) and len(body['code']) <= 32000:
                result = compile_code(body['code'])
            elif self.path == '/run' and isinstance(body.get('input'), str) and len(body['input']) <= 8192:
                result = run(str(body.get('id')), body['input'])
            elif self.path == '/close':
                remove(str(body.get('id')))
                result = dict(status='CLOSED')
            else:
                raise ValueError('Invalid request')
            raw = json.dumps(result).encode()
            self.send_response(200)
            self.send_header('Content-Type', 'application/json')
            self.send_header('Content-Length', str(len(raw)))
            self.end_headers()
            self.wfile.write(raw)
        except (ValueError, KeyError, TypeError):
            self.send_error(400)
        except Exception:
            logging.exception('Judge request failed')
            self.send_error(503)
        finally:
            SLOT.release()


def sweep():
    while True:
        time.sleep(5)
        with LOCK:
            expired = [key for key, (_, deadline) in JOBS.items() if deadline < time.monotonic()]
        for key in expired:
            remove(key)


if __name__ == '__main__':
    if len(TOKEN) < 32:
        raise SystemExit('Set a dedicated JUDGE_TOKEN of at least 32 characters; do not load the platform .env')
    threading.Thread(target=sweep, daemon=True).start()
    http.server.ThreadingHTTPServer(('127.0.0.1', 8091), Handler).serve_forever()
