"""가짜 AI. 사진 안의 표식 KK:<uuid>:<지연ms>;로 어느 사진인지와 지연을 안다. 호출마다 한 번 센다."""
import json, re, threading, time
from collections import Counter
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
C = Counter(); L = threading.Lock()
class H(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): pass
    def send(self, o):
        b = json.dumps(o).encode(); self.send_response(200)
        self.send_header("Content-Type", "application/json"); self.send_header("Content-Length", str(len(b)))
        self.end_headers(); self.wfile.write(b)
    def do_GET(self):
        with L: self.send(dict(C))
    def do_POST(self):
        if "chunked" in (self.headers.get("Transfer-Encoding") or "").lower():
            raw = b""
            while (n := int(self.rfile.readline().split(b";")[0], 16)):
                raw += self.rfile.read(n); self.rfile.readline()
            self.rfile.readline()
        else: raw = self.rfile.read(int(self.headers["Content-Length"]))
        m = re.search(rb"KK:([0-9a-f-]{36}):(\d+);", raw)
        with L: C[m[1].decode()] += 1
        time.sleep(int(m[2]) / 1000)
        try: self.send({"model": {"name": "fake", "version": "1", "stage": "Production"},
            "candidates": [{"rank": 1, "code": "01", "name": "쌀밥", "confidence": 0.9}]})
        except OSError: pass
class S(ThreadingHTTPServer): daemon_threads = True; request_queue_size = 256
S(("127.0.0.1", 18900), H).serve_forever()
