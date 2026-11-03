"""d5_capture 테스트. 합성 사진과 합성 동의·세션 기록으로 돈다(플랜 S15P31E101-436 3장 T1~T9, T12, T18)."""

from __future__ import annotations

import copy
import hashlib
import json
import random
from datetime import date, datetime
from pathlib import Path

import d5_capture as D
import pytest
from guard import blocklist
from guard import rules as rules_mod
from guard.exit_codes import INPUT_REJECTED, GuardError
from guard.fingerprint import pillow_version
from PIL import Image

RULES = copy.deepcopy(rules_mod.load(rules_mod.DEFAULT_RULES))
RULES["fingerprint"]["pillow_pin"] = pillow_version()  # 지문 식은 같고, 핀 검사만 실행 환경에 맞춘다(핀 거부는 따로 본다)
NOW = datetime(2026, 11, 4, 9, 0, 0)  # noqa: DTZ001 선언 시각은 EXIF와 같은 현지 시각이다


def h(seed: str) -> str:
    return hashlib.sha256(seed.encode()).hexdigest()


def dh(seed: str) -> str:
    return f"{random.Random(seed).getrandbits(64):016x}"


def make_jpeg(path: Path, seed: str, shot: str | None = None, orientation: int | None = None, gps: bool = False,
              size=(64, 48), quality: int = 90) -> Path:
    rnd = random.Random(seed)  # 9×8 무작위 칸을 키운 그림이라 재압축해도 dHash가 거의 같다
    im = Image.frombytes("RGB", (9, 8), bytes(rnd.randrange(256) for _ in range(9 * 8 * 3))).resize(size, Image.NEAREST)
    exif = Image.Exif()
    if orientation:
        exif[274] = orientation
    if shot:
        exif.get_ifd(D.EXIF_IFD)[D.EXIF_DATETIME_ORIGINAL] = shot
        exif[0x0110] = "합성폰"
    if gps:
        g = exif.get_ifd(0x8825)
        g[1], g[2] = "N", (37.0, 30.0, 0.0)
    im.save(path, "JPEG", quality=quality, exif=exif.tobytes())
    return path


@pytest.fixture
def env(tmp_path):
    text = tmp_path / "consent_text_v1.md"
    text.write_text("D5 촬영 동의 문구 v1(합성)", encoding="utf-8")
    sha = hashlib.sha256(text.read_bytes()).hexdigest()
    consent = tmp_path / "d5_consent.jsonl"
    rows = [{"consent_id": f"C{n}", "photographer_id": f"P0{n}", "text_version": "v1", "text_sha256": sha,
             "agreed_date": "2026-11-03", "scope": "프로젝트 학습·평가, GPU 서버 보관, 외부 비공개", "withdrawn_date": None}
            for n in (1, 2, 3)]
    rows[2]["withdrawn_date"] = "2026-11-03"
    consent.write_bytes(D.jsonl_bytes(rows))
    return {"root": tmp_path, "text": text, "consent": consent, "sessions": tmp_path / "d5_sessions.jsonl",
            "out": tmp_path / "d5", "photos_dir": tmp_path / "phone"}


def session(sid="S1", role="train", name="사과", who="P01", cid="C1", place="home", day="2026-11-05", **kw) -> dict:
    s = {"session_id": sid, "role": role, "target_name": name if role == "train" else None, "menu_names": [],
         "photographer_id": who, "consent_id": cid, "place_kind": place, "captured_date": day, "meal": None,
         "place_permission_ref": None}
    s.update(kw)
    return s


def declare(env, **kw) -> dict:
    return D.declare(env["sessions"], env["consent"], env["text"], session(**kw), NOW)


def ingest(env, sid, files, today=date(2026, 11, 5)):
    return D.ingest(env["sessions"], env["consent"], env["text"], sid, files, env["out"], RULES, today)


def shots(env, prefix, n, day="2026:11:05 12:00:00", **kw) -> list[Path]:
    env["photos_dir"].mkdir(exist_ok=True)
    return [make_jpeg(env["photos_dir"] / f"{prefix}{k}.jpg", f"{prefix}{k}", shot=day, **kw) for k in range(n)]


def reject(fn, *a, **kw) -> GuardError:
    with pytest.raises(GuardError) as e:
        fn(*a, **kw)
    assert e.value.code == INPUT_REJECTED
    return e.value


def review_all(rows, reviewer="P02", **flags) -> list[dict]:
    return [{"stem": r["stem"], "reviewer": reviewer, "name_ok": True, "privacy_flag": False} | flags.get(r["stem"], {}) for r in rows]


def build(env, reviews):
    return D.build(D.load_sessions(env["sessions"]), D.load_consents(env["consent"], env["text"]),
                   D.read_jsonl(env["out"] / "photos.jsonl"), reviews, RULES)


# T1 동의 없는 촬영자: 동의 행 없음, 철회, 문구 SHA 불일치 → 코드 2, 출력 없음
def test_t1_consent_required(env):
    reject(declare, env, who="P09", cid="C9")
    reject(declare, env, who="P03", cid="C3")
    reject(declare, env, who="P02", cid="C1")  # 다른 촬영자의 동의
    assert not env["sessions"].exists()
    other = env["root"] / "other_text.md"
    other.write_text("바뀐 문구", encoding="utf-8")
    reject(D.declare, env["sessions"], env["consent"], other, session(), NOW)
    assert not env["sessions"].exists()

    declare(env)
    rows = [json.loads(line) for line in env["consent"].read_text(encoding="utf-8").splitlines()]
    rows[0]["withdrawn_date"] = "2026-11-05"
    env["consent"].write_bytes(D.jsonl_bytes(rows))
    reject(ingest, env, "S1", shots(env, "a", 1))  # 선언 뒤 철회되면 사진도 받지 않는다
    assert not (env["out"] / "photos.jsonl").exists()


# T1(리뷰 F3) 수집 뒤 철회 → build가 그 사진을 consent_withdrawn으로 뺀다. ingest도 문구 SHA 불일치를 거부한다
def test_t1_withdrawal_after_ingest_and_ingest_text_sha(env):
    declare(env)
    declare(env, sid="S2", who="P02", cid="C2", name="바나나")
    other = env["root"] / "other_text.md"
    other.write_text("바뀐 문구", encoding="utf-8")
    reject(D.ingest, env["sessions"], env["consent"], other, "S1", shots(env, "z", 1), env["out"], RULES, date(2026, 11, 5))
    assert not (env["out"] / "photos.jsonl").exists()

    rows = ingest(env, "S1", shots(env, "a", 2)) + ingest(env, "S2", shots(env, "b", 2))
    consents = [json.loads(line) for line in env["consent"].read_text(encoding="utf-8").splitlines()]
    consents[0]["withdrawn_date"] = "2026-11-06"
    env["consent"].write_bytes(D.jsonl_bytes(consents))
    r = build(env, review_all(rows[:2], reviewer="P02") + review_all(rows[2:], reviewer="P01"))
    assert {e["stem"]: e["reason"] for e in r["excluded"]} == {"d5_S1_001": "consent_withdrawn", "d5_S1_002": "consent_withdrawn"}
    assert [m["stem"] for b in r["manifest"]["bundles"] for m in b["members"]] == ["d5_S2_001", "d5_S2_002"]


# T2 사전 선언: 미선언 세션의 사진, 선언 뒤 구획·대상 변경, 선언 전 촬영 → 거부, 기존 행 유지
def test_t2_declared_before_shooting(env):
    reject(ingest, env, "S1", shots(env, "a", 1))
    declare(env, day="2026-11-04")
    before = env["sessions"].read_bytes()
    reject(declare, env, role="dev")
    reject(declare, env, name="바나나")
    reject(declare, env, sid="S2", day="2026-11-03")  # 촬영일이 선언일보다 이르다
    assert env["sessions"].read_bytes() == before

    early = shots(env, "e", 2, day="2026:11:04 08:59:00")  # 선언 시각(09:00) 전
    reject(ingest, env, "S1", early)
    other_day = shots(env, "o", 1, day="2026:11:06 12:00:00")
    reject(ingest, env, "S1", other_day)
    assert not (env["out"] / "photos.jsonl").exists() and not list((env["out"] / "images").glob("*"))

    rows = ingest(env, "S1", shots(env, "a", 2, day="2026:11:04 12:00:00"))
    assert [r["stem"] for r in rows] == ["d5_S1_001", "d5_S1_002"] and all(r["exif_time_checked"] for r in rows)
    reject(ingest, env, "S1", [env["photos_dir"] / "a0.jpg"])  # 같은 사진 두 번


# T3 최종 test 구획 거부, 식당 촬영은 허락 기록 필요
def test_t3_final_test_and_place_permission(env):
    reject(declare, env, role="final_test")
    reject(declare, env, place="cafeteria")
    reject(declare, env, name="김치볶음")  # 1군 목록 밖
    row = declare(env, place="cafeteria", place_permission_ref="운영 측 허락 원문 위치(합성)")
    assert row["declared_at"] == "2026-11-04T09:00:00"


# T4 구획 분리(427 T36): 같은 세션이 train·final_test에 함께 있는 입력은 거부, dev가 train과 근접하면 dev 세션 제외
def test_t4_role_isolation(env):
    env["sessions"].write_bytes(D.jsonl_bytes([session() | {"declared_at": "2026-11-04T09:00:00"},
                                               session(role="final_test") | {"declared_at": "2026-11-04T09:00:00"}]))
    reject(D.load_sessions, env["sessions"])
    env["sessions"].write_bytes(D.jsonl_bytes([session() | {"declared_at": "2026-11-04T09:00:00"}] * 2))
    reject(D.load_sessions, env["sessions"])

    env["sessions"].unlink()
    declare(env)
    declare(env, sid="D1", role="dev", menu_names=["사과", "쌀밥"])
    declare(env, sid="D2", role="dev")
    train = ingest(env, "S1", shots(env, "a", 3))
    env["photos_dir"].mkdir(exist_ok=True)
    resaved = make_jpeg(env["photos_dir"] / "dup.jpg", "a0", shot="2026:11:05 12:00:00", quality=70)  # a0의 재압축본
    dev1 = ingest(env, "D1", [resaved, *shots(env, "d", 1)])
    dev2 = ingest(env, "D2", shots(env, "x", 1))
    r = build(env, review_all(train + dev1 + dev2))
    assert r["dev_dropped_sessions"] == ["D1"]
    assert [s["session_id"] for s in r["dev_manifest"]["sessions"]] == ["D2"]
    assert {e["stem"] for e in r["excluded"] if e["reason"] == "dev_near_train"} == {x["stem"] for x in dev1}
    assert {f["stem"] for f in r["trainable_fingerprints"]["fingerprints"]} == {x["stem"] for x in train + dev1 + dev2}
    assert all(m["stem"].startswith("d5_S1_") for b in r["manifest"]["bundles"] for m in b["members"])

    # 리뷰 F1: 검수 전이라 후보에서 빠진 train 사진과 근접한 dev도 뺀다
    reviews = review_all(train[1:] + dev1 + dev2)  # train a0(d5_S1_001)은 검수 전
    r = build(env, reviews)
    assert {e["stem"]: e["reason"] for e in r["excluded"]}["d5_S1_001"] == "unreviewed"
    assert r["dev_dropped_sessions"] == ["D1"]


# T5 메타데이터 제거: GPS·방향 6이 있는 합성 JPEG → EXIF·XMP 없음, 픽셀은 exif_transpose 결과, 촬영일만 남음
def test_t5_metadata_stripped(env):
    from PIL import ImageOps

    declare(env)
    env["photos_dir"].mkdir()
    src = make_jpeg(env["photos_dir"] / "g.jpg", "g", shot="2026:11:05 12:00:00", orientation=6, gps=True)
    assert b"Exif" in src.read_bytes()
    (row,) = ingest(env, "S1", [src])
    out = env["out"] / row["path"]
    data = out.read_bytes()
    assert b"Exif" not in data and b"http://ns.adobe.com/xap" not in data
    with Image.open(out) as im, Image.open(src) as orig:
        assert len(im.getexif()) == 0 and "exif" not in im.info and "xmp" not in im.info
        assert im.size == (48, 64) and (row["width"], row["height"]) == (48, 64)
        up = ImageOps.exif_transpose(orig).convert("RGB")
        clean, _ = D.clean_copy(src)
        assert clean.tobytes() == up.tobytes()
    assert row["captured_date"] == "2026-11-05" and "exif" not in json.dumps(row).lower().replace("exif_time_checked", "")


def test_t5_pillow_pin_rejected(env):
    declare(env)
    rules = copy.deepcopy(RULES)
    rules["fingerprint"]["pillow_pin"] = "0.0.0"
    reject(D.ingest, env["sessions"], env["consent"], env["text"], "S1", shots(env, "a", 1), env["out"], rules, date(2026, 11, 5))


# T6 비노출·검수: 사람 노출, 이름 불일치, 검수 없음, 검수자=촬영자 → 학습 후보에서 빠지고 사유 기록
def test_t6_review_exclusions(env):
    declare(env)
    rows = ingest(env, "S1", shots(env, "a", 5))
    s = [r["stem"] for r in rows]
    reviews = review_all(rows[:4], **{s[0]: {"privacy_flag": True}, s[1]: {"name_ok": False}})
    reviews[2]["reviewer"] = "P01"
    r = build(env, reviews)
    assert {e["stem"]: e["reason"] for e in r["excluded"]} == {s[0]: "privacy", s[1]: "label_mismatch", s[2]: "l2_is_l1",
                                                               s[4]: "unreviewed"}
    assert [m["stem"] for b in r["manifest"]["bundles"] for m in b["members"]] == [s[3]]


# T7 stem 형식: 모든 행의 stem이 차단기 입력 검사를 통과한다
def test_t7_blocklist_compatible(env):
    declare(env)
    declare(env, sid="S-2b", name="바나나")
    rows = ingest(env, "S1", shots(env, "a", 2)) + ingest(env, "S-2b", shots(env, "b", 2))
    manifest = build(env, review_all(rows))["manifest"]
    checked = blocklist.validate_bundles(manifest)
    assert [m["stem"] for b in checked for m in b["members"]] == ["d5_S-2b_001", "d5_S-2b_002", "d5_S1_001", "d5_S1_002"]


def fake(stem, sid, name, seed=None, role="train") -> dict:
    seed = seed or stem
    return {"stem": stem, "path": f"images/{stem}.jpg", "sha256": h("f" + seed), "upright_rgb_sha256": h("p" + seed),
            "dhash": dh(seed), "session_id": sid, "role": role, "target_name": name, "photographer_id": "P01",
            "consent_id": "C1", "captured_date": "2026-11-05", "place_kind": "home", "source": "d5"}


def fake_sessions(*specs) -> dict:
    return {sid: session(sid=sid, name=name, role=role) | {"declared_at": "2026-11-04T09:00:00"} for sid, name, role in specs}


CONSENTS = {"C1": {"consent_id": "C1", "photographer_id": "P01", "withdrawn_date": None}}


# T8 D5 근접 묶음: 서로 다른 세션의 두 사진이 dHash 거리 4 → 한 묶음, 같은 분할. 이름이 다르면 라벨 충돌로 제외
def test_t8_near_sessions_merge(env):
    a, b = fake("d5_A_001", "A", "사과"), fake("d5_B_001", "B", "사과")
    b["dhash"] = f"{int(a['dhash'], 16) ^ 0b1111:016x}"
    c = fake("d5_C_001", "C", "사과")
    photos = [a, b, c]
    r = D.build(fake_sessions(("A", "사과", "train"), ("B", "사과", "train"), ("C", "사과", "train")), CONSENTS, photos,
                review_all(photos), RULES)
    bundles = {x["bundle_id"]: x for x in r["manifest"]["bundles"]}
    assert set(bundles) == {"d5|A", "d5|C"} and bundles["d5|A"]["sessions"] == ["A", "B"]

    b5 = dict(b, dhash=f"{int(a['dhash'], 16) ^ 0b11111:016x}")  # 거리 5는 합치지 않는다
    r = D.build(fake_sessions(("A", "사과", "train"), ("B", "사과", "train"), ("C", "사과", "train")), CONSENTS, [a, b5, c],
                review_all(photos), RULES)
    assert {x["bundle_id"] for x in r["manifest"]["bundles"]} == {"d5|A", "d5|B", "d5|C"}

    b2 = dict(b, target_name="바나나")
    r = D.build(fake_sessions(("A", "사과", "train"), ("B", "바나나", "train"), ("C", "사과", "train")), CONSENTS, [a, b2, c],
                review_all(photos), RULES)
    assert {x["bundle_id"] for x in r["manifest"]["bundles"]} == {"d5|C"}
    assert {e["stem"] for e in r["excluded"] if e["reason"] == "class_conflict"} == {a["stem"], b["stem"]}


# T9 결정적 배정: 같은 입력 두 번, 행 순서를 섞은 입력 → manifest bytes 같음, 경로 POSIX, 클래스별 편차 기록
def test_t9_deterministic_assignment():
    specs = [(f"S{n:02d}", "사과" if n % 2 else "바나나", "train") for n in range(20)]
    photos = [fake(f"d5_{sid}_{k:03d}", sid, name) for sid, name, _ in specs for k in range(1, 4)]
    sessions = fake_sessions(*specs)
    one = D.build(sessions, CONSENTS, photos, review_all(photos), RULES)
    shuffled = photos[:]
    random.Random(7).shuffle(shuffled)
    two = D.build(sessions, CONSENTS, shuffled, list(reversed(review_all(photos))), RULES)
    assert D.json_bytes(one["manifest"]) == D.json_bytes(two["manifest"])
    splits = Counter_of(one["manifest"]["bundles"])
    assert splits == {("바나나", "train"): 8, ("바나나", "val"): 1, ("바나나", "test"): 1,
                      ("사과", "train"): 8, ("사과", "val"): 1, ("사과", "test"): 1}
    assert set(one["deviation"]) == {"사과", "바나나"}
    assert all("\\" not in m["path"] for b in one["manifest"]["bundles"] for m in b["members"])


def Counter_of(bundles) -> dict:
    out: dict = {}
    for b in bundles:
        out[(b["code"], b["split"])] = out.get((b["code"], b["split"]), 0) + 1
    return out


def bundles_with(name, train=0, val=0):
    return ([{"code": name, "split": "train", "members": [{}] * train}] if train else []) + \
           ([{"code": name, "split": "val", "members": [{}] * val}] if val else [])


# T12 S7 경계: 신규 이름 train 49장은 j(W10)로, 50장은 학습 대상
def test_t12_s7_boundary():
    r = D.s7_check(bundles_with("사과", train=49) + bundles_with("바나나", train=50), RULES)
    assert r["min_images_per_name"] == 50 and r["train"] == ["바나나"]
    # 리뷰 F4: 사진이 0장인 1군 이름(예: 홍합탕)도 j로 넘긴다
    assert r["to_w10"] == sorted(set(D.TARGET_NAMES) - {"바나나"}) and "홍합탕" in r["to_w10"]
    assert D.s7_check([], RULES)["to_w10"] == sorted(D.TARGET_NAMES)


def result_of(bundles, exif_unchecked=None) -> dict:
    return {"manifest": {"version": "d5-v1-candidate", "bundles": bundles}, "deviation": {}, "excluded": [],
            "dev_manifest": {"sessions": []}, "dev_dropped_sessions": [],
            "exif_unchecked": exif_unchecked or {"by_session": {}, "by_name": {}}}


# T18 표본 부족(427 T34): 신규 이름 val n=29는 표본 부족, 30은 표시 없음. guard.judge 판정을 그대로 쓴다
def test_t18_sample_short():
    st = D.stats(result_of(bundles_with("사과", train=60, val=29) + bundles_with("바나나", train=60, val=30)), RULES)
    assert st["per_name"]["사과"]["val_sample_short"] is True and st["per_name"]["바나나"]["val_sample_short"] is False
    assert st["per_name"]["홍합탕"] == {"train": 0, "val": 0, "test": 0, "val_sample_short": True}


# 리뷰 F5: EXIF 촬영 시각이 없어 선언 전 촬영 검사를 못 한 사진 수를 세션·이름별로 통계에 남긴다
def test_exif_unchecked_counted():
    photos = [fake("d5_A_001", "A", "사과") | {"exif_time_checked": True}, fake("d5_A_002", "A", "사과") | {"exif_time_checked": False},
              fake("d5_B_001", "B", "바나나") | {"exif_time_checked": False}, fake("d5_D_001", "D", None, role="dev")]
    sessions = fake_sessions(("A", "사과", "train"), ("B", "바나나", "train"), ("D", None, "dev"))
    r = D.build(sessions, CONSENTS, photos, review_all(photos), RULES)
    assert r["exif_unchecked"] == {"by_session": {"A": 1, "B": 1, "D": 1}, "by_name": {"바나나": 1, "사과": 1}}
    assert D.stats(r, RULES)["exif_unchecked"] == r["exif_unchecked"]


def series(n, name, prefix="S"):
    specs = [(f"{prefix}{k:02d}", name, "train") for k in range(n)]
    return specs, [fake(f"d5_{sid}_001", sid, name) for sid, _, _ in specs]


# 리뷰 F2: 이전 D5 manifest를 받으면 기존 묶음의 분할을 유지하고 새 묶음만 배정한다
def test_previous_manifest_keeps_splits():
    specs, photos = series(10, "사과")
    v1 = D.build(fake_sessions(*specs), CONSENTS, photos, review_all(photos), RULES)["manifest"]
    old = {b["bundle_id"]: b["split"] for b in v1["bundles"]}
    more_specs, more = series(5, "사과", prefix="T")
    all_specs, all_photos = specs + more_specs, photos + more
    sessions = fake_sessions(*all_specs)

    fresh = D.build(sessions, CONSENTS, all_photos, review_all(all_photos), RULES, "d5-v2")["manifest"]
    assert any(old[b["bundle_id"]] != b["split"] for b in fresh["bundles"] if b["bundle_id"] in old)  # 이어받지 않으면 바뀐다

    v2 = D.build(sessions, CONSENTS, all_photos, review_all(all_photos), RULES, "d5-v2", v1)
    got = {b["bundle_id"]: b["split"] for b in v2["manifest"]["bundles"]}
    assert {k: got[k] for k in old} == old and v2["manifest"]["version"] == "d5-v2-candidate"
    assert set(v2["deviation"]) == {"사과"} and len(got) == 15
    reject(D.build, sessions, CONSENTS, all_photos, review_all(all_photos), RULES, "d5-v1", v1)  # 버전이 같다
    reject(D.build, sessions, CONSENTS, all_photos, review_all(all_photos), RULES, "d5-2", v1)  # 형식이 아니다

    # 이전 분할이 다른 두 묶음이 새 근접으로 합쳐지면 그 묶음을 뺀다
    by_split = {}
    for b in v1["bundles"]:
        by_split.setdefault(b["split"], b["members"][0]["stem"])
    tr, va = by_split["train"], by_split["val"]
    dhash_of = {p["stem"]: p["dhash"] for p in photos}
    sid = more_specs[0][0]  # 새 세션의 두 사진이 각각 이전 train 묶음과 이전 val 묶음에 근접한다
    joined = photos + [fake(f"d5_{sid}_001", sid, "사과") | {"dhash": dhash_of[tr]},
                       fake(f"d5_{sid}_002", sid, "사과") | {"dhash": dhash_of[va]}]
    r = D.build(fake_sessions(*specs, more_specs[0]), CONSENTS, joined, review_all(joined), RULES, "d5-v2", v1)
    conflict = {e["stem"] for e in r["excluded"] if e["reason"] == "previous_split_conflict"}
    assert {tr, va} <= conflict

    renamed = [p | {"target_name": "바나나"} if p["stem"] == tr else p for p in photos]
    renamed_sessions = fake_sessions(*[(sid, "바나나" if f"d5_{sid}_001" == tr else n, role) for sid, n, role in specs])
    reject(D.build, renamed_sessions, CONSENTS, renamed, review_all(renamed), RULES, "d5-v2", v1)


# CLI 끝까지: declare → ingest → build. 출력 다섯 개가 생기고, 이미 있는 출력은 거부한다
def test_cli_end_to_end(env, monkeypatch):
    monkeypatch.setattr(D.rules_mod, "load", lambda path: RULES)
    monkeypatch.setattr(D, "datetime", type("FixedDT", (datetime,), {"now": classmethod(lambda cls: NOW)}))
    monkeypatch.setattr(D, "date", type("FixedDate", (date,), {"today": classmethod(lambda cls: date(2026, 11, 5))}))
    base = ["--sessions", str(env["sessions"]), "--consent", str(env["consent"]), "--consent-text", str(env["text"])]
    D.main(base + ["declare", "--session-id", "S1", "--role", "train", "--target-name", "사과", "--photographer", "P01",
                   "--consent-id", "C1", "--place-kind", "store", "--captured-date", "2026-11-05"])
    D.main(base + ["ingest", "--session-id", "S1", "--out", str(env["out"]), *map(str, shots(env, "a", 2))])
    review = env["root"] / "d5_review.jsonl"
    review.write_bytes(D.jsonl_bytes(review_all(D.read_jsonl(env["out"] / "photos.jsonl"))))
    args = base + ["build", "--photos", str(env["out"] / "photos.jsonl"), "--review", str(review), "--out", str(env["root"] / "b")]
    D.main(args)
    assert sorted(p.name for p in (env["root"] / "b").iterdir()) == sorted(D.OUTPUT_NAMES)
    st = json.loads((env["root"] / "b" / "d5_stats.json").read_text(encoding="utf-8"))
    assert st["inputs"]["generator"] and st["manifest_sha256"]
    reject(D.main, args)
