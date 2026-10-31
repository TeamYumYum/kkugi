from __future__ import annotations

import json
import subprocess
import sys
import time

import pytest

from guard import blocklist, gpu_launch
from guard.exit_codes import (BLOCK_RESIDUAL, GPU_ENV_REJECTED, INPUT_PIN_MISMATCH, INPUT_REJECTED, WALLCLOCK_TIMEOUT,
                              GuardError)
from guard.ledger import Ledger, now
from guard.rules import sha256_file
from guard.tests.conftest import base_rules, flip, fp, write_json

linux_only = pytest.mark.skipif(not sys.platform.startswith("linux"), reason="Linux 서버 전용(setsid·PGID·/proc)")
RULES_SHA = "r" * 64


def idle_smi(args):
    if args[0].startswith("--query-gpu"):
        return "0, GPU-aaaa\n1, GPU-bbbb\n"
    return ""


def _freeze(tmp_path, manifest, block_result, name="frozen.json"):
    frozen = tmp_path / name
    write_json(frozen, {"manifest_sha256": sha256_file(manifest), "block_result_sha256": sha256_file(block_result)})
    return frozen


@pytest.fixture
def launch_env(tmp_path):
    """동결 manifest, 동결 기록, 제거 수 0으로 통과한 차단 검사 행이 있는 원장을 만든다."""
    manifest = tmp_path / "manifest.json"
    write_json(manifest, {"bundles": []})
    block = tmp_path / "block.json"
    write_json(block, {"removed_count": 0})
    frozen = _freeze(tmp_path, manifest, block)
    config = tmp_path / "config.yaml"
    config.write_text("epochs: 3\n", encoding="utf-8")
    ledger = Ledger(tmp_path / "ledger.jsonl")
    ledger.append({"run_id": "s1", "stage": "block_check", "manifest_sha": sha256_file(manifest), "rules_sha": RULES_SHA,
                   "block_result_sha": sha256_file(block), "removed_count": 0, "exit_code": 0})
    calls = []

    def fake_launcher(run_id, command, timeout_seconds, log_path, ledger, fields, env=None):
        calls.append({"run_id": run_id, "fields": fields, "env": env})
        return {"run_id": run_id, **fields}

    def start(env, approval_text=None, manifest_path=manifest, frozen_path=frozen, rules=None, rules_sha=RULES_SHA):
        return gpu_launch.start("g-a1", ["python", "train.py"], "S4", 3600, manifest_path, frozen_path,
                                tmp_path / "log.txt", ledger,
                                {"rules": rules or base_rules(), "rules_sha": rules_sha, "rules_commit": "c" * 40},
                                config, env=env, approval_text=approval_text, smi=idle_smi, launcher=fake_launcher)

    return {"tmp": tmp_path, "ledger": ledger, "start": start, "calls": calls, "manifest": manifest, "config": config}


def test_cuda_env_guard(launch_env):
    """T31: CUDA_VISIBLE_DEVICES가 없음·1·0,1이면 코드 7, 0만 시작한다. 기동 행에 코드 커밋·설정·패키지 SHA가 있다(U10)."""
    for value in (None, "1", "0,1", " 0"):
        env = {} if value is None else {"CUDA_VISIBLE_DEVICES": value}
        with pytest.raises(GuardError) as e:
            launch_env["start"](env)
        assert e.value.code == GPU_ENV_REJECTED
    assert launch_env["calls"] == []
    launch_env["start"]({"CUDA_VISIBLE_DEVICES": "0"})
    assert len(launch_env["calls"]) == 1
    fields = launch_env["calls"][0]["fields"]
    assert len(fields["code_commit"]) == 40 and fields["config_sha"] == sha256_file(launch_env["config"])
    assert len(fields["packages_sha"]) == 64

    def busy_gpu1(args):
        return idle_smi(args) if args[0].startswith("--query-gpu") else "GPU-bbbb, 4242\n"

    with pytest.raises(GuardError) as e:
        gpu_launch.check_gpus(busy_gpu1)
    assert e.value.code == GPU_ENV_REJECTED


def test_frozen_manifest_mismatch(launch_env, block_env):
    """T32: 동결 기록과 SHA가 다른 manifest는 코드 4, 제거 수 1 이상인 차단 결과의 manifest는 코드 5다. 기동하지 않는다.

    U1(R1 F1·R2 P1) 재현: D6 지문과 같은 묶음이 든 후보 manifest를 그대로 동결해도 실행기가 막는다. 차단기가 낸
    제거 뒤 manifest를 다시 검사해 제거 수 0으로 동결하면 기동한다. 다른 규칙 SHA로 검사한 행은 코드 4다.
    """
    tmp = launch_env["tmp"]
    other = tmp / "manifest-edited.json"
    write_json(other, {"bundles": [{"bundle_id": "x"}]})
    with pytest.raises(GuardError) as e:
        launch_env["start"]({"CUDA_VISIBLE_DEVICES": "0"}, manifest_path=other)
    assert e.value.code == INPUT_PIN_MISMATCH

    # 차단기를 실제로 돌려 원장에 행을 남긴다.
    p, ledger, rules = block_env["paths"], launch_env["ledger"], block_env["rules"]
    candidates = tmp / "candidates.json"
    write_json(candidates, {"bundles": [
        {"bundle_id": "leak", "members": [{**fp("leak", 7), "sha256": block_env["d6"]["sha256"], "stem": "leak"}]},
        {"bundle_id": "ok", "members": [{**fp("ok", flip(int(block_env["d6"]["dhash"], 16), 20)), "stem": "ok"}]}]})
    result1 = blocklist.run(candidates, p["dev"], p["d6"], p["near"], block_env["cross"], tmp / "b1.json", tmp / "kept1.json",
                            rules, RULES_SHA, ledger)
    assert result1["removed_count"] == 1
    with pytest.raises(GuardError) as e:
        launch_env["start"]({"CUDA_VISIBLE_DEVICES": "0"}, manifest_path=candidates,
                            frozen_path=_freeze(tmp, candidates, tmp / "b1.json", "frozen1.json"), rules=rules)
    assert e.value.code == BLOCK_RESIDUAL

    result2 = blocklist.run(tmp / "kept1.json", p["dev"], p["d6"], p["near"], block_env["cross"], tmp / "b2.json",
                            tmp / "kept2.json", rules, RULES_SHA, ledger)
    assert result2["removed_count"] == 0
    frozen2 = _freeze(tmp, tmp / "kept1.json", tmp / "b2.json", "frozen2.json")
    with pytest.raises(GuardError) as e:
        launch_env["start"]({"CUDA_VISIBLE_DEVICES": "0"}, manifest_path=tmp / "kept1.json", frozen_path=frozen2,
                            rules=rules, rules_sha="s" * 64)
    assert e.value.code == INPUT_PIN_MISMATCH
    assert launch_env["calls"] == []
    launch_env["start"]({"CUDA_VISIBLE_DEVICES": "0"}, manifest_path=tmp / "kept1.json", frozen_path=frozen2, rules=rules)
    assert launch_env["calls"][0]["fields"]["manifest_sha"] == sha256_file(tmp / "kept1.json")


def test_budget_80_percent(launch_env):
    """T42: 원장 합계가 상한의 80%를 넘으면 승인 원문 없이는 코드 7, 있으면 기동한다."""
    total = base_rules()["gpu_budget"]["total_minutes"] * 60
    launch_env["ledger"].append({"run_id": "old", "stage": "gpu_end", "gpu_seconds": total * 81 // 100, "budget_stage": "S3"})
    with pytest.raises(GuardError) as e:
        launch_env["start"]({"CUDA_VISIBLE_DEVICES": "0"})
    assert e.value.code == GPU_ENV_REJECTED
    assert launch_env["calls"] == []
    launch_env["start"]({"CUDA_VISIBLE_DEVICES": "0"}, approval_text="사용자: 80% 넘었지만 A2 진행 승인")
    assert launch_env["calls"][0]["fields"]["approval_text"].startswith("사용자:")


def test_close_requires_approval(launch_env, monkeypatch):
    """T46: 종료 표시 없이 사라진 실행은 큐를 막고, 사람 승인 원문으로만 닫는다. 살아 있으면 코드 7이다(U6)."""
    ledger = launch_env["ledger"]
    ledger.append({"run_id": "lost", "stage": "gpu_start", "started_at": now(), "pid": 4242, "pgid": 4242, "sid": 4242,
                   "leader_start": 1, "log_path": str(launch_env["tmp"] / "lost.log"), "timeout_seconds": 3600,
                   "budget_stage": "S4"})
    with pytest.raises(GuardError) as e:
        launch_env["start"]({"CUDA_VISIBLE_DEVICES": "0"})
    assert e.value.code == GPU_ENV_REJECTED

    monkeypatch.setattr(gpu_launch, "own_session_processes", lambda started: {4242: 4242})
    with pytest.raises(GuardError) as e:
        gpu_launch.close(ledger, "lost", "사용자: 재부팅으로 사라진 실행을 닫는다")
    assert e.value.code == GPU_ENV_REJECTED

    monkeypatch.setattr(gpu_launch, "own_session_processes", lambda started: {})
    with pytest.raises(GuardError) as e:
        gpu_launch.close(ledger, "lost", "  ")
    assert e.value.code == INPUT_REJECTED
    row = gpu_launch.close(ledger, "lost", "사용자: 재부팅으로 사라진 실행을 닫는다")
    assert row["stage"] == "gpu_end" and row["exit_code"] is None and row["approval_text"].startswith("사용자:")
    launch_env["start"]({"CUDA_VISIBLE_DEVICES": "0"})
    assert len(launch_env["calls"]) == 1


def _wait(predicate, seconds):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if predicate():
            return True
        time.sleep(0.2)
    return predicate()


@linux_only
def test_timeout_kills_own_pgid(tmp_path):
    """T17: 상한 초과와 종료 요청 모두 자기 세션의 그룹에만 SIGTERM·SIGKILL을 보내고, 다른 PGID 작업은 살아 있다.

    U5: 같은 로그 경로는 거부하고, 세션 리더 시작 시각이 다르면 자기 세션으로 보지 않는다.
    U13: 상한 전의 SIGKILL(137, OOM 등)은 코드 9가 아니고 명령 종료 상태를 따로 적는다.
    """
    ledger = Ledger(tmp_path / "ledger.jsonl")
    other = subprocess.Popen(["sleep", "60"], start_new_session=True)
    stubborn = ["sh", "-c", 'trap "" TERM; sleep 60']
    try:
        # 1) timeout 상한 초과: TERM을 무시하는 작업도 kill-after 뒤 끝나고, 코드 9로 기록된다.
        row = gpu_launch.launch("own-timeout", stubborn, 1, tmp_path / "a.log", ledger, {"budget_stage": "S4"}, kill_after=1)
        assert row["pgid"] == row["sid"] == row["pid"] and row["leader_start"]
        assert _wait(lambda: gpu_launch.status(ledger, "own-timeout")["state"] == "ended", 20)
        end = ledger.find(run_id="own-timeout", stage="gpu_end")[-1]
        assert end["exit_code"] == WALLCLOCK_TIMEOUT and end["command_exit"] in (124, 137)
        assert gpu_launch.session_processes(row["sid"]) == {}
        assert other.poll() is None

        # 같은 로그 경로는 다시 쓰지 않는다.
        with pytest.raises(GuardError) as e:
            gpu_launch.launch("own-again", stubborn, 60, tmp_path / "a.log", ledger)
        assert e.value.code == INPUT_REJECTED

        # 2) 상한 전에 SIGKILL로 죽은 명령(OOM 흉내)은 벽시계 초과가 아니다.
        row = gpu_launch.launch("own-oom", ["sh", "-c", "kill -9 $$"], 60, tmp_path / "oom.log", ledger, {})
        assert _wait(lambda: gpu_launch.status(ledger, "own-oom")["state"] == "ended", 20)
        end = ledger.find(run_id="own-oom", stage="gpu_end")[-1]
        assert end["exit_code"] is None and end["command_exit"] == 137

        # 3) 종료 요청: SIGTERM 뒤 남으면 SIGKILL, 사라졌는지 확인해 기록한다.
        row = gpu_launch.launch("own-stop", stubborn, 60, tmp_path / "b.log", ledger, {"budget_stage": "S4"})
        assert _wait(lambda: len(gpu_launch.session_processes(row["sid"])) >= 2, 5)
        # 세션 리더 시작 시각이 기록과 다르면(PID 재사용) 자기 세션으로 보지 않는다.
        assert gpu_launch.own_session_processes({**row, "leader_start": row["leader_start"] + 1}) == {}
        assert gpu_launch.own_session_processes(row)
        result = gpu_launch.stop(ledger, "own-stop", grace_seconds=1)
        signals = [s["signal"] for s in result["row"]["signals"]]
        assert "SIGTERM" in signals and "SIGKILL" in signals
        assert all(s["pgid"] != other.pid for s in result["row"]["signals"])
        assert result["state"] == "stopped" and result["row"]["remaining_pids"] == []
        assert other.poll() is None
        assert json.loads(json.dumps(ledger.rows()))  # 원장 사슬이 끝까지 유효하다.
    finally:
        other.kill()
        other.wait()
