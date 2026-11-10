"""X1 측정용 가짜 계산 서버. /ai/plan/weekly-adjust에 DELAY초 뒤 ADJUSTED를 돌려준다(목표는 이전 값 − 10)."""

import json
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

DELAY = float(sys.argv[2]) if len(sys.argv) > 2 else 3.0


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        body = json.loads(self._read_body())
        time.sleep(DELAY)
        target = round(body["previousTargetKcal"] - 10, 1)
        est = body["estimate"]
        out = {
            "outcome": "ADJUSTED",
            "targetKcal": target,
            "estimate": est,
            "basis": {
                "avgIntakeKcal": None, "loggedDays": 0, "weighIns": 0, "weightKgPerWeek": None,
                "estimatedTdeeKcal": est["tdeeKcal"], "recommendedKcal": target,
                "holdReason": None, "goalCheckNeeded": False,
            },
        }
        data = json.dumps(out).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def _read_body(self):
        # Spring RestClient(JDK HttpClient)는 Content-Length 없이 chunked로 보낸다
        if self.headers.get("Content-Length"):
            return self.rfile.read(int(self.headers["Content-Length"]))
        data = b""
        while True:
            size = int(self.rfile.readline().strip(), 16)
            if size == 0:
                self.rfile.readline()
                return data
            data += self.rfile.read(size)
            self.rfile.readline()

    def log_message(self, *args):
        pass


ThreadingHTTPServer(("127.0.0.1", int(sys.argv[1])), Handler).serve_forever()
