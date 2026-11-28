"""측정용 회원을 만든다(806 setup.py 방식). 사용법: python setup.py <base> <출력 json>

세 묶음을 만든다. 묶음은 이메일 앞부분(kk807-<묶음>-<번호>)으로 DB에서도 가려낸다.
  meal: 식사 부하용. 회원마다 식사를 한 건 저장해 측정 중의 저장이 첫 기록 경로를 타지 않게 한다
  new : 새 경로(작업 등록) 추천용
  old : 기존 경로(동기 추천) 추천용
모든 회원은 온보딩을 마쳤고 이번 주 추천을 한 번도 받지 않았다. 출력 파일에는 측정용 토큰이 들어 있으므로 커밋하지 않는다.
"""
import json
import sys
import time
import urllib.error
import urllib.request
import uuid
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone

KST = timezone(timedelta(hours=9))
GROUPS = {"meal": 60, "new": 40, "old": 30}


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


def make_user(base, group, i, food_ids, run_tag):
    email = f"kk807-{group}-{i}-{run_tag}@synthetic.kkugi.test"
    s, d = call(base, "POST", "/api/v1/auth/login/dev", {"email": email})
    assert s == 200, (s, d)
    d = d["data"]
    s, o = call(base, "POST", "/api/v1/members/me/onboarding", {"nickname": f"k{i}", "healthGoal": "LOSE", "gender": "MALE",
        "birthDate": "1997-01-01", "heightCm": 173, "weightKg": 76, "activityLevel": "LIGHT"}, d["accessToken"])
    assert s < 300, (s, o)
    if group == "meal":
        # 호스트와 Docker VM의 시계 차이로 미래 시각이 되지 않게 1분 앞당긴다
        now = (datetime.now(KST) - timedelta(minutes=1)).replace(microsecond=0).isoformat()
        s, m = call(base, "POST", "/api/v1/meals", {"clientUuid": str(uuid.uuid4()), "clientRevision": 1, "eatenAt": now,
            "mealType": "LUNCH", "items": [{"foodId": food_ids[i % len(food_ids)], "grams": 200}]}, d["accessToken"])
        assert s in (200, 201), (s, m)
    return {"memberIndex": i, "access": d["accessToken"]}


def main():
    base, out = sys.argv[1], sys.argv[2]
    run_tag = str(time.time_ns())[-8:]
    s, d = call(base, "POST", "/api/v1/auth/login/dev", {"email": f"kk807-seed-{run_tag}@synthetic.kkugi.test"})
    token = d["data"]["accessToken"]
    call(base, "POST", "/api/v1/members/me/onboarding", {"nickname": "seed", "healthGoal": "LOSE", "gender": "MALE",
        "birthDate": "1997-01-01", "heightCm": 173, "weightKg": 76, "activityLevel": "LIGHT"}, token)
    s, f = call(base, "GET", "/api/v1/foods?keyword=%EB%B0%A5&size=20", token=token)
    items = f["data"].get("content") or f["data"].get("items") or f["data"]
    food_ids = [x.get("id") or x.get("foodId") for x in items if (x.get("id") or x.get("foodId"))]
    assert food_ids, f
    result = {"foodIds": food_ids, "runTag": run_tag}
    with ThreadPoolExecutor(8) as ex:
        for group, count in GROUPS.items():
            result[group] = list(ex.map(lambda i, g=group: make_user(base, g, i, food_ids, run_tag), range(count)))
    json.dump(result, open(out, "w"))
    print("users " + " ".join(f"{g}={len(result[g])}" for g in GROUPS) + f" foods={len(food_ids)}")


if __name__ == "__main__":
    main()
