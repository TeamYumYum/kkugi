"""측정용 회원을 만든다. 사용법: python setup.py <base> <회원 수> <출력 json> [--train 초]

회원마다 dev 로그인, 온보딩, 식사 한 건을 저장해 측정 중의 저장이 첫 기록이 아니게 한다.
--train을 주면 이어서 그 시간 동안 여러 API를 섞어 호출한다(AOT 학습 실행용).
"""
import json
import random
import sys
import time
import urllib.error
import urllib.request
import uuid
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone

KST = timezone(timedelta(hours=9))


def call(base, method, path, body=None, token=None):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(base + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            raw = r.read()
            return r.status, (json.loads(raw) if raw else None)
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode(errors="replace")[:300]


def meal(food):
    now = datetime.now(KST).replace(microsecond=0).isoformat()
    return {"clientUuid": str(uuid.uuid4()), "clientRevision": 1, "eatenAt": now,
            "mealType": "LUNCH", "items": [{"foodId": food, "grams": 200}]}


def make_user(base, tag, i, food_ids):
    s, d = call(base, "POST", "/api/v1/auth/login/dev", {"email": f"aot-{tag}-{i}-{time.time_ns()}@synthetic.kkugi.test"})
    assert s == 200, (s, d)
    d = d["data"]
    s, o = call(base, "POST", "/api/v1/members/me/onboarding", {"nickname": f"a{i}", "healthGoal": "LOSE", "gender": "MALE",
        "birthDate": "1997-01-01", "heightCm": 173, "weightKg": 76, "activityLevel": "LIGHT"}, d["accessToken"])
    assert s < 300, (s, o)
    if food_ids:
        s, m = call(base, "POST", "/api/v1/meals", meal(random.choice(food_ids)), d["accessToken"])
        assert s in (200, 201), (s, m)
    return {"access": d["accessToken"], "refresh": d["refreshToken"]}


def foods(base, token):
    s, f = call(base, "GET", "/api/v1/foods?keyword=%EB%B0%A5&size=20", token=token)
    data = f["data"]
    items = data.get("content") or data.get("items") or data
    return [x.get("id") or x.get("foodId") for x in items if (x.get("id") or x.get("foodId"))]


def train(base, users, food_ids, seconds):
    """여러 경로를 섞어 호출한다. 첫 기록 경로도 거치도록 새 회원도 계속 만든다."""
    today = datetime.now(KST).date().isoformat()
    end = time.time() + seconds
    kws = ["김치", "밥", "닭", "라면", "우유"]
    n = [0]

    def one(k):
        u = random.choice(users)
        op = k % 8
        if op == 0:
            call(base, "POST", "/api/v1/meals", meal(random.choice(food_ids)), u["access"])
        elif op == 1:
            call(base, "GET", f"/api/v1/meals?date={today}", token=u["access"])
        elif op == 2:
            call(base, "GET", f"/api/v1/daily-summaries/{today}", token=u["access"])
        elif op == 3:
            call(base, "GET", "/api/v1/growth/me", token=u["access"])
        elif op == 4:
            call(base, "GET", "/api/v1/foods?keyword=" + urllib.request.quote(random.choice(kws)) + "&size=20", token=u["access"])
        elif op == 5:
            s, r = call(base, "POST", "/api/v1/auth/refresh", {"refreshToken": u["refresh"]})
            if s == 200:
                u["refresh"] = r["data"]["refreshToken"]
                u["access"] = r["data"]["accessToken"]
        elif op == 6:
            make_user(base, "t", k, food_ids)  # 첫 기록 뱃지 경로
        else:
            call(base, "POST", "/api/v1/meals", meal(random.choice(food_ids)), u["access"])
        n[0] += 1

    k = 0
    with ThreadPoolExecutor(8) as ex:
        while time.time() < end:
            list(ex.map(one, range(k, k + 16)))
            k += 16
    print(f"train requests {n[0]}")


def main():
    base, count, out = sys.argv[1], int(sys.argv[2]), sys.argv[3]
    first = make_user(base, "s", -1, None)
    food_ids = foods(base, first["access"])
    with ThreadPoolExecutor(8) as ex:
        users = list(ex.map(lambda i: make_user(base, "s", i, food_ids), range(count)))
    json.dump({"users": users, "foodIds": food_ids}, open(out, "w"))
    print(f"users {len(users)} foods {len(food_ids)}")
    if "--train" in sys.argv:
        train(base, users, food_ids, int(sys.argv[sys.argv.index("--train") + 1]))


if __name__ == "__main__":
    main()
