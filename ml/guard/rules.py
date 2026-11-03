"""`g2-rules.json` 읽기, 스키마 검사, 커밋된 기대 SHA 대조(S15P31E101-428 플랜 2.3).

규칙 파일은 결과를 보기 전에 고정한다. 도구는 실행 때 git에 커밋된 blob과 작업 파일을 대조하고,
다르면 코드 3으로 거부한다. 늦게 정해지는 항목(`w10`·`crop_rule`·`sim_table`)은 빈 슬롯이며,
빈 슬롯을 쓰는 도구는 코드 2로 거부한다. 새 버전은 `supersedes`에 이전 버전 파일의 SHA256을 적는다.

    python -m guard.rules check [--rules ml/guard/g2-rules.json] [--ledger <원장>] [--rev HEAD]
"""

from __future__ import annotations

import argparse
import hashlib
import json
import subprocess
import sys
from pathlib import Path
from typing import Any

from guard.exit_codes import INPUT_REJECTED, RULES_SHA_MISMATCH, GuardError, run_cli

DEFAULT_RULES = Path(__file__).with_name("g2-rules.json")

REQUIRED_KEYS = frozenset({
    "version", "supersedes", "changed_after_results", "fingerprint", "d6", "dev_block", "known_near",
    "block_policy", "diagnosis", "selection", "judgement", "stops", "gpu_budget", "w08_1", "w10",
    "crop_rule", "sim_table", "g3_approvers",
})
# 값이 null이어도 되는 키. 나머지는 v1부터 채운다.
LATE_SLOTS = frozenset({"w10", "crop_rule", "sim_table"})
# 차단기 판정과 동결 유효성을 정하는 항목(S15P31E101-480 Q-480-1·2). 값이 모두 같은 이전 버전의 차단 행은 현재 규칙에서도
# 같은 판정이므로 GPU 실행기가 인정한다. 규칙 파일이 목록을 줄여 비교를 피하지 못하도록 코드 상수로 둔다.
BLOCK_KEYS = (("fingerprint",), ("d6",), ("dev_block",), ("known_near",), ("block_policy",), ("stops", "S1"))


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: str | Path) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def validate(rules: Any) -> dict:
    """스키마 검사. 모르는 키와 빠진 필수 키를 모두 거부한다(T38)."""
    if not isinstance(rules, dict):
        raise GuardError(INPUT_REJECTED, "규칙 파일 최상위가 객체가 아니다")
    unknown = sorted(set(rules) - REQUIRED_KEYS)
    missing = sorted(REQUIRED_KEYS - set(rules))
    if unknown:
        raise GuardError(INPUT_REJECTED, f"모르는 키: {unknown}")
    if missing:
        raise GuardError(INPUT_REJECTED, f"빠진 필수 키: {missing}")
    if type(rules["version"]) is not int or rules["version"] < 1:
        raise GuardError(INPUT_REJECTED, "version은 1 이상의 정수다")
    if rules["version"] == 1 and rules["supersedes"] is not None:
        raise GuardError(INPUT_REJECTED, "v1의 supersedes는 null이다")
    if rules["version"] > 1 and not _is_sha(rules["supersedes"]):
        raise GuardError(INPUT_REJECTED, "v2 이상은 supersedes에 이전 버전 SHA256을 적는다")
    if type(rules["changed_after_results"]) is not bool:
        raise GuardError(INPUT_REJECTED, "changed_after_results는 bool이다")
    for key in REQUIRED_KEYS - LATE_SLOTS - {"supersedes"}:
        if rules[key] is None:
            raise GuardError(INPUT_REJECTED, f"{key}는 빈 값일 수 없다")
    approvers = rules["g3_approvers"]
    if not isinstance(approvers, list) or not approvers or not all(isinstance(a, str) and a.strip() for a in approvers):
        raise GuardError(INPUT_REJECTED, "g3_approvers는 비어 있지 않은 이름 목록이다")
    return rules


def load(path: str | Path = DEFAULT_RULES) -> dict:
    try:
        rules = json.loads(Path(path).read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        raise GuardError(INPUT_REJECTED, f"규칙 파일을 읽지 못했다: {e}") from e
    return validate(rules)


def require(rules: dict, *keys: str) -> Any:
    """빈 슬롯을 쓰려는 호출을 코드 2로 거부한다. `require(rules, "d6", "extract_sha256")`."""
    value: Any = rules
    for key in keys:
        if not isinstance(value, dict) or key not in value:
            raise GuardError(INPUT_REJECTED, f"규칙 항목이 없다: {'.'.join(keys)}")
        value = value[key]
    if value is None or value == "" or value == [] or value == {}:
        raise GuardError(INPUT_REJECTED, f"규칙 슬롯이 비어 있다: {'.'.join(keys)}. 해당 업무가 새 버전으로 채운 뒤 쓴다")
    return value


def block_keys(rules: dict) -> dict:
    """차단 키 값만 담은 투영. 키는 `stops.S1`처럼 점으로 잇고, 없는 항목은 null이다."""
    out = {}
    for path in BLOCK_KEYS:
        value: Any = rules
        for key in path:
            value = value.get(key) if isinstance(value, dict) else None
        out[".".join(path)] = value
    return out


def block_keys_sha(rules: dict) -> str:
    """차단 키 투영의 SHA256. 키 정렬·공백 없는 JSON(원장 행과 같은 직렬화)이다."""
    return sha256_bytes(json.dumps(block_keys(rules), sort_keys=True, ensure_ascii=False, separators=(",", ":")).encode("utf-8"))


def block_keys_diff(old: dict, new: dict) -> list[str]:
    """두 규칙 문서에서 값이 다른 차단 키 이름. 거부 메시지용이다. 인정 판단은 `block_keys_sha` 동등으로 한다.
    파이썬 값 비교라 `4`와 `4.0`을 같다고 보므로, SHA가 다른데 이 목록이 비면 직렬화만 다른 것이다."""
    a, b = block_keys(old), block_keys(new)
    return [k for k in a if a[k] != b[k]]


def verify_chain(new_rules: dict, previous_path: str | Path) -> None:
    """새 버전의 supersedes가 이전 버전 파일의 SHA와 같은지 본다(T39)."""
    previous = load(previous_path)
    if new_rules["version"] != previous["version"] + 1:
        raise GuardError(RULES_SHA_MISMATCH, f"버전이 이어지지 않는다: {previous['version']} → {new_rules['version']}")
    actual = sha256_file(previous_path)
    if new_rules["supersedes"] != actual:
        raise GuardError(RULES_SHA_MISMATCH, f"supersedes {new_rules['supersedes']}가 이전 버전 SHA {actual}와 다르다")


def committed_sha(path: str | Path, rev: str = "HEAD") -> tuple[str, str]:
    """`rev`에 커밋된 같은 경로 blob의 SHA256과 커밋 SHA를 돌려준다. 커밋되지 않았으면 코드 3."""
    path = Path(path).resolve()
    try:
        top = _git(path.parent, "rev-parse", "--show-toplevel").decode().strip()
        commit = _git(path.parent, "rev-parse", "--verify", f"{rev}^{{commit}}").decode().strip()
        rel = path.relative_to(Path(top).resolve()).as_posix()
        blob = _git(path.parent, "show", f"{commit}:{rel}")
    except (subprocess.CalledProcessError, ValueError, OSError) as e:
        raise GuardError(RULES_SHA_MISMATCH, f"커밋된 규칙 파일을 찾지 못했다({rev}): {e}") from e
    return sha256_bytes(blob), commit


def committed_history(path: str | Path, rev: str = "HEAD") -> list[tuple[str, str, dict | None]]:
    """`rev`까지 같은 경로에 커밋된 blob 목록 (커밋, SHA256, 내용). 최신이 먼저다."""
    path = Path(path).resolve()
    try:
        top = _git(path.parent, "rev-parse", "--show-toplevel").decode().strip()
        rel = path.relative_to(Path(top).resolve()).as_posix()
        commits = _git(Path(top), "log", "--format=%H", rev, "--", rel).decode().split()
        out = []
        for commit in commits:
            try:
                blob = _git(path.parent, "show", f"{commit}:{rel}")
            except subprocess.CalledProcessError:
                continue  # 그 커밋에서 지워진 경우
            try:
                doc = json.loads(blob.decode("utf-8"))
            except ValueError:
                doc = None
            out.append((commit, sha256_bytes(blob), doc if isinstance(doc, dict) else None))
    except (subprocess.CalledProcessError, ValueError, OSError) as e:
        raise GuardError(RULES_SHA_MISMATCH, f"규칙 파일 이력을 읽지 못했다({rev}): {e}") from e
    return out


def chain_of(rules: dict, actual: str, history: list[tuple[str, str, dict | None]]) -> list[str]:
    """현재 버전에서 v1까지 supersedes 사슬의 SHA 목록(현재 포함). 사슬이 끊기거나, 버전을 올리지 않고
    바꾼 커밋이 이력에 있으면 코드 3(U3: 결과를 본 뒤 로컬 커밋으로 규칙을 바꾸는 경로를 막는다)."""
    by_sha = {sha: doc for _, sha, doc in history if doc is not None}
    for _, sha, doc in history:
        if sha != actual and doc is not None and type(doc.get("version")) is int and doc["version"] >= rules["version"]:
            raise GuardError(RULES_SHA_MISMATCH,
                             f"이력에 버전 {doc['version']}인 다른 규칙 파일({sha})이 있다. 바꾸려면 version을 올리고 supersedes를 적는다")
    chain, doc, sha = [actual], rules, actual
    while doc["version"] > 1:
        previous = by_sha.get(doc["supersedes"])
        if previous is None or previous.get("version") != doc["version"] - 1:
            raise GuardError(RULES_SHA_MISMATCH, f"v{doc['version']}의 supersedes {doc['supersedes']}가 커밋된 v{doc['version'] - 1}이 아니다")
        sha, doc = doc["supersedes"], previous
        chain.append(sha)
    return chain


def check(path: str | Path = DEFAULT_RULES, ledger=None, rev: str = "HEAD", run_id: str | None = None) -> dict:
    """규칙 파일을 읽고 커밋된 기대 SHA, 버전 사슬, 원장의 이전 규칙 SHA와 대조한다. 어긋나면 원장에 적고 코드 3(T10·T39).
    반환값의 `chain`은 현재에서 v1까지 (SHA, 문서) 목록이다. GPU 실행기가 이전 버전 차단 행을 인정할 때 쓴다(480)."""
    rules = load(path)
    actual = sha256_file(path)
    expected = commit = None

    def fail(e: GuardError) -> None:
        if ledger is not None:
            ledger.append({"run_id": run_id or "rules-check", "stage": "rules_check", "rules_sha": actual,
                           "expected_rules_sha": expected, "rules_commit": commit, "exit_code": e.code, "note": str(e)})
        raise e

    try:
        expected, commit = committed_sha(path, rev)
        if actual != expected:
            raise GuardError(RULES_SHA_MISMATCH, f"규칙 파일 SHA {actual}가 커밋 {commit}의 기대값 {expected}와 다르다")
        history = committed_history(path, rev)
        chain = chain_of(rules, actual, history)
        if ledger is not None:
            used = [r["rules_sha"] for r in ledger.rows() if r.get("rules_sha") and r.get("exit_code") == 0]
            if used and used[-1] not in chain:
                raise GuardError(RULES_SHA_MISMATCH, f"원장의 마지막 규칙 SHA {used[-1]}가 현재 규칙의 버전 사슬에 없다")
    except GuardError as e:
        fail(e)
    docs = {sha: doc for _, sha, doc in history if doc is not None}
    docs[actual] = rules
    return {"rules": rules, "rules_sha": actual, "rules_commit": commit, "chain": [(sha, docs[sha]) for sha in chain]}


def _git(cwd: Path, *args: str) -> bytes:
    return subprocess.run(["git", "-C", str(cwd), *args], check=True, capture_output=True).stdout


def _is_sha(value: Any) -> bool:
    return isinstance(value, str) and len(value) == 64 and all(c in "0123456789abcdef" for c in value)


def main(argv: list[str] | None = None) -> None:
    from guard.ledger import Ledger

    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    sub = parser.add_subparsers(dest="cmd", required=True)
    c = sub.add_parser("check")
    c.add_argument("--rules", default=str(DEFAULT_RULES))
    c.add_argument("--ledger")
    c.add_argument("--rev", default="HEAD")
    args = parser.parse_args(argv)
    ledger = Ledger(args.ledger) if args.ledger else None
    info = check(args.rules, ledger=ledger, rev=args.rev)
    print(json.dumps({"rules_sha": info["rules_sha"], "rules_commit": info["rules_commit"]}))


if __name__ == "__main__":
    sys.exit(run_cli(main))
