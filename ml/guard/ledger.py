"""실행 원장: 해시 사슬 JSONL(S15P31E101-428 플랜 2.4).

행마다 `prev_sha`(이전 행 bytes의 SHA256, 첫 행은 0 64개)를 넣는다. 추가만 하고 지우거나 고치지 않는다.
기록 전에 사슬 전체를 검사하고, 끊겼으면 코드 10으로 거부한다. 행은 키 정렬·공백 없는 JSON 한 줄이다.

위치는 실행 위치별 하나다. 서버 `~/runs/S15P31E101-427/ledger.jsonl`, 로컬 `plans/S15P31E101-427/ledger.jsonl`.
"""

from __future__ import annotations

import hashlib
import json
import os
import subprocess
import sys
import time
from contextlib import contextmanager
from datetime import datetime, timezone
from pathlib import Path
from typing import Iterator

from guard.exit_codes import INPUT_REJECTED, LEDGER_INTEGRITY, RESUME_REJECTED, GuardError

GENESIS = "0" * 64

# 플랜 2.4의 행 필드와 단계별 보조 필드. 모르는 키는 코드 2로 거부한다.
FIELDS = frozenset({
    "run_id", "jira", "stage", "started_at", "ended_at", "recorded_at", "command", "code_commit",
    "rules_sha", "rules_commit", "expected_rules_sha", "config_sha", "manifest_sha", "block_result_sha",
    "removed_count", "packages_sha", "pid", "pgid", "sid", "log_path", "gpu_seconds", "budget_stage",
    "timeout_seconds", "d6_access", "exit_code", "note",
    # epoch·재개
    "epoch", "ckpt_sha", "rng_sha", "resume_instruction",
    # 사람 승인 원문과 그 위치
    "approval_text", "approval_ref",
    # 차단·추출·G3
    "inputs", "output_path", "output_sha", "d6_photos_opened", "g3_record_sha", "filtered_manifest_sha",
    "known_near_matched", "ledger_rows", "ledger_head",
    # 기동·종료
    "leader_start", "signals", "remaining_pids", "result_sha", "command_exit",
    # 기동 때 인정한 차단 행의 규칙 SHA와 차단 키 투영 SHA(S15P31E101-480)
    "block_rules_sha", "block_keys_sha",
    # 실행 중 GPU1에서 발견한 자기 세션 PID(S15P31E101-512)
    "gpu1_own_pids",
})
REQUIRED = ("run_id", "stage")
RESUME_KEYS = ("ckpt_sha", "config_sha", "manifest_sha", "rng_sha", "packages_sha", "code_commit")


def now() -> str:
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


def encode(row: dict) -> bytes:
    return json.dumps(row, sort_keys=True, ensure_ascii=False, separators=(",", ":")).encode("utf-8")


class Ledger:
    def __init__(self, path: str | os.PathLike):
        self.path = Path(path)

    def rows(self) -> list[dict]:
        """사슬을 검사하고 행 목록을 돌려준다. 끊겼으면 코드 10."""
        if not self.path.exists():
            return []
        rows, prev = [], GENESIS
        for n, line in enumerate(self.path.read_bytes().split(b"\n"), 1):
            if not line:
                continue
            try:
                row = json.loads(line)
            except ValueError as e:
                raise GuardError(LEDGER_INTEGRITY, f"원장 {n}행을 읽지 못했다: {e}") from e
            if not isinstance(row, dict) or row.get("prev_sha") != prev:
                raise GuardError(LEDGER_INTEGRITY, f"원장 {n}행에서 해시 사슬이 끊겼다")
            if encode(row) != line:
                raise GuardError(LEDGER_INTEGRITY, f"원장 {n}행이 정규 형식이 아니다")
            rows.append(row)
            prev = hashlib.sha256(line).hexdigest()
        return rows

    @contextmanager
    def transaction(self) -> Iterator["Transaction"]:
        """원장 잠금 안에서 사슬을 검사한 행을 읽는다. 조건 확인과 추가를 같은 잠금 안에서 한다."""
        self.path.parent.mkdir(parents=True, exist_ok=True)
        with _locked(self.path):
            yield Transaction(self)

    def append(self, fields: dict) -> dict:
        with self.transaction() as tx:
            return tx.append(fields)

    def find(self, **match) -> list[dict]:
        return [r for r in self.rows() if all(r.get(k) == v for k, v in match.items())]

    def d6_access_count(self) -> int:
        return len(self.find(stage="d6_eval"))


class Transaction:
    def __init__(self, ledger: Ledger):
        self.ledger = ledger
        self.rows = ledger.rows()

    def head(self) -> tuple[int, str]:
        """행 수와 마지막 행 SHA. 원장 밖에 남겨 절단을 잡는 데 쓴다."""
        return len(self.rows), hashlib.sha256(encode(self.rows[-1])).hexdigest() if self.rows else GENESIS

    def append(self, fields: dict) -> dict:
        unknown = sorted(set(fields) - FIELDS)
        if unknown:
            raise GuardError(INPUT_REJECTED, f"원장에 모르는 필드: {unknown}")
        for key in REQUIRED:
            if not fields.get(key):
                raise GuardError(INPUT_REJECTED, f"원장 행에 {key}가 없다")
        row = {"recorded_at": now(), **fields, "prev_sha": self.head()[1]}
        with open(self.ledger.path, "ab") as f:
            f.write(encode(row) + b"\n")
            f.flush()
            os.fsync(f.fileno())
        self.rows.append(row)
        return row


def contains_head(rows: list[dict], count: int, head: str) -> bool:
    """원장이 원장 밖에 남긴 (행 수, 머리 SHA)를 포함하는가. 짧아지거나 고쳐졌으면 False."""
    if count == 0:
        return True
    return len(rows) >= count and hashlib.sha256(encode(rows[count - 1])).hexdigest() == head


def check_resume(ledger: Ledger, run_id: str, epoch: int, current: dict, instruction: str | None) -> dict:
    """epoch 행의 SHA가 모두 현재와 같고 사람 재개 지시 원문이 있을 때만 재개 행을 쓴다. 아니면 코드 8(T16)."""
    if not instruction or not instruction.strip():
        raise GuardError(RESUME_REJECTED, "사람 재개 지시 원문이 없다. 자동 재개하지 않는다")
    rows = ledger.find(run_id=run_id, stage="epoch", epoch=epoch)
    if not rows:
        raise GuardError(RESUME_REJECTED, f"{run_id} epoch {epoch} 원장 행이 없다")
    recorded = rows[-1]
    diff = [k for k in RESUME_KEYS if recorded.get(k) is None or recorded.get(k) != current.get(k)]
    if diff:
        raise GuardError(RESUME_REJECTED, f"재개 원장과 현재가 다르다: {diff}")
    return ledger.append({"run_id": run_id, "stage": "resume", "epoch": epoch, "resume_instruction": instruction,
                          **{k: current[k] for k in RESUME_KEYS}})


def code_commit(cwd: Path = Path(__file__).parent) -> str:
    """가드 코드가 있는 저장소의 HEAD 커밋. 작업 트리의 미커밋 변경은 반영하지 않는다."""
    try:
        return subprocess.run(["git", "-C", str(cwd), "rev-parse", "HEAD"], check=True, capture_output=True,
                              text=True).stdout.strip()
    except (OSError, subprocess.CalledProcessError) as e:
        raise GuardError(INPUT_REJECTED, f"코드 커밋을 읽지 못했다: {e}") from e


def packages_sha() -> str:
    """설치된 패키지 목록(`name==version` 정렬)의 SHA256."""
    from importlib import metadata

    names = sorted({f"{d.metadata['Name'].lower()}=={d.version}" for d in metadata.distributions() if d.metadata["Name"]})
    return hashlib.sha256("\n".join(names).encode()).hexdigest()


@contextmanager
def _locked(path: Path, timeout: float = 30.0) -> Iterator[None]:
    """원장 옆 잠금 파일에 OS 잠금을 걸어 동시 추가를 막는다. 프로세스가 죽으면 OS가 잠금을 푼다."""
    lock_path = path.with_name(path.name + ".lock")
    with open(lock_path, "a+b") as f:
        deadline = time.monotonic() + timeout
        while True:
            try:
                if sys.platform == "win32":
                    import msvcrt

                    f.seek(0)
                    msvcrt.locking(f.fileno(), msvcrt.LK_NBLCK, 1)
                else:
                    import fcntl

                    fcntl.flock(f.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
                break
            except OSError:
                if time.monotonic() > deadline:
                    raise GuardError(LEDGER_INTEGRITY, f"원장 잠금을 {timeout}초 안에 얻지 못했다: {lock_path}")
                time.sleep(0.05)
        try:
            yield
        finally:
            if sys.platform == "win32":
                import msvcrt

                f.seek(0)
                msvcrt.locking(f.fileno(), msvcrt.LK_UNLCK, 1)
            else:
                import fcntl

                fcntl.flock(f.fileno(), fcntl.LOCK_UN)
