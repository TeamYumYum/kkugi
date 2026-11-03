"""D5 새 촬영 자료의 세션 선언, 사진 수집, 후보 manifest 생성(S15P31E101-436 플랜 2.3~2.5).

D5는 팀이 직접 찍는 신규 음식 자료다. 권리 근거는 촬영자 동의뿐이라, 동의 기록이 없는 촬영자의 세션과 사진은 받지 않는다.
세션은 한 음식 인스턴스를 한 번에 찍은 촬영 사건이고, 촬영 전에 용도(구획)를 정해 선언한다.

    declare  세션 한 건을 `d5_sessions.jsonl`에 추가한다. 같은 세션 ID를 다시 선언하거나 `final_test` 구획을 선언하면 거부한다.
    ingest   선언된 세션의 사진을 받는다. EXIF 방향을 적용한 뒤 메타데이터를 모두 지운 사본을 `images/<stem>.jpg`로 쓰고,
             봉인 식(`guard.fingerprint`) 지문과 함께 `photos.jsonl`에 추가한다. 촬영일만 남기고 EXIF 원본은 보관하지 않는다.
    build    동의·L2 검수·구획 사이 지문 중복을 확인하고, `train` 구획을 묶음 단위로 `assign_new_classes`(80/10/10)에 배정한다.
             출력은 차단기 입력 형식의 후보 manifest, `dev` manifest, 최종 test 대조용 지문 목록, 통계, 제외 목록이다.

규칙(플랜 2.3·2.5, 7장 Q-436-1~12 A):

- 구획은 `train`(신규 클래스 근접 사진)과 `dev`(식판 전체 사진, 학습 금지)다. `final_test`는 G3 동결 뒤 별도 명세로 찍으므로
  이 도구는 선언도 수집도 하지 않는다.
- `cafeteria` 세션은 운영 측 허락 기록(`place_permission_ref`)이 있어야 선언된다(Q-436-3).
- 사진의 EXIF 촬영 시각이 있으면, 날짜가 세션 촬영일과 같고 시각이 선언 시각 이후여야 한다. 선언 전에 찍은 사진을 받지 않기 위해서다.
- L2 검수자는 촬영자와 다른 사람이어야 한다. 검수가 없거나, 이름이 틀렸거나, 사람·명찰·화면 노출이 표시된 사진은 뺀다(Q-436-4).
- 묶음은 세션이다. 서로 다른 `train` 세션 사진이 동일 SHA·정방향 픽셀 동일·dHash 거리 임계 이하이면 두 세션을 한 묶음으로 합친다.
  `dev` 사진이 `train` 사진과 같은 기준으로 걸리면 그 `dev` 세션 전체를 뺀다. 대조 대상은 제외 전 `train` 사진 전체다.
- 묶음 ID는 멤버 세션 ID 중 최솟값의 `d5|<세션 ID>`다. 기존 분할 v2의 배정은 이 도구가 읽지도 바꾸지도 않는다.
- 다음 D5 버전은 동결된 이전 D5 manifest(`--previous`)를 받아 이전 멤버가 있는 묶음의 분할을 그대로 쓰고 새 묶음만 배정한다.
  이전 분할이 다른 묶음끼리 합쳐지면 그 묶음을 뺀다. 버전(`--version`)은 이전 버전보다 커야 한다.

`ml/`에서 `python -m datasets.d5_capture <명령>`으로 실행한다.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import unicodedata
from collections import Counter, defaultdict
from datetime import date, datetime
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))  # ml/ — guard 패키지
sys.path.insert(0, str(Path(__file__).resolve().parent))  # ml/datasets — `-m datasets.d5_capture` 실행에서도 찾는다

from aihub_split_v2 import assign_new_classes
from guard import judge
from guard import rules as rules_mod
from guard.exit_codes import INPUT_REJECTED, GuardError, run_cli
from guard.fingerprint import fingerprint_image, hamming, pillow_version
from guard.paths import reject_sealed
from guard.rules import sha256_bytes, sha256_file

JIRA = "S15P31E101-436"
D5_VERSION = "d5-v1"
SOURCE = "d5"
ROLES = ("train", "dev")
FINAL_TEST = "final_test"
PLACE_KINDS = ("cafeteria", "home", "store")
JPEG_QUALITY = 95
# 1군 18개(docs/ml/vision-supported-foods.md 3.3, Q-W03-7 A로 후리가케양념밥은 "양념밥"). 볶음김치는 Q-W03-6,
# 닭발은 Q-436-6의 확인 결과가 별칭이면 이 목록에서 뺀다.
TARGET_NAMES = (
    "그린샐러드", "계란후라이", "볶음김치", "바나나", "사과", "꼬마쥐포무침", "오복지무침", "짜사이채무침", "닭발",
    "석박지", "청경채겉절이", "양념밥", "다시마채젓갈무침", "궁채절임", "유부장국", "푸실리샐러드", "게살스프", "홍합탕",
)
SESSION_ID = re.compile(r"[A-Za-z0-9-]{1,40}")
PHOTOGRAPHER_ID = re.compile(r"P\d{2,3}")
DATE = re.compile(r"\d{4}-\d{2}-\d{2}")
SESSION_KEYS = ("session_id", "role", "target_name", "menu_names", "photographer_id", "consent_id", "place_kind",
                "captured_date", "meal", "place_permission_ref", "declared_at")
CONSENT_KEYS = ("consent_id", "photographer_id", "text_version", "text_sha256", "agreed_date", "scope", "withdrawn_date")
FP_KEYS = ("sha256", "upright_rgb_sha256", "dhash")
EXIF_DATETIME_ORIGINAL, EXIF_DATETIME, EXIF_IFD = 36867, 306, 0x8769


# ----------------------------------------------------------------------------- 입력


def read_jsonl(path) -> list[dict]:
    reject_sealed(path)
    p = Path(path)
    if not p.exists():
        return []
    rows = []
    for n, line in enumerate(p.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        try:
            row = json.loads(line)
        except ValueError as e:
            raise GuardError(INPUT_REJECTED, f"{p.name} {n}행을 읽지 못했다: {e}") from e
        if not isinstance(row, dict):
            raise GuardError(INPUT_REJECTED, f"{p.name} {n}행이 객체가 아니다")
        rows.append(row)
    return rows


def jsonl_bytes(rows: list[dict]) -> bytes:
    return "".join(json.dumps(r, ensure_ascii=False, sort_keys=True) + "\n" for r in rows).encode("utf-8")


def json_bytes(doc) -> bytes:
    return (json.dumps(doc, ensure_ascii=False, indent=1, sort_keys=True) + "\n").encode("utf-8")


def append_jsonl(path, rows: list[dict]) -> None:
    with open(path, "ab") as f:
        f.write(jsonl_bytes(rows))


def parse_date(value, what: str) -> date:
    if not isinstance(value, str) or not DATE.fullmatch(value):
        raise GuardError(INPUT_REJECTED, f"{what}는 YYYY-MM-DD여야 한다: {value!r}")
    return date.fromisoformat(value)


def load_consents(path, text_path) -> dict[str, dict]:
    """동의 기록을 읽는다. 동의 문구 파일의 SHA와 다른 행이 있으면 거부한다(Q-436-1)."""
    reject_sealed(text_path)
    text_sha = sha256_file(text_path)
    out = {}
    for row in read_jsonl(path):
        if set(row) != set(CONSENT_KEYS):
            raise GuardError(INPUT_REJECTED, f"동의 행의 키가 다르다: {sorted(row)}")
        cid = row["consent_id"]
        if not isinstance(cid, str) or not cid or cid in out:
            raise GuardError(INPUT_REJECTED, f"동의 ID가 없거나 중복이다: {cid!r}")
        if not isinstance(row["photographer_id"], str) or not PHOTOGRAPHER_ID.fullmatch(row["photographer_id"]):
            raise GuardError(INPUT_REJECTED, f"촬영자 가명 ID 형식이 아니다: {row['photographer_id']!r}")
        if row["text_sha256"] != text_sha:
            raise GuardError(INPUT_REJECTED, f"동의 {cid}의 문구 SHA가 승인된 문구와 다르다")
        parse_date(row["agreed_date"], "agreed_date")
        if row["withdrawn_date"] is not None:
            parse_date(row["withdrawn_date"], "withdrawn_date")
        out[cid] = row
    return out


def require_consent(consents: dict[str, dict], consent_id, photographer_id, on: date) -> dict:
    """그 날짜에 유효하고 철회되지 않은 동의만 받는다. 철회 일자가 있으면 날짜와 무관하게 거부한다."""
    row = consents.get(consent_id)
    if row is None or row["photographer_id"] != photographer_id:
        raise GuardError(INPUT_REJECTED, f"촬영자 {photographer_id}의 동의 기록 {consent_id}가 없다")
    if row["withdrawn_date"] is not None:
        raise GuardError(INPUT_REJECTED, f"동의 {consent_id}는 철회되었다({row['withdrawn_date']})")
    if parse_date(row["agreed_date"], "agreed_date") > on:
        raise GuardError(INPUT_REJECTED, f"동의 {consent_id}의 동의일이 {on}보다 늦다")
    return row


def validate_session(s: dict) -> dict:
    if set(s) != set(SESSION_KEYS):
        raise GuardError(INPUT_REJECTED, f"세션 행의 키가 다르다: {sorted(s)}")
    if not isinstance(s["session_id"], str) or not SESSION_ID.fullmatch(s["session_id"]):
        raise GuardError(INPUT_REJECTED, f"세션 ID 형식이 아니다(영문·숫자·하이픈 40자 이하): {s['session_id']!r}")
    if s["role"] == FINAL_TEST:
        raise GuardError(INPUT_REJECTED, "final_test 구획은 G3 동결 뒤 별도 명세로 수집한다. 이 도구는 받지 않는다")
    if s["role"] not in ROLES:
        raise GuardError(INPUT_REJECTED, f"구획은 {ROLES} 중 하나여야 한다: {s['role']!r}")
    if s["role"] == "train":
        if s["target_name"] not in TARGET_NAMES:
            raise GuardError(INPUT_REJECTED, f"train 세션의 대상 이름이 1군 목록에 없다: {s['target_name']!r}")
    elif s["target_name"] is not None:
        raise GuardError(INPUT_REJECTED, "dev 세션은 대상 이름 없이 그 끼니의 메뉴명(menu_names)만 적는다")
    if not isinstance(s["menu_names"], list) or not all(isinstance(m, str) and m for m in s["menu_names"]):
        raise GuardError(INPUT_REJECTED, "menu_names는 문자열 목록이어야 한다")
    if not isinstance(s["photographer_id"], str) or not PHOTOGRAPHER_ID.fullmatch(s["photographer_id"]):
        raise GuardError(INPUT_REJECTED, f"촬영자 가명 ID 형식이 아니다: {s['photographer_id']!r}")
    if s["place_kind"] not in PLACE_KINDS:
        raise GuardError(INPUT_REJECTED, f"장소 종류는 {PLACE_KINDS} 중 하나여야 한다: {s['place_kind']!r}")
    if s["place_kind"] == "cafeteria" and not (isinstance(s["place_permission_ref"], str) and s["place_permission_ref"].strip()):
        raise GuardError(INPUT_REJECTED, "식당 촬영은 운영 측 허락 기록(place_permission_ref)이 있어야 한다(Q-436-3)")
    parse_date(s["captured_date"], "captured_date")
    try:
        datetime.fromisoformat(s["declared_at"])
    except (TypeError, ValueError) as e:
        raise GuardError(INPUT_REJECTED, f"declared_at 형식이 아니다: {s['declared_at']!r}") from e
    return s


def load_sessions(path) -> dict[str, dict]:
    out = {}
    for s in read_jsonl(path):
        validate_session(s)
        if s["session_id"] in out:
            raise GuardError(INPUT_REJECTED, f"세션 {s['session_id']}이 두 번 선언되었다. 선언 뒤에는 바꾸지 않는다")
        out[s["session_id"]] = s
    return out


# ----------------------------------------------------------------------------- 선언


def declare(sessions_path, consent_path, consent_text, session: dict, now: datetime) -> dict:
    """세션 한 건을 검사해 추가하고 그 행을 돌려준다. 거부하면 파일을 바꾸지 않는다."""
    sessions = load_sessions(sessions_path)
    consents = load_consents(consent_path, consent_text)
    row = validate_session({**session, "declared_at": now.replace(microsecond=0).isoformat()})
    if row["session_id"] in sessions:
        raise GuardError(INPUT_REJECTED, f"세션 {row['session_id']}은 이미 선언되었다. 구획과 대상 이름은 바꾸지 않는다")
    captured = parse_date(row["captured_date"], "captured_date")
    if captured < now.date():
        raise GuardError(INPUT_REJECTED, "세션은 촬영 전에 선언한다. 촬영일이 선언일보다 이르다")
    require_consent(consents, row["consent_id"], row["photographer_id"], now.date())
    append_jsonl(sessions_path, [row])
    return row


# ----------------------------------------------------------------------------- 수집


def exif_datetime(im) -> datetime | None:
    exif = im.getexif()
    raw = exif.get_ifd(EXIF_IFD).get(EXIF_DATETIME_ORIGINAL) or exif.get(EXIF_DATETIME)
    if not raw:
        return None
    try:
        return datetime.strptime(str(raw).strip("\x00 "), "%Y:%m:%d %H:%M:%S")  # noqa: DTZ007 EXIF는 시간대 없는 현지 시각이다
    except ValueError:
        return None


def clean_copy(path):
    """EXIF 방향을 적용한 정방향 RGB 사본을 메타데이터 없이 만든다. EXIF·XMP·ICC를 옮기지 않는다."""
    from PIL import Image, ImageOps

    with Image.open(path) as im:
        shot = exif_datetime(im)
        up = ImageOps.exif_transpose(im).convert("RGB")
    return Image.frombytes("RGB", up.size, up.tobytes()), shot


def check_pillow(rules: dict) -> None:
    pin = rules_mod.require(rules, "fingerprint", "pillow_pin")
    if pillow_version() != pin:
        raise GuardError(INPUT_REJECTED, f"Pillow {pillow_version()}가 규칙 핀 {pin}과 다르다. 지문이 봉인 식과 달라진다")


def ingest(sessions_path, consent_path, consent_text, session_id: str, photos: list, out_root, rules: dict, today: date) -> list[dict]:
    """세션 사진을 받아 `images/`와 `photos.jsonl`에 추가한다. 하나라도 거부되면 아무 파일도 남기지 않는다."""
    check_pillow(rules)
    reject_sealed(out_root, *photos)
    session = load_sessions(sessions_path).get(session_id)
    if session is None:
        raise GuardError(INPUT_REJECTED, f"선언되지 않은 세션이다: {session_id}")
    require_consent(load_consents(consent_path, consent_text), session["consent_id"], session["photographer_id"], today)
    out_root = Path(out_root)
    photos_path = out_root / "photos.jsonl"
    existing = read_jsonl(photos_path)
    known_sha = {r["sha256"] for r in existing}
    start = sum(r["session_id"] == session_id for r in existing)
    declared_at = datetime.fromisoformat(session["declared_at"])

    prepared = []
    for p in photos:
        img, shot = clean_copy(p)
        if shot is not None and (shot.date().isoformat() != session["captured_date"] or shot < declared_at):
            raise GuardError(INPUT_REJECTED, f"{Path(p).name}의 촬영 시각 {shot}이 세션 촬영일 또는 선언 시각과 맞지 않는다")
        prepared.append((img, shot is not None))

    (out_root / "images").mkdir(parents=True, exist_ok=True)
    rows, written = [], []
    try:
        for k, (img, had_exif_time) in enumerate(prepared, start + 1):
            stem = f"d5_{session_id}_{k:03d}"
            dest = out_root / "images" / f"{stem}.jpg"
            if dest.exists():
                raise GuardError(INPUT_REJECTED, f"출력 사진이 이미 있다: {dest}")
            img.save(dest, "JPEG", quality=JPEG_QUALITY)
            written.append(dest)
            fp = fingerprint_image(dest)
            if fp["sha256"] in known_sha:
                raise GuardError(INPUT_REJECTED, f"같은 사진이 이미 수집되었다: {stem}")
            known_sha.add(fp["sha256"])
            rows.append({"stem": stem, "path": f"images/{stem}.jpg", **fp, "session_id": session_id, "role": session["role"],
                         "target_name": session["target_name"], "photographer_id": session["photographer_id"],
                         "consent_id": session["consent_id"], "captured_date": session["captured_date"],
                         "place_kind": session["place_kind"], "source": SOURCE, "width": img.size[0], "height": img.size[1],
                         "exif_time_checked": had_exif_time, "l1": session["photographer_id"]})
        append_jsonl(photos_path, rows)
    except BaseException:
        for f in written:
            f.unlink(missing_ok=True)
        raise
    return rows


# ----------------------------------------------------------------------------- 후보 manifest


class UnionFind:
    def __init__(self) -> None:
        self.parent: dict[str, str] = {}

    def find(self, x: str) -> str:
        self.parent.setdefault(x, x)
        while self.parent[x] != x:
            self.parent[x] = self.parent[self.parent[x]]
            x = self.parent[x]
        return x

    def union(self, a: str, b: str) -> None:
        ra, rb = self.find(a), self.find(b)
        if ra != rb:
            self.parent[max(ra, rb)] = min(ra, rb)


def near(a: dict, b: dict, max_d: int) -> bool:
    return (a["sha256"] == b["sha256"] or a["upright_rgb_sha256"] == b["upright_rgb_sha256"]
            or hamming(a["dhash"], b["dhash"]) <= max_d)


def review_exclusions(photos: list[dict], reviews: list[dict]) -> dict[str, str]:
    """L2 검수 결과로 뺄 사진과 사유. 검수자는 촬영자와 달라야 한다."""
    by_stem = {}
    for r in reviews:
        if set(r) - {"stem", "reviewer", "name_ok", "privacy_flag", "note"} or not {"stem", "reviewer", "name_ok", "privacy_flag"} <= set(r):
            raise GuardError(INPUT_REJECTED, f"검수 행의 키가 다르다: {sorted(r)}")
        if r["stem"] in by_stem:
            raise GuardError(INPUT_REJECTED, f"검수 행이 중복이다: {r['stem']}")
        by_stem[r["stem"]] = r
    out = {}
    for p in photos:
        r = by_stem.get(p["stem"])
        if r is None:
            out[p["stem"]] = "unreviewed"
        elif r["reviewer"] == p["photographer_id"]:
            out[p["stem"]] = "l2_is_l1"
        elif r["privacy_flag"]:
            out[p["stem"]] = "privacy"
        elif not r["name_ok"]:
            out[p["stem"]] = "label_mismatch"
    return out


VERSION = re.compile(r"d5-v[1-9]\d*")


def version_number(value, what: str) -> int:
    base = value.removesuffix("-candidate") if isinstance(value, str) else ""
    if not VERSION.fullmatch(base):
        raise GuardError(INPUT_REJECTED, f"{what}은 d5-v<n> 형식이어야 한다: {value!r}")
    return int(base[4:])


def previous_splits(previous: dict | None, version: str) -> dict[str, tuple[str, str]]:
    """동결된 이전 D5 manifest의 stem별 (분할, 이름). 새 버전은 이전 버전보다 커야 한다."""
    if previous is None:
        return {}
    pv = previous.get("version") if isinstance(previous, dict) else None
    if version_number(pv, "이전 D5 manifest 버전") >= version_number(version, "D5 버전"):
        raise GuardError(INPUT_REJECTED, f"새 버전 {version}은 이전 버전 {pv}보다 커야 한다")
    return {m["stem"]: (b["split"], b["code"]) for b in previous.get("bundles", []) for m in b["members"]}


def build(sessions: dict[str, dict], consents: dict[str, dict], photos: list[dict], reviews: list[dict], rules: dict,
          version: str = D5_VERSION, previous: dict | None = None) -> dict:
    """후보 manifest와 부산물을 만든다. 파일은 쓰지 않는다. 입력 행 순서와 무관하게 같은 결과를 낸다.

    `previous`(동결된 이전 D5 manifest)가 있으면 이전 멤버가 있는 묶음은 이전 분할을 그대로 쓰고 새 묶음만 배정한다.
    이전 분할이 서로 다른 묶음이 합쳐지면 어느 쪽으로 두어도 누수가 생기므로 그 묶음을 뺀다.
    """
    version_number(version, "D5 버전")
    prev = previous_splits(previous, version)
    max_d = int(rules_mod.require(rules, "fingerprint", "dhash_max_distance"))
    photos = sorted(photos, key=lambda p: p["stem"])
    for p in photos:
        s = sessions.get(p["session_id"])
        if s is None or (p["role"], p["target_name"]) != (s["role"], s["target_name"]):
            raise GuardError(INPUT_REJECTED, f"사진 {p['stem']}의 세션·구획·대상이 선언과 다르다")
        if unicodedata.normalize("NFC", p["stem"]) != p["stem"] or not p["stem"].startswith(f"d5_{p['session_id']}_"):
            raise GuardError(INPUT_REJECTED, f"stem 형식이 아니다: {p['stem']!r}")
    trainable = [{"stem": p["stem"], "role": p["role"], **{k: p[k] for k in FP_KEYS}} for p in photos]

    excluded = {}
    for p in photos:
        c = consents.get(p["consent_id"])
        if c is None or c["withdrawn_date"] is not None:
            excluded[p["stem"]] = "consent_withdrawn"
    for stem, reason in review_exclusions(photos, reviews).items():
        excluded.setdefault(stem, reason)
    kept = [p for p in photos if p["stem"] not in excluded]
    train = [p for p in kept if p["role"] == "train"]
    dev = [p for p in kept if p["role"] == "dev"]

    # dev가 train과 걸리면 dev 세션 전체를 뺀다(플랜 2.3 구획 사이 분리). 대조 대상은 제외 전 train 전체다.
    # 검수 전이거나 철회로 빠진 train 사진도 다음 버전이나 이전 모델의 학습에 들어갈 수 있기 때문이다.
    all_train = [p for p in photos if p["role"] == "train"]
    dev_drop = sorted({d["session_id"] for d in dev if any(near(d, t, max_d) for t in all_train)})
    for d in dev:
        if d["session_id"] in dev_drop:
            excluded[d["stem"]] = "dev_near_train"
    dev = [d for d in dev if d["session_id"] not in dev_drop]

    # train 세션 사이 근접은 묶음을 합친다. 대상 이름이 다른 세션이 합쳐지면 라벨 충돌로 묶음 전체를 뺀다
    uf = UnionFind()
    for p in train:
        uf.find(p["session_id"])
    for i, a in enumerate(train):
        for b in train[i + 1:]:
            if a["session_id"] != b["session_id"] and near(a, b, max_d):
                uf.union(a["session_id"], b["session_id"])
    groups: dict[str, list[dict]] = defaultdict(list)
    for p in train:
        groups[uf.find(p["session_id"])].append(p)
    bundles, split = [], {}
    for root, members in sorted(groups.items()):
        names = {m["target_name"] for m in members}
        if len(names) > 1:
            for m in members:
                excluded[m["stem"]] = "class_conflict"
            continue
        name = names.pop()
        old = {prev[m["stem"]] for m in members if m["stem"] in prev}
        if any(code != name for _, code in old):
            raise GuardError(INPUT_REJECTED, f"이전 manifest와 대상 이름이 다른 묶음이 있다: {root}")
        if len({sp for sp, _ in old}) > 1:
            for m in members:
                excluded[m["stem"]] = "previous_split_conflict"
            continue
        bid = f"{SOURCE}|{root}"
        if old:
            split[bid] = old.pop()[0]
        bundles.append({"bundle_id": bid, "code": name, "members": members})
    new_split, deviation = assign_new_classes([(b["bundle_id"], b["code"], len(b["members"])) for b in bundles
                                               if b["bundle_id"] not in split])
    split.update(new_split)

    manifest = {"version": f"{version}-candidate", "jira": JIRA, "bundles": [
        {"bundle_id": b["bundle_id"], "code": b["code"], "split": split[b["bundle_id"]],
         "sessions": sorted({m["session_id"] for m in b["members"]}),
         "members": [{"stem": m["stem"], "path": m["path"], "session_id": m["session_id"], **{k: m[k] for k in FP_KEYS}}
                     for m in b["members"]]} for b in bundles]}
    dev_manifest = {"version": f"{version}-dev", "jira": JIRA, "sessions": [
        {"session_id": sid, "menu_names": sessions[sid]["menu_names"],
         "members": [{"stem": d["stem"], "path": d["path"], **{k: d[k] for k in FP_KEYS}} for d in dev if d["session_id"] == sid]}
        for sid in sorted({d["session_id"] for d in dev})]}
    # EXIF 촬영 시각이 없어 선언 전 촬영 검사를 못 한 사진 수. 후보와 dev manifest에 남은 사진만 센다
    listed = {m["stem"] for b in manifest["bundles"] for m in b["members"]} | {
        m["stem"] for s in dev_manifest["sessions"] for m in s["members"]}
    unchecked = [p for p in photos if p["stem"] in listed and not p.get("exif_time_checked", False)]
    exif_unchecked = {"by_session": dict(sorted(Counter(p["session_id"] for p in unchecked).items())),
                      "by_name": dict(sorted(Counter(p["target_name"] for p in unchecked if p["role"] == "train").items()))}
    return {"manifest": manifest, "dev_manifest": dev_manifest, "deviation": deviation, "exif_unchecked": exif_unchecked,
            "trainable_fingerprints": {"version": version, "jira": JIRA, "fingerprints": trainable},
            "excluded": [{"stem": s, "reason": r} for s, r in sorted(excluded.items())], "dev_dropped_sessions": dev_drop}


def name_counts(bundles: list[dict]) -> dict[str, Counter]:
    out: dict[str, Counter] = {n: Counter() for n in TARGET_NAMES}  # 사진이 0장인 1군 이름도 센다
    for b in bundles:
        out.setdefault(b["code"], Counter())[b["split"]] += len(b["members"])
    return out


def s7_check(bundles: list[dict], rules: dict) -> dict:
    """이름별 train 장수가 S7 기준 미만이면 학습하지 않고 j(W10)로 넘긴다(427 2.8 S7). 0장 이름도 넘긴다."""
    minimum = int(rules_mod.require(rules, "stops", "S7", "min_images_per_name"))
    counts = name_counts(bundles)
    return {"min_images_per_name": minimum,
            "train": sorted(n for n, c in counts.items() if c["train"] >= minimum),
            "to_w10": sorted(n for n, c in counts.items() if c["train"] < minimum)}


def stats(result: dict, rules: dict) -> dict:
    bundles = result["manifest"]["bundles"]
    counts = name_counts(bundles)
    per_name = {n: {"train": c["train"], "val": c["val"], "test": c["test"], "val_sample_short": judge.sample_short(c["val"], rules)}
                for n, c in sorted(counts.items())}
    return {"version": result["manifest"]["version"].removesuffix("-candidate"), "jira": JIRA, "per_name": per_name,
            "deviation": result["deviation"], "s7": s7_check(bundles, rules), "exif_unchecked": result["exif_unchecked"],
            "excluded": dict(sorted(Counter(e["reason"] for e in result["excluded"]).items())),
            "dev_sessions": len(result["dev_manifest"]["sessions"]), "dev_dropped_sessions": result["dev_dropped_sessions"]}


OUTPUT_NAMES = ("d5_candidate_manifest.json", "d5_dev_manifest.json", "d5_trainable_fingerprints.json", "d5_stats.json",
                "d5_excluded.jsonl")


def run_build(paths: dict, out_dir, rules: dict, rules_sha: str, version: str = D5_VERSION) -> dict:
    """`paths`에 `previous`(동결된 이전 D5 manifest)가 있으면 그 배정을 이어받는다. 입력 SHA는 모두 통계에 남긴다."""
    reject_sealed(out_dir, *paths.values())
    out_dir = Path(out_dir)
    for name in OUTPUT_NAMES:
        if (out_dir / name).exists():
            raise GuardError(INPUT_REJECTED, f"출력 경로가 이미 있다: {out_dir / name}")
    sessions = load_sessions(paths["sessions"])
    previous = json.loads(Path(paths["previous"]).read_text(encoding="utf-8")) if "previous" in paths else None
    result = build(sessions, load_consents(paths["consent"], paths["consent_text"]), read_jsonl(paths["photos"]),
                   read_jsonl(paths["review"]), rules, version, previous)
    st = stats(result, rules)
    st["inputs"] = {k: sha256_file(v) for k, v in sorted(paths.items())} | {"rules": rules_sha, "generator": sha256_file(__file__)}
    st["manifest_sha256"] = sha256_bytes(json_bytes(result["manifest"]))
    out_dir.mkdir(parents=True, exist_ok=True)
    outputs = zip(OUTPUT_NAMES, (json_bytes(result["manifest"]), json_bytes(result["dev_manifest"]),
                                 json_bytes(result["trainable_fingerprints"]), json_bytes(st), jsonl_bytes(result["excluded"])))
    for name, data in outputs:
        (out_dir / name).write_bytes(data)
    return st


# ----------------------------------------------------------------------------- CLI


def main(argv: list[str] | None = None) -> None:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument("--rules", default=str(rules_mod.DEFAULT_RULES))
    p.add_argument("--sessions", required=True, help="d5_sessions.jsonl")
    p.add_argument("--consent", required=True, help="d5_consent.jsonl")
    p.add_argument("--consent-text", required=True, help="승인된 동의 문구 파일")
    sub = p.add_subparsers(dest="cmd", required=True)
    d = sub.add_parser("declare")
    d.add_argument("--session-id", required=True)
    d.add_argument("--role", required=True)
    d.add_argument("--target-name")
    d.add_argument("--menu-name", action="append", default=[])
    d.add_argument("--photographer", required=True)
    d.add_argument("--consent-id", required=True)
    d.add_argument("--place-kind", required=True)
    d.add_argument("--captured-date", required=True)
    d.add_argument("--meal")
    d.add_argument("--place-permission-ref")
    i = sub.add_parser("ingest")
    i.add_argument("--session-id", required=True)
    i.add_argument("--out", required=True, help="D5 자료 루트(images/, photos.jsonl)")
    i.add_argument("photos", nargs="+")
    b = sub.add_parser("build")
    b.add_argument("--photos", required=True, help="photos.jsonl")
    b.add_argument("--review", required=True, help="L2 검수 d5_review.jsonl")
    b.add_argument("--out", required=True)
    b.add_argument("--version", default=D5_VERSION, help="d5-v<n>. 이전 manifest가 있으면 그보다 커야 한다")
    b.add_argument("--previous", help="동결된 이전 D5 manifest. 기존 묶음의 분할을 유지하고 새 묶음만 배정한다")
    args = p.parse_args(argv)
    rules = rules_mod.load(args.rules)
    if args.cmd == "declare":
        row = declare(args.sessions, args.consent, args.consent_text, {
            "session_id": args.session_id, "role": args.role, "target_name": args.target_name, "menu_names": args.menu_name,
            "photographer_id": args.photographer, "consent_id": args.consent_id, "place_kind": args.place_kind,
            "captured_date": args.captured_date, "meal": args.meal, "place_permission_ref": args.place_permission_ref}, datetime.now())  # noqa: DTZ005 선언 시각도 EXIF처럼 현지 시각
        print(json.dumps(row, ensure_ascii=False))
    elif args.cmd == "ingest":
        rows = ingest(args.sessions, args.consent, args.consent_text, args.session_id, args.photos, args.out, rules, date.today())  # noqa: DTZ011
        print(f"{len(rows)}장 수집: {args.session_id}")
    else:
        paths = {"sessions": args.sessions, "consent": args.consent, "consent_text": args.consent_text,
                 "photos": args.photos, "review": args.review} | ({"previous": args.previous} if args.previous else {})
        st = run_build(paths, args.out, rules, sha256_file(args.rules), args.version)
        print(json.dumps({k: st[k] for k in ("s7", "excluded", "manifest_sha256")}, ensure_ascii=False))


if __name__ == "__main__":
    sys.exit(run_cli(main))
