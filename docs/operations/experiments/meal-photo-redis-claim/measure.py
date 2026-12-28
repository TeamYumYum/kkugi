"""사용법: MODES=none,final measure.py main|expire|redis-stop|redis-hang|crash|cold-hang [회차]. 결과를 run/results.jsonl에 덧붙인다."""
import http.client, json, os, signal, subprocess, sys, time, uuid
from concurrent.futures import ThreadPoolExecutor
MODES = {"none": (18101, 18102), "db": (18111, 18112), "redis": (18121, 18122), "final": (18131, 18132)}
MODES = {m: MODES[m] for m in os.environ.get("MODES", "none,final").split(",")}
RUN = os.path.join(os.path.dirname(os.path.abspath(__file__)), "run")
def sql(q, db="mysql"):
    r = subprocess.run(["docker","exec","-e","MYSQL_PWD=pw","kkphoto-mysql","mysql","-uroot","-N","-B",db,"-e",q],capture_output=True,text=True)
    assert r.returncode == 0, r.stderr
    return r.stdout.strip()
def redis(*a): return subprocess.run(["redis-cli","-p","16379",*a],capture_output=True,text=True).stdout.strip()
def call(port, method, path, body, headers, timeout=30):
    t = time.perf_counter()
    try:
        c = http.client.HTTPConnection("127.0.0.1", port, timeout=timeout); c.request(method, path, body, headers)
        r = c.getresponse(); raw = r.read(); c.close(); st = r.status
        try: d = json.loads(raw).get("data")
        except ValueError: d = None
    except Exception as e: st, d = type(e).__name__, None
    return st, d, (time.perf_counter() - t) * 1000
def users(mode, n=20):
    out = []; tag = uuid.uuid4().hex[:8]; J = {"Content-Type": "application/json"}
    for i in range(n):
        s, d, _ = call(MODES[mode][0], "POST", "/api/v1/auth/login/dev", json.dumps({"email": f"p{i}-{tag}@synthetic.kkugi.test"}), J)
        assert s == 200, s
        h = {**J, "Authorization": "Bearer " + d["accessToken"]}
        s, _, _ = call(MODES[mode][0], "POST", "/api/v1/members/me/onboarding", json.dumps({"nickname": f"p{i}", "healthGoal": "LOSE", "gender": "MALE",
            "birthDate": "1997-01-01", "heightCm": 173, "weightKg": 76, "activityLevel": "LIGHT"}), h)
        assert s < 300, s
        out.append(d["accessToken"])
    return out
def photo(u, ms):
    def seg(b): return b"\xff\xfe" + (len(b) + 2).to_bytes(2, "big") + b
    return b"\xff\xd8" + seg(f"KK:{u}:{ms};".encode()) + seg(b"a" * 60000) * 5 + b"\xff\xd9"
def send(port, tok, u, ms):
    b = "kkb"; body = (f'--{b}\r\nContent-Disposition: form-data; name="image"; filename="a.jpg"\r\nContent-Type: image/jpeg\r\n\r\n'.encode() + photo(u, ms)
        + f'\r\n--{b}\r\nContent-Disposition: form-data; name="clientUuid"\r\n\r\n{u}\r\n--{b}--\r\n'.encode())
    s, d, t = call(port, "POST", "/api/v1/food-recognitions", body, {"Authorization": "Bearer " + tok, "Content-Type": f"multipart/form-data; boundary={b}"})
    return {"st": s, "id": d and d.get("recognitionId"), "result": d and d.get("status"), "ms": t}
def ai(us):
    c = http.client.HTTPConnection("127.0.0.1", 18900); c.request("GET", "/"); d = json.loads(c.getresponse().read()); return sum(d.get(u, 0) for u in us)
def pct(v, p): v = sorted(v); return round(v[min(len(v) - 1, int(len(v) * p))], 1)
def files(m): return sum(len(f) for _, _, f in os.walk(f"{RUN}/photos-{m}"))
def rows(m): return int(sql("select count(*) from meal_photo_recognition", f"kk_{m}"))
def stmts(m): return int(sql(f"select coalesce(sum(count_star),0) from performance_schema.events_statements_summary_by_digest where schema_name='kk_{m}' and (digest_text like '%meal_photo%' or digest_text like '%proto_photo%') and digest_text not like '%count%'"))
def pair(m, tok, gap, ms, ex, cross=True, between=None):
    u = str(uuid.uuid4()); a, b = MODES[m]
    f1 = ex.submit(send, a, tok, u, ms); time.sleep(gap)
    if between: between(u)
    f2 = ex.submit(send, b if cross else a, tok, u, ms)
    return u, f1.result(), f2.result()
def save(rec):
    print(json.dumps(rec, ensure_ascii=False)); open(f"{RUN}/results.jsonl", "a").write(json.dumps(rec, ensure_ascii=False) + "\n")
def batch(m, name, n, gap, toks, ms=1000, single=False, conc=10, cross=True):
    f0, r0, q0 = files(m), rows(m), stmts(m)
    with ThreadPoolExecutor(conc) as o, ThreadPoolExecutor(conc * 2) as ex:
        if single:
            us = [str(uuid.uuid4()) for _ in range(n)]
            rs = [(u, r, None) for u, r in zip(us, o.map(lambda x: send(MODES[m][x[0] % 2], toks[x[0] % len(toks)], x[1], ms), enumerate(us)))]
        else: rs = list(o.map(lambda i: pair(m, toks[i % len(toks)], gap, ms, ex, cross), range(n)))
    reqs = [x for r in rs for x in r[1:] if x]; dr = rows(m) - r0
    st = {}
    for x in reqs: st[str(x["st"])] = st.get(str(x["st"]), 0) + 1
    rec = {"scn": name, "mode": m, "photos": n, "ai_calls": ai([r[0] for r in rs]), "rows": dr, "orphans": files(m) - f0 - dr, "status": st,
        "p50": pct([x["ms"] for x in reqs], .5), "p95": pct([x["ms"] for x in reqs], .95), "max": pct([x["ms"] for x in reqs], 1),
        "stmt_per_photo": round((stmts(m) - q0) / n, 1)}
    if not single:
        rec["same_id"] = sum(r[1]["id"] == r[2]["id"] and r[1]["id"] is not None for r in rs)
        rec["second_p95"] = pct([r[2]["ms"] for r in rs], .95)
    save(rec)
def main():
    what = sys.argv[1]; rep = int(sys.argv[2]) if len(sys.argv) > 2 else 1
    order = list(MODES); order = order[rep - 1:] + order[:rep - 1]
    if what == "main":
        for m in order:
            t = users(m); batch(m, "warmup", 20, 0, t, ms=50)
            batch(m, f"동시(간격 0) r{rep}", 60, 0, t); batch(m, f"재전송(0.5초 뒤) r{rep}", 60, .5, t)
            batch(m, f"같은 서버 동시 r{rep}", 30, 0, t, cross=False); batch(m, f"중복 없음 r{rep}", 200, 0, t, ms=100, single=True)
    elif what == "expire":
        for m in [x for x in order if x != "none"]:
            t = users(m, 1)[0]; f0, r0 = files(m), rows(m)
            def kill(u):
                if m == "db": sql(f"update proto_photo_claim set expires_at=now(6)-interval 1 second where client_uuid='{u}'", "kk_db")
                else: redis("del", f"meal:photo-recognition:claim:{u}")
            with ThreadPoolExecutor(20) as ex: rs = [pair(m, t, .5, 1500, ex, between=kill) for _ in range(5)]
            dr = rows(m) - r0
            save({"scn": "처리 중 만료", "mode": m, "photos": 5, "ai_calls": ai([r[0] for r in rs]), "rows": dr, "orphans": files(m) - f0 - dr,
                "same_id": sum(r[1]["id"] == r[2]["id"] for r in rs), "status": [[r[1]["st"], r[2]["st"]] for r in rs]})
    elif what.startswith("redis-"):
        toks = {m: users(m, 10) for m in order}
        pid = int(redis("info", "server").split("process_id:")[1].split()[0])
        os.kill(pid, signal.SIGSTOP) if what == "redis-hang" else redis("shutdown", "nosave")
        try:
            for m in order: batch(m, what, 20, .2, toks[m])
        finally:
            if what == "redis-hang": os.kill(pid, signal.SIGCONT)
            else: subprocess.run(["redis-server", "--port", "16379", "--save", "", "--daemonize", "yes"], stdout=subprocess.DEVNULL)
    elif what == "crash":
        for m in order:
            t = users(m, 10); pid = int(open(f"{RUN}/{m}-1.pid").read()); us = [str(uuid.uuid4()) for _ in t]; f0, r0 = files(m), rows(m)
            with ThreadPoolExecutor(20) as ex:
                first = [ex.submit(send, MODES[m][0], tok, u, 3000) for tok, u in zip(t, us)]
                time.sleep(1.5); os.kill(pid, signal.SIGKILL); time.sleep(.2)
                second = [ex.submit(send, MODES[m][1], tok, u, 3000).result for tok, u in zip(t, us)]; second = [r() for r in second]
            ms = [r["ms"] for r in second]
            save({"scn": "처리 중 서버 강제 종료", "mode": m, "photos": 10, "ai_calls": ai(us), "rows": rows(m) - r0, "orphans": files(m) - f0 - (rows(m) - r0), "first": sorted({str(f.result()["st"]) for f in first}),
                "second": sorted({str(r["st"]) for r in second}), "second_min": round(min(ms)), "second_max": round(max(ms))})
    elif what == "cold-hang":  # Redis가 멈춘 채 서버가 뜬다. JAR 환경 변수로 final의 jar를 받는다
        t = users("final", 10); pid = int(redis("info", "server").split("process_id:")[1].split()[0])
        for s in (1, 2): os.kill(int(open(f"{RUN}/final-{s}.pid").read()), signal.SIGKILL)
        os.kill(pid, signal.SIGSTOP)
        try:
            subprocess.run(["bash", "boot.sh", "final=" + os.environ["JAR"]], env={**os.environ, "KEEP": "1"}, check=True, stdout=subprocess.DEVNULL)
            batch("final", "redis-cold-hang 첫 요청", 20, .2, t); batch("final", "redis-cold-hang 다음 요청", 20, .2, t)
        finally: os.kill(pid, signal.SIGCONT)
        time.sleep(3); batch("final", "Redis 회복 뒤", 20, .2, t)
if __name__ == "__main__": main()
