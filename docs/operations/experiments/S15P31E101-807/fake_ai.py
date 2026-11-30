"""S15P31E101-807 실험용 가짜 AI 서버. 표준 라이브러리만 쓴다.

계약: POST /ai/routine/recommendation (ai/app/schemas/routine_recommendation.py)
  요청의 후보에서 빼고 싶은 부위가 아닌 운동 세 개를 골라 루틴 하나를 돌려준다. 기록 방식에 맞춰 횟수나 시간을 채운다.

동작은 관리 엔드포인트로 바꾼다.
  POST /admin/config  {"delay": 초, "fail_rate": 0-1, "hang": true|false, "stop_load": true|false}
  GET  /admin/stats   받은 추천 요청 수, 결과별 수, 지금 처리 중인 요청(보낸 쪽 IP, 시작 시각)
  GET  /admin/control k6가 AI 추천 반복을 더 시작할지 묻는다(stop_load)
  GET  /ai/health
멈춤(hang)은 연결을 받고 응답하지 않는다. 멈춤을 풀어도 이미 멈춘 요청은 응답하지 않고 연결을 붙든다(10분 뒤 닫는다).
요청마다 한 줄을 LOG 파일(JSON Lines)에 남긴다. 설문과 프로필은 남기지 않는다.
"""
import json
import os
import random
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

LOCK = threading.Lock()
CONFIG = {
    "delay": float(os.environ.get("DELAY", "8")),
    "fail_rate": float(os.environ.get("FAIL_RATE", "0")),
    "hang": os.environ.get("HANG", "false") == "true",
    "stop_load": False,
}
STATS = {"requests": 0, "ok": 0, "fail": 0, "hang": 0, "bad_request": 0}
INFLIGHT = {}  # 요청 번호 -> {ip, start_ms}
LOG = os.environ.get("LOG", "/out/ai-requests.jsonl")
SEQ = [0]


def now_ms():
    return int(time.time() * 1000)


def log(entry):
    with LOCK:
        with open(LOG, "a", encoding="utf-8") as f:
            f.write(json.dumps(entry) + "\n")


def build(body):
    survey = body["survey"]
    excluded = set(survey.get("excluded_body_parts") or [])
    usable = [c for c in body["candidates"] if c["body_part"] not in excluded]
    picked = usable[:3]
    if not picked:
        raise ValueError("no usable candidates")
    exercises = []
    for c in picked:
        e = {"exercise_id": c["exercise_id"], "sets": 3, "rest_seconds": 60}
        if c["record_type"] == "DURATION":
            e["duration_seconds"] = 60
        else:
            e["reps"] = 10
        exercises.append(e)
    return {
        "routines": [{"name": "실험 루틴", "times_per_week": survey["times_per_week"], "exercises": exercises}],
        "comment": "실험용 가짜 추천이다.",
        "needs_medical_notice": False,
        "model": "fake-807",
    }


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *args):
        pass

    def send_json(self, code, obj):
        raw = json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def read_body(self):
        # backend의 JDK HttpClient는 본문 길이를 모르면 chunked로 보낸다
        if "chunked" in (self.headers.get("Transfer-Encoding") or "").lower():
            raw = b""
            while True:
                size = int(self.rfile.readline().split(b";")[0].strip(), 16)
                if size == 0:
                    self.rfile.readline()
                    break
                raw += self.rfile.read(size)
                self.rfile.readline()
        else:
            raw = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        return json.loads(raw or b"{}")

    def do_GET(self):
        if self.path == "/ai/health":
            return self.send_json(200, {"status": "ok"})
        if self.path == "/admin/stats":
            with LOCK:
                return self.send_json(200, {"config": CONFIG, "stats": STATS, "now_ms": now_ms(),
                                            "inflight": list(INFLIGHT.values())})
        if self.path == "/admin/control":
            return self.send_json(200, {"stop": CONFIG["stop_load"]})
        self.send_json(404, {})

    def do_POST(self):
        if self.path == "/admin/config":
            body = self.read_body()
            with LOCK:
                for k in ("delay", "fail_rate", "hang", "stop_load"):
                    if k in body:
                        CONFIG[k] = body[k]
                cfg = dict(CONFIG)
            log({"t": now_ms(), "kind": "config", "config": cfg})
            return self.send_json(200, cfg)
        if self.path != "/ai/routine/recommendation":
            return self.send_json(404, {})
        body = self.read_body()
        ip = self.client_address[0]
        start = now_ms()
        with LOCK:
            STATS["requests"] += 1
            SEQ[0] += 1
            seq = SEQ[0]
            INFLIGHT[seq] = {"seq": seq, "ip": ip, "start_ms": start}
            cfg = dict(CONFIG)
        outcome = "ok"
        try:
            if cfg["hang"]:
                outcome = "hang"
                with LOCK:
                    STATS["hang"] += 1
                log({"t": start, "kind": "request", "seq": seq, "ip": ip, "outcome": "hang"})
                time.sleep(600)
                self.close_connection = True
                return
            time.sleep(cfg["delay"])
            if random.random() < cfg["fail_rate"]:
                outcome = "fail"
                self.send_json(500, {"detail": "fake failure"})
            else:
                try:
                    resp = build(body)
                except (KeyError, ValueError):
                    outcome = "bad_request"
                    return self.send_json(422, {"detail": "bad request"})
                self.send_json(200, resp)
        except (BrokenPipeError, ConnectionResetError):
            outcome = outcome + "_client_gone"
        finally:
            with LOCK:
                INFLIGHT.pop(seq, None)
                key = outcome.split("_client_gone")[0]
                if key != "hang":
                    STATS[key] = STATS.get(key, 0) + 1
            if outcome != "hang":
                log({"t": start, "end": now_ms(), "kind": "request", "seq": seq, "ip": ip, "outcome": outcome})


if __name__ == "__main__":
    ThreadingHTTPServer.daemon_threads = True
    ThreadingHTTPServer(("0.0.0.0", 8000), Handler).serve_forever()
