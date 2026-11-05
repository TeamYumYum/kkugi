"""GPU 실행기 가드(S15P31E101-428 플랜 2.8, 427 플랜 2.9). 서버(Linux) 전용이다.

`start`는 다음을 모두 확인한 뒤에만 명령을 기동한다. 하나라도 어긋나면 기동하지 않는다.

1. 입력·로그·원장 경로가 봉인 경로가 아니다(코드 2). 실행 ID는 영문·숫자·`._-`만 쓰고, 로그 경로는 새 파일이다(코드 2).
2. `CUDA_VISIBLE_DEVICES`가 정확히 `0`이다(코드 7).
3. 규칙 파일 SHA가 커밋된 기대값이고 버전 사슬이 이어진다(코드 3, CLI에서 `rules.check`).
4. manifest SHA가 동결 기록과 같고, 원장에 그 manifest를 검사해 통과한 차단 행이 있다(코드 4). 행의 규칙은 현재 규칙이거나,
   현재 버전 사슬 안에서 차단 키(`rules.BLOCK_KEYS`) 값이 모두 현재와 같은 이전 버전이다. 동결 기록의 규칙 SHA도 그 행과
   같아야 한다(S15P31E101-480). 그 행의 제거 수가 1 이상이면, 걸린 묶음이 manifest에 남아 있다는 뜻이므로 코드 5다(U1).
   학습은 차단기가 출력한 제거 뒤 manifest로 하고, 그 manifest를 차단기에 다시 넣어 제거 수 0인 행을 만든 뒤 동결한다.
5. `nvidia-smi`로 GPU0이 있고 GPU0에 다른 계산 작업이 없다(코드 7). GPU1은 다른 팀 몫이라 그 작업은 보지 않는다
   (S15P31E101-512). 기동한 명령은 환경을 바꾸지 않는 한 2의 강제로 GPU0만 본다. 바꾼 경우는 실행 중 `status`의
   `gpu1_own_pids`로만 사후에 드러난다. 서버 두 GPU가 같은 모델이라 CUDA 장치 순서와 `nvidia-smi` 번호가 같다고 전제한다.
6. 원장에 끝나지 않은 GPU 작업이 없다. GPU0은 단일 순차 큐다(코드 7).
7. 원장의 GPU 시간 합계가 단계 상한이나 전체 상한의 80%를 넘었으면 사람 승인 원문이 있다(코드 7).
   요청한 벽시계 상한은 단계의 실행당 상한 이하다(코드 2).

4·6·7의 검사와 기동, 기동 행 기록은 한 원장 잠금 안에서 한다(U8). 기동 행에는 코드 커밋, 설정 SHA, 패키지 목록 SHA,
세션 리더의 시작 시각, 인정한 차단 행의 규칙 SHA(`block_rules_sha`)와 차단 키 투영 SHA(`block_keys_sha`)를 함께 적는다(U5·U10·480).

기동은 새 세션(`setsid`)에서 `nohup sh -c 'timeout --kill-after=30 <상한> <명령>; echo GUARD_EXIT <실행 ID> ...'`이다.
GNU `timeout`은 자기 프로세스 그룹을 따로 만든다. 그래서 종료 대상은 기동 때 만든 세션(sid = 기록한 PGID)에 속한
프로세스 그룹들이다. 세션 리더의 시작 시각이 기록과 다르면 PID가 재사용된 것이므로 자기 세션으로 보지 않는다.
`start` 자체는 기동 직후 반환하므로 jrun 900초 안에 끝난다.

`status`는 프로세스와 로그의 자기 실행 ID 종료 표시로 상태를 판정한다. 접속 끊김이나 종료 표시 없는 소멸을 완료나 실패로
보지 않는다. 실행 중이면 GPU1 계산 작업 PID와 자기 세션 PID의 교집합(`gpu1_own_pids`)을 응답에 넣고, 비어 있지 않으면
원장에 `gpu_check` 행으로 남긴다. 다른 팀 PID는 기록하지 않고, 종료는 사람이 정한다(512 Q-512-1 B).
벽시계 초과(코드 9)는 `timeout`의 124와, 경과 시간이 상한 이상인 137로만 판정한다(U13). 명령 자체의 종료 상태는
`command_exit`에 따로 적고, `exit_code`는 정상 0, 벽시계 초과 9, 그 밖의 실패는 null이다.
`stop`은 자기 세션의 그룹에만 SIGTERM, 30초 뒤 SIGKILL을 보내고 사라졌는지 확인한다.
`close`는 종료 표시 없이 사라진 실행을 사람 승인 원문과 함께 닫는다(U6). GPU 시간은 시작부터 닫은 시각까지로 적는다.

    python -m guard.gpu_launch start --run-id R --budget-stage S4 --timeout-seconds 14400 --manifest M \\
        --frozen-record F --config C --ledger L --log LOG [--approval-text "..."] -- python train.py ...
    python -m guard.gpu_launch status --run-id R --ledger L [--result <결과 파일>]
    python -m guard.gpu_launch stop --run-id R --ledger L
    python -m guard.gpu_launch close --run-id R --ledger L --approval-text "..."
"""

from __future__ import annotations

import argparse
import json
import os
import re
import signal
import subprocess
import sys
import time
from datetime import datetime
from pathlib import Path
from typing import Callable

from guard import rules as rules_mod
from guard.exit_codes import (BLOCK_RESIDUAL, GPU_ENV_REJECTED, INPUT_PIN_MISMATCH, INPUT_REJECTED, WALLCLOCK_TIMEOUT,
                              GuardError, run_cli)
from guard.ledger import Ledger, code_commit, now, packages_sha
from guard.paths import reject_sealed
from guard.rules import sha256_file

KILL_AFTER_SECONDS = 30
RUN_ID = re.compile(r"^[A-Za-z0-9._-]+$")
EXIT_MARK = re.compile(r"^GUARD_EXIT (\S+) (\d+) (\d+)$", re.MULTILINE)
WRAPPER = ('rid=$1; shift; timeout --kill-after={kill} {limit} "$@"; rc=$?; '
           'echo "GUARD_EXIT $rid $rc $(date +%s)"')


def check_cuda_env(env: dict) -> None:
    value = env.get("CUDA_VISIBLE_DEVICES")
    if value != "0":
        raise GuardError(GPU_ENV_REJECTED, f"CUDA_VISIBLE_DEVICES가 정확히 0이 아니다: {value!r}")


def run_smi(args: list[str]) -> str:
    try:
        return subprocess.run(["nvidia-smi", *args], check=True, capture_output=True, text=True, timeout=60).stdout
    except (OSError, subprocess.SubprocessError) as e:
        raise GuardError(GPU_ENV_REJECTED, f"nvidia-smi로 GPU 상태를 확인하지 못했다: {e}") from e


def gpu_pids(smi: Callable[[list[str]], str] = run_smi) -> dict[int, set[int]]:
    """GPU 번호별 계산 작업 PID. 읽을 수 없는 행(`[N/A]`, 권한 문구, 헤더, 열 수 다름)은 코드 7이다(512 U1)."""
    def rows(args: list[str]) -> list[tuple[str, str]]:
        out = []
        for line in smi(args).splitlines():
            if not line.strip():
                continue
            parts = [x.strip() for x in line.split(",")]
            if len(parts) != 2:
                raise GuardError(GPU_ENV_REJECTED, f"nvidia-smi 출력을 읽지 못했다: {line.strip()!r}")
            out.append((parts[0], parts[1]))
        return out

    try:
        uuid_index = {uuid: int(index) for index, uuid in rows(["--query-gpu=index,uuid", "--format=csv,noheader"])}
        used: dict[int, set[int]] = {i: set() for i in uuid_index.values()}
        for uuid, pid in rows(["--query-compute-apps=gpu_uuid,pid", "--format=csv,noheader"]):
            used.setdefault(uuid_index.get(uuid, -1), set()).add(int(pid))
    except ValueError as e:
        raise GuardError(GPU_ENV_REJECTED, f"nvidia-smi 출력을 읽지 못했다: {e}") from e
    return used


def check_gpus(smi: Callable[[list[str]], str] = run_smi) -> None:
    """GPU0만 검사한다. GPU1과 목록에 없는 UUID의 작업은 판정에 쓰지 않는다(S15P31E101-512)."""
    used = gpu_pids(smi)
    if 0 not in used:
        raise GuardError(GPU_ENV_REJECTED, "GPU0을 찾지 못했다")
    if used.get(0):
        raise GuardError(GPU_ENV_REJECTED, f"GPU0에 다른 작업이 있다: PID {sorted(used[0])}")


def open_runs(rows: list[dict]) -> list[str]:
    ended = {r["run_id"] for r in rows if r["stage"] == "gpu_end"}
    return sorted({r["run_id"] for r in rows if r["stage"] == "gpu_start"} - ended)


def check_queue(rows: list[dict]) -> None:
    busy = open_runs(rows)
    if busy:
        raise GuardError(GPU_ENV_REJECTED, f"GPU0 큐에 끝나지 않은 작업이 있다: {busy}")


def check_budget(rows: list[dict], rules: dict, budget_stage: str, timeout_seconds: int, approval_text: str | None) -> dict:
    budget = rules_mod.require(rules, "gpu_budget")
    stage = budget["stages"].get(budget_stage)
    if stage is None:
        raise GuardError(INPUT_REJECTED, f"GPU 상한이 없는 단계다: {budget_stage}")
    if type(timeout_seconds) is not int or not 0 < timeout_seconds <= stage["run_minutes"] * 60:
        raise GuardError(INPUT_REJECTED, f"벽시계 상한 {timeout_seconds}초가 {budget_stage} 실행당 상한 {stage['run_minutes']}분을 넘는다")
    ends = [r for r in rows if r["stage"] == "gpu_end"]
    used_total = sum(int(r.get("gpu_seconds") or 0) for r in ends)
    used_stage = sum(int(r.get("gpu_seconds") or 0) for r in ends if r.get("budget_stage") == budget_stage)
    ratio = int(budget["report_permille"])
    over = (1000 * used_total > ratio * budget["total_minutes"] * 60
            or 1000 * used_stage > ratio * stage["total_minutes"] * 60)
    if over and not (approval_text and approval_text.strip()):
        raise GuardError(GPU_ENV_REJECTED, f"GPU 시간이 상한의 {ratio / 10:g}%를 넘었다(합계 {used_total}초, {budget_stage} {used_stage}초). 사람 승인 원문이 필요하다")
    return {"used_total_seconds": used_total, "used_stage_seconds": used_stage, "over_report_ratio": over}


def check_frozen(rows: list[dict], manifest_path: str | Path, frozen_record_path: str | Path, rules_sha: str,
                 chain: list[tuple[str, dict]] | None = None, rules: dict | None = None) -> dict:
    """manifest가 동결 기록과 같고, 제거 수 0으로 통과한 차단 행이 있는지 본다(T32, U1).

    차단 행의 규칙은 현재 규칙(`rules_sha`)이거나, 현재 버전 사슬(`chain`, `rules.check`의 반환값) 안에서 차단 키 값이 모두
    현재와 같은 이전 버전이어야 한다(S15P31E101-480). 차단 입력은 규칙에 SHA로 고정되므로 그 행은 현재 규칙으로 다시 검사해도
    같은 판정이다. 사슬이 없으면 현재 규칙 SHA의 행만 받는다. 동결 기록의 `rules_sha256`은 그 행의 규칙 SHA와 같아야 한다."""
    try:
        record = json.loads(Path(frozen_record_path).read_text(encoding="utf-8"))
        expected_manifest, expected_block = record["manifest_sha256"], record["block_result_sha256"]
    except (OSError, ValueError, KeyError, TypeError) as e:
        raise GuardError(INPUT_REJECTED, f"동결 기록을 읽지 못했다: {e}") from e
    actual = sha256_file(manifest_path)
    if actual != expected_manifest:
        raise GuardError(INPUT_PIN_MISMATCH, f"manifest SHA {actual}가 동결 기록 {expected_manifest}와 다르다")
    passed = [r for r in rows if r["stage"] == "block_check" and r.get("manifest_sha") == actual
              and r.get("block_result_sha") == expected_block and r.get("exit_code") == 0]
    if not passed:
        raise GuardError(INPUT_PIN_MISMATCH, "원장에 이 manifest의 통과한 차단 검사 행이 없다")
    row = passed[-1]
    row_rules = row.get("rules_sha")
    if record.get("rules_sha256") != row_rules:
        raise GuardError(INPUT_PIN_MISMATCH, f"동결 기록의 규칙 SHA {record.get('rules_sha256')}가 차단 검사 행의 규칙 SHA {row_rules}와 다르다")
    docs = dict(chain or [])
    current = docs.get(rules_sha, rules)
    if row_rules != rules_sha:
        if row_rules not in docs:
            raise GuardError(INPUT_PIN_MISMATCH, f"차단 검사 행의 규칙 SHA {row_rules}가 현재 규칙 {rules_sha}의 버전 사슬에 없다. 다시 검사한다")
        if current is None or rules_mod.block_keys_sha(docs[row_rules]) != rules_mod.block_keys_sha(current):
            changed = rules_mod.block_keys_diff(docs[row_rules], current or {})
            raise GuardError(INPUT_PIN_MISMATCH, f"차단 검사 행의 규칙 {row_rules}와 현재 규칙 {rules_sha}의 차단 키가 다르다: "
                                                 f"{changed}. 다시 검사한다")
    if row.get("removed_count") != 0:
        raise GuardError(BLOCK_RESIDUAL, f"이 manifest는 차단에서 묶음 {row.get('removed_count')}개가 걸렸다. "
                                         "제거 뒤 manifest를 다시 검사해 제거 수 0으로 동결한다")
    out = {"manifest_sha": actual, "block_result_sha": expected_block, "block_rules_sha": row_rules}
    if current is not None:
        out["block_keys_sha"] = rules_mod.block_keys_sha(current)
    return out


def proc_starttime(pid: int) -> int | None:
    """/proc/<pid>/stat의 시작 시각(부팅 뒤 클록 틱). 없으면 None."""
    try:
        stat = Path(f"/proc/{pid}/stat").read_text()
    except OSError:
        return None
    return int(stat[stat.rindex(")") + 2:].split()[19])


def session_processes(sid: int) -> dict[int, int]:
    """세션 sid에 속한 살아 있는(좀비 제외) 프로세스의 {pid: pgid}. /proc에서 읽는다."""
    out = {}
    for entry in Path("/proc").iterdir():
        if not entry.name.isdigit():
            continue
        try:
            stat = (entry / "stat").read_text()
        except OSError:
            continue
        fields = stat[stat.rindex(")") + 2:].split()
        state, pgid, session = fields[0], int(fields[2]), int(fields[3])
        if session == sid and state != "Z":
            out[int(entry.name)] = pgid
    return out


def own_session_processes(started: dict) -> dict[int, int]:
    """기동 행의 세션에 남은 프로세스. 세션 리더 PID가 다른 시작 시각으로 살아 있으면 재사용이므로 비어 있다(U5)."""
    sid = int(started["sid"])
    leader = proc_starttime(sid)
    if leader is not None and leader != started.get("leader_start"):
        return {}
    return session_processes(sid)


def launch(run_id: str, command: list[str], timeout_seconds: int, log_path: str | Path, ledger,
           fields: dict | None = None, kill_after: int = KILL_AFTER_SECONDS, env: dict | None = None) -> dict:
    """새 세션에서 명령을 기동하고 원장(또는 열린 트랜잭션)에 PID·PGID·리더 시작 시각·로그를 쓴다. 기동 직후 반환한다."""
    if os.name != "posix":
        raise GuardError(INPUT_REJECTED, "GPU 실행기는 Linux 서버 전용이다")
    if not command:
        raise GuardError(INPUT_REJECTED, "실행할 명령이 없다")
    if not RUN_ID.match(run_id):
        raise GuardError(INPUT_REJECTED, f"실행 ID는 영문·숫자·._-만 쓴다: {run_id!r}")
    Path(log_path).parent.mkdir(parents=True, exist_ok=True)
    script = WRAPPER.format(kill=int(kill_after), limit=int(timeout_seconds))
    try:
        log = open(log_path, "xb")
    except FileExistsError as e:
        raise GuardError(INPUT_REJECTED, f"로그 경로가 이미 있다. 실행마다 새 로그를 쓴다: {log_path}") from e
    with log:
        proc = subprocess.Popen(["nohup", "sh", "-c", script, "guard", run_id, *command], stdin=subprocess.DEVNULL,
                                stdout=log, stderr=subprocess.STDOUT, start_new_session=True, close_fds=True, env=env)
    pgid = os.getpgid(proc.pid)
    return ledger.append({"run_id": run_id, "stage": "gpu_start", "started_at": now(), "command": command, "pid": proc.pid,
                          "pgid": pgid, "sid": os.getsid(proc.pid), "leader_start": proc_starttime(proc.pid),
                          "log_path": str(log_path), "timeout_seconds": int(timeout_seconds), **(fields or {})})


def start(run_id: str, command: list[str], budget_stage: str, timeout_seconds: int, manifest_path, frozen_record_path,
          log_path, ledger: Ledger, rules_info: dict, config_path, env: dict | None = None, approval_text: str | None = None,
          smi: Callable[[list[str]], str] = run_smi, launcher: Callable[..., dict] = launch) -> dict:
    env = dict(os.environ) if env is None else env
    reject_sealed(manifest_path, frozen_record_path, log_path, ledger.path, config_path)
    check_cuda_env(env)
    if not Path(config_path).is_file():
        raise GuardError(INPUT_REJECTED, f"설정 파일이 없다: {config_path}")
    fields = {"budget_stage": budget_stage, "rules_sha": rules_info["rules_sha"], "rules_commit": rules_info["rules_commit"],
              "code_commit": code_commit(), "config_sha": sha256_file(config_path), "packages_sha": packages_sha()}
    with ledger.transaction() as tx:
        fields.update(check_frozen(tx.rows, manifest_path, frozen_record_path, rules_info["rules_sha"],
                                   rules_info.get("chain"), rules_info["rules"]))
        check_gpus(smi)
        check_queue(tx.rows)
        budget = check_budget(tx.rows, rules_info["rules"], budget_stage, timeout_seconds, approval_text)
        if budget["over_report_ratio"]:
            fields["approval_text"] = approval_text
        return launcher(run_id, command, timeout_seconds, log_path, tx, fields, env=env)


def _start_row(rows: list[dict], run_id: str) -> dict:
    found = [r for r in rows if r["run_id"] == run_id and r["stage"] == "gpu_start"]
    if not found:
        raise GuardError(INPUT_REJECTED, f"원장에 {run_id} 기동 행이 없다")
    return found[-1]


def _end_row(rows: list[dict], run_id: str) -> dict | None:
    found = [r for r in rows if r["run_id"] == run_id and r["stage"] == "gpu_end"]
    return found[-1] if found else None


def _epoch(iso: str) -> int:
    return int(datetime.fromisoformat(iso).timestamp())


def classify(raw: int, elapsed: int, timeout_seconds: int) -> int | None:
    """명령 종료 상태를 가드 코드로 바꾼다. 벽시계 초과는 124, 또는 경과가 상한 이상인 137뿐이다(U13)."""
    if raw == 124 or (raw == 128 + 9 and elapsed >= timeout_seconds):
        return WALLCLOCK_TIMEOUT
    return 0 if raw == 0 else None


def status(ledger: Ledger, run_id: str, result_path: str | Path | None = None,
           smi: Callable[[list[str]], str] | None = None) -> dict:
    # nvidia-smi(최대 60초)는 원장 잠금 밖에서 읽는다. 잠금 안에서는 세션 판정·교집합·행 추가만 한다(512 U3).
    gpu1, smi_error = None, None
    if smi is not None:
        try:
            gpu1 = gpu_pids(smi).get(1, set())
        except GuardError as e:
            smi_error = str(e)
    with ledger.transaction() as tx:
        started = _start_row(tx.rows, run_id)
        ended = _end_row(tx.rows, run_id)
        if ended:
            return {"state": "ended", "exit_code": ended.get("exit_code"), "row": ended}
        procs = own_session_processes(started)
        if procs:
            result = {"state": "running", "pgid": started["pgid"]}
            if smi_error is not None:
                return {**result, "gpu1_check_error": smi_error}
            if gpu1 is None:
                return result
            own = sorted(gpu1 & set(procs))
            result["gpu1_own_pids"] = own
            if own:
                result["row"] = tx.append({"run_id": run_id, "stage": "gpu_check", "pgid": started["pgid"],
                                           "gpu1_own_pids": own, "note": "자기 세션 프로세스가 GPU1에 있다"})
            return result
        log = Path(started["log_path"])
        text = log.read_text(encoding="utf-8", errors="replace") if log.exists() else ""
        marks = [m for m in EXIT_MARK.findall(text) if m[0] == run_id]
        if not marks:
            return {"state": "unknown", "note": "프로세스가 없고 로그에 이 실행의 종료 표시가 없다. 완료나 실패로 추정하지 않는다"}
        raw, end_epoch = int(marks[-1][1]), int(marks[-1][2])
        elapsed = max(0, end_epoch - _epoch(started["started_at"]))
        code = classify(raw, elapsed, int(started["timeout_seconds"]))
        fields = {"run_id": run_id, "stage": "gpu_end", "ended_at": now(), "exit_code": code, "command_exit": raw,
                  "gpu_seconds": elapsed, "budget_stage": started.get("budget_stage"), "pgid": started["pgid"],
                  "note": "timeout 상한 초과" if code == WALLCLOCK_TIMEOUT else ("정상 종료" if code == 0 else "명령 실패")}
        if result_path is not None and Path(result_path).is_file():
            fields["result_sha"] = sha256_file(result_path)
        row = tx.append(fields)
    return {"state": "ended", "exit_code": code, "command_exit": raw, "row": row}


def stop(ledger: Ledger, run_id: str, grace_seconds: float = KILL_AFTER_SECONDS,
         smi: Callable[[list[str]], str] | None = None) -> dict:
    """자기 세션의 프로세스 그룹에만 SIGTERM, grace 뒤 SIGKILL을 보내고 사라졌는지 확인한다."""
    rows = ledger.rows()
    started = _start_row(rows, run_id)
    ended = _end_row(rows, run_id)
    if ended:
        return {"state": "ended", "row": ended}
    sid, pgid = int(started["sid"]), int(started["pgid"])
    if pgid <= 1 or sid != pgid or pgid == os.getpgrp():
        raise GuardError(INPUT_REJECTED, f"자기 세션이 아닌 PGID는 종료하지 않는다: {pgid}")
    if not own_session_processes(started):
        return status(ledger, run_id)
    sent = []

    def signal_groups(sig: int) -> None:
        for g in sorted(set(own_session_processes(started).values())):
            try:
                os.killpg(g, sig)
            except ProcessLookupError:
                continue
            except PermissionError:
                sent.append({"signal": signal.Signals(sig).name, "pgid": g, "error": "PermissionError"})
                continue
            sent.append({"signal": signal.Signals(sig).name, "pgid": g})

    signal_groups(signal.SIGTERM)
    deadline = time.monotonic() + grace_seconds
    while own_session_processes(started) and time.monotonic() < deadline:
        time.sleep(0.2)
    if own_session_processes(started):
        signal_groups(signal.SIGKILL)
        deadline = time.monotonic() + 10
        while own_session_processes(started) and time.monotonic() < deadline:
            time.sleep(0.2)
    remaining = sorted(own_session_processes(started))
    gpu_left = []
    if smi is not None:
        gpu_left = sorted(set().union(*gpu_pids(smi).values()) & set(remaining))
    with ledger.transaction() as tx:
        if _end_row(tx.rows, run_id):
            return {"state": "ended", "row": _end_row(tx.rows, run_id)}
        row = tx.append({"run_id": run_id, "stage": "gpu_end", "ended_at": now(), "pgid": pgid, "sid": sid,
                         "signals": sent, "remaining_pids": remaining + [p for p in gpu_left if p not in remaining],
                         "gpu_seconds": max(0, int(time.time()) - _epoch(started["started_at"])),
                         "budget_stage": started.get("budget_stage"), "exit_code": None, "command_exit": None,
                         "note": "사람 또는 가드의 종료 요청" + (", 남은 프로세스 있음" if remaining else "")})
    return {"state": "stopped" if not remaining else "remaining", "row": row}


def close(ledger: Ledger, run_id: str, approval_text: str | None) -> dict:
    """종료 표시 없이 사라진 실행을 사람 승인 원문과 함께 닫는다(U6). 아직 살아 있으면 코드 7(stop을 쓴다)."""
    if not approval_text or not approval_text.strip():
        raise GuardError(INPUT_REJECTED, "실행을 닫으려면 사람 승인 원문이 필요하다")
    with ledger.transaction() as tx:
        started = _start_row(tx.rows, run_id)
        if _end_row(tx.rows, run_id):
            raise GuardError(INPUT_REJECTED, f"{run_id}는 이미 닫혔다")
        if own_session_processes(started):
            raise GuardError(GPU_ENV_REJECTED, f"{run_id}가 아직 실행 중이다. stop을 쓴다")
        return tx.append({"run_id": run_id, "stage": "gpu_end", "ended_at": now(), "pgid": started["pgid"],
                          "gpu_seconds": max(0, int(time.time()) - _epoch(started["started_at"])),
                          "budget_stage": started.get("budget_stage"), "exit_code": None, "command_exit": None,
                          "approval_text": approval_text, "note": "종료 표시 없이 사라진 실행을 사람 승인으로 닫음(GPU 시간은 상한값)"})


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="GPU 실행기 가드")
    sub = parser.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("start")
    s.add_argument("--run-id", required=True)
    s.add_argument("--budget-stage", required=True)
    s.add_argument("--timeout-seconds", type=int, required=True)
    s.add_argument("--manifest", required=True)
    s.add_argument("--frozen-record", required=True)
    s.add_argument("--config", required=True)
    s.add_argument("--ledger", required=True)
    s.add_argument("--log", required=True)
    s.add_argument("--rules", default=str(rules_mod.DEFAULT_RULES))
    s.add_argument("--approval-text")
    s.add_argument("command", nargs=argparse.REMAINDER)
    for name in ("status", "stop", "close"):
        p = sub.add_parser(name)
        p.add_argument("--run-id", required=True)
        p.add_argument("--ledger", required=True)
        if name == "status":
            p.add_argument("--result")
        if name == "close":
            p.add_argument("--approval-text", required=True)
    args = parser.parse_args(argv)
    ledger = Ledger(args.ledger)
    if args.cmd == "start":
        command = args.command[1:] if args.command[:1] == ["--"] else args.command
        reject_sealed(args.ledger)
        check_cuda_env(dict(os.environ))
        info = rules_mod.check(args.rules, ledger=ledger, run_id=args.run_id)
        row = start(args.run_id, command, args.budget_stage, args.timeout_seconds, args.manifest, args.frozen_record,
                    args.log, ledger, info, args.config, approval_text=args.approval_text)
        print(json.dumps({"pid": row["pid"], "pgid": row["pgid"], "log": row["log_path"]}))
    elif args.cmd == "status":
        result = status(ledger, args.run_id, args.result, smi=run_smi)
        print(json.dumps({k: v for k, v in result.items() if k != "row"}, ensure_ascii=False))
        if result.get("exit_code") == WALLCLOCK_TIMEOUT:
            raise GuardError(WALLCLOCK_TIMEOUT, f"{args.run_id}가 벽시계 상한을 넘어 종료됐다")
    elif args.cmd == "stop":
        result = stop(ledger, args.run_id, smi=run_smi)
        print(json.dumps({"state": result["state"], "remaining_pids": result["row"].get("remaining_pids")}))
    else:
        row = close(ledger, args.run_id, args.approval_text)
        print(json.dumps({"closed": row["run_id"], "gpu_seconds": row["gpu_seconds"]}))


if __name__ == "__main__":
    sys.exit(run_cli(main))
