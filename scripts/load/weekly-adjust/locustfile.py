"""X1 측정: 배치가 도는 동안 회원이 계획 행을 잠그는 요청(다시 계산 안 함)을 보낸다.

recalc-choice {recalculate:false}는 열린 계획을 잠그고 재계산 대기만 끈다. 계획 버전을 바꾸지 않으므로
배치 결과를 흔들지 않고 잠금 대기만 잰다. 요청마다 (시작 시각, 응답 ms, 상태)를 requests.csv에 남긴다.
"""

import base64
import csv
import hashlib
import hmac
import json
import os
import random
import time

from locust import HttpUser, between, events, task

SECRET = os.environ["AUTH_JWT_SECRET"].encode()
MEMBERS = [int(x) for x in os.environ["X1_MEMBERS"].split(",")]
OUT = os.environ.get("X1_OUT", "requests.csv")


def _b64(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def token(member_id: int) -> str:
    now = int(time.time())
    header = _b64(json.dumps({"alg": "HS256", "typ": "JWT"}).encode())
    claims = _b64(json.dumps({
        "sub": str(member_id), "role": "USER", "typ": "access",
        "jti": f"x1-{member_id}-{now}", "iat": now, "exp": now + 3600,
    }).encode())
    sig = _b64(hmac.new(SECRET, f"{header}.{claims}".encode(), hashlib.sha256).digest())
    return f"{header}.{claims}.{sig}"


TOKENS = {m: token(m) for m in MEMBERS}
_file = open(OUT, "w", newline="")
_writer = csv.writer(_file)
_writer.writerow(["start", "ms", "status"])


@events.request.add_listener
def _record(request_type, name, response_time, response_length, response, exception, start_time, **kw):
    _writer.writerow([f"{start_time:.3f}", f"{response_time:.1f}", getattr(response, "status_code", 0)])


@events.quitting.add_listener
def _close(environment, **kw):
    _file.close()


class Member(HttpUser):
    wait_time = between(0.1, 0.3)

    @task
    def keep_plan(self):
        m = random.choice(MEMBERS)
        self.client.post(
            "/api/v1/coaching-plan/me/recalc-choice",
            json={"recalculate": False},
            headers={"Authorization": f"Bearer {TOKENS[m]}"},
            name="recalc-choice(false)",
        )
