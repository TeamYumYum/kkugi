from __future__ import annotations

import json
import subprocess
import sys
import time

import pytest

from guard import blocklist, gpu_launch
from guard import rules as rules_mod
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


def _freeze(tmp_path, manifest, block_result, name="frozen.json", rules_sha=RULES_SHA):
    frozen = tmp_path / name
    write_json(frozen, {"manifest_sha256": sha256_file(manifest), "block_result_sha256": sha256_file(block_result),
                        "rules_sha256": rules_sha})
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

    assert launch_env["calls"][0]["env"]["CUDA_VISIBLE_DEVICES"] == "0"


def smi_with(apps: str, gpus: str = "0, GPU-aaaa\n1, GPU-bbbb\n"):
    """GPU 목록과 계산 작업 목록을 돌려주는 합성 nvidia-smi."""
    return lambda args: gpus if args[0].startswith("--query-gpu") else apps


def start_with_smi(launch_env, smi, env=None):
    return gpu_launch.start("g-a1", ["python", "train.py"], "S4", 3600, launch_env["manifest"],
                            launch_env["tmp"] / "frozen.json", launch_env["tmp"] / "log.txt", launch_env["ledger"],
                            {"rules": base_rules(), "rules_sha": RULES_SHA, "rules_commit": "c" * 40},
                            launch_env["config"], env=env or {"CUDA_VISIBLE_DEVICES": "0"}, smi=smi,
                            launcher=lambda run_id, command, timeout_seconds, log_path, ledger, fields, env=None:
                            launch_env["calls"].append({"run_id": run_id, "fields": fields, "env": env}) or fields)


def test_gpu1_other_process_allowed(launch_env):
    """512 T1: GPU1에 다른 팀 PID가 있어도 GPU0이 비었으면 기동한다."""
    smi = smi_with("GPU-bbbb, 4242\n")
    gpu_launch.check_gpus(smi)
    start_with_smi(launch_env, smi)
    assert len(launch_env["calls"]) == 1


@pytest.mark.parametrize("apps", ["GPU-aaaa, 5151\n", "GPU-aaaa, 5151\nGPU-bbbb, 4242\n"])
def test_gpu0_busy_rejected(launch_env, apps):
    """512 T2: GPU0에 계산 작업이 있으면 GPU1 상태와 무관하게 코드 7이고, 기동 행이 늘지 않는다."""
    before = len(launch_env["ledger"].rows())
    with pytest.raises(GuardError) as e:
        start_with_smi(launch_env, smi_with(apps))
    assert e.value.code == GPU_ENV_REJECTED and "GPU0" in str(e.value) and "5151" in str(e.value)
    assert launch_env["calls"] == [] and len(launch_env["ledger"].rows()) == before


def test_gpu0_missing_rejected(launch_env):
    """512 T3: GPU 목록에 GPU0이 없으면 코드 7이다."""
    with pytest.raises(GuardError) as e:
        start_with_smi(launch_env, smi_with("", gpus="1, GPU-bbbb\n"))
    assert e.value.code == GPU_ENV_REJECTED and "GPU0" in str(e.value)
    assert launch_env["calls"] == []


@pytest.mark.parametrize("value", [None, "1", "0,1", " 0"])
def test_cuda_env_rejected_even_if_gpu1_busy(launch_env, value):
    """512 T4: GPU1에 다른 PID가 있어도 CUDA_VISIBLE_DEVICES가 정확히 0이 아니면 코드 7이다."""
    env = {} if value is None else {"CUDA_VISIBLE_DEVICES": value}
    with pytest.raises(GuardError) as e:
        start_with_smi(launch_env, smi_with("GPU-bbbb, 4242\n"), env=env or {"X": "1"})
    assert e.value.code == GPU_ENV_REJECTED
    assert launch_env["calls"] == []


def test_unknown_uuid_ignored():
    """512 T5: GPU 목록에 없는 UUID의 작업은 GPU0 판정에 쓰지 않는다."""
    gpu_launch.check_gpus(smi_with("GPU-zzzz, 6161\n"))


def test_smi_failure_rejected(launch_env, monkeypatch):
    """512 T6: nvidia-smi 호출이 실패하면 코드 7이고 기동하지 않는다."""
    real_run = subprocess.run

    def broken(cmd, *args, **kwargs):
        if cmd[0] == "nvidia-smi":
            raise OSError("nvidia-smi 없음")
        return real_run(cmd, *args, **kwargs)

    monkeypatch.setattr(gpu_launch.subprocess, "run", broken)
    with pytest.raises(GuardError) as e:
        start_with_smi(launch_env, gpu_launch.run_smi)
    assert e.value.code == GPU_ENV_REJECTED
    assert launch_env["calls"] == []


def test_status_records_own_gpu1_pids(launch_env, monkeypatch):
    """512 T9: 실행 중 status는 GPU1의 자기 세션 PID만 응답과 원장 gpu_check 행에 남긴다. 다른 팀 PID는 남기지 않는다."""
    ledger = launch_env["ledger"]
    ledger.append({"run_id": "g-run", "stage": "gpu_start", "started_at": now(), "pid": 7000, "pgid": 7000, "sid": 7000,
                   "leader_start": 1, "log_path": str(launch_env["tmp"] / "run.log"), "timeout_seconds": 3600,
                   "budget_stage": "S4"})
    monkeypatch.setattr(gpu_launch, "own_session_processes", lambda started: {7000: 7000, 7001: 7000})

    rows = len(ledger.rows())
    other_only = gpu_launch.status(ledger, "g-run", smi=smi_with("GPU-aaaa, 7001\nGPU-bbbb, 4242\n"))
    assert other_only["state"] == "running" and other_only["gpu1_own_pids"] == []
    assert len(ledger.rows()) == rows

    own = gpu_launch.status(ledger, "g-run", smi=smi_with("GPU-bbbb, 4242\nGPU-bbbb, 7001\n"))
    assert own["gpu1_own_pids"] == [7001]
    last = ledger.rows()[-1]
    assert last["stage"] == "gpu_check" and last["gpu1_own_pids"] == [7001] and "4242" not in json.dumps(last)
    assert gpu_launch.open_runs(ledger.rows()) == ["g-run"]

    def broken(args):
        raise GuardError(GPU_ENV_REJECTED, "nvidia-smi로 GPU 상태를 확인하지 못했다")

    rows = len(ledger.rows())
    failed = gpu_launch.status(ledger, "g-run", smi=broken)
    assert failed["state"] == "running" and "gpu1_check_error" in failed and len(ledger.rows()) == rows

    # 512 U1: 읽을 수 없는 출력도 예외로 죽지 않고 gpu1_check_error로 내려가며 원장에 쓰지 않는다.
    malformed = gpu_launch.status(ledger, "g-run", smi=smi_with("GPU-bbbb, [N/A]\n"))
    assert malformed["state"] == "running" and "gpu1_check_error" in malformed and len(ledger.rows()) == rows


MALFORMED_SMI = [
    ("GPU-aaaa, [N/A]\n", "0, GPU-aaaa\n1, GPU-bbbb\n"),
    ("GPU-bbbb, [Insufficient Permissions]\n", "0, GPU-aaaa\n1, GPU-bbbb\n"),
    ("No running processes found\n", "0, GPU-aaaa\n1, GPU-bbbb\n"),
    ("GPU-bbbb, 4242, extra\n", "0, GPU-aaaa\n1, GPU-bbbb\n"),
    ("", "index, uuid\n0, GPU-aaaa\n"),
    ("", "[N/A], GPU-aaaa\n"),
]


@pytest.mark.parametrize("apps,gpus", MALFORMED_SMI)
def test_smi_malformed_rejected(launch_env, apps, gpus):
    """512 T6·U1: nvidia-smi 출력을 읽을 수 없으면 ValueError가 아니라 코드 7이고 기동하지 않는다."""
    with pytest.raises(GuardError) as e:
        start_with_smi(launch_env, smi_with(apps, gpus=gpus))
    assert e.value.code == GPU_ENV_REJECTED
    assert launch_env["calls"] == []


def test_status_cli_passes_smi(launch_env, monkeypatch, capsys):
    """512 U2: CLI status는 run_smi를 넘겨 stdout에 gpu1_own_pids를 내고 원장에 gpu_check 행을 남긴다."""
    ledger = launch_env["ledger"]
    ledger.append({"run_id": "g-cli", "stage": "gpu_start", "started_at": now(), "pid": 8000, "pgid": 8000, "sid": 8000,
                   "leader_start": 1, "log_path": str(launch_env["tmp"] / "cli.log"), "timeout_seconds": 3600,
                   "budget_stage": "S4"})
    monkeypatch.setattr(gpu_launch, "own_session_processes", lambda started: {8000: 8000, 8001: 8000})
    monkeypatch.setattr(gpu_launch, "run_smi", smi_with("GPU-bbbb, 4242\nGPU-bbbb, 8001\n"))
    gpu_launch.main(["status", "--run-id", "g-cli", "--ledger", str(ledger.path)])
    out = json.loads(capsys.readouterr().out)
    assert out["state"] == "running" and out["gpu1_own_pids"] == [8001]
    last = ledger.rows()[-1]
    assert last["run_id"] == "g-cli" and last["stage"] == "gpu_check" and last["gpu1_own_pids"] == [8001]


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


def _git(cwd, *args):
    return subprocess.run(["git", "-c", "user.name=guard-test", "-c", "user.email=guard@test", "-C", str(cwd), *args],
                          check=True, capture_output=True, text=True).stdout.strip()


def _commit_chain(repo, edits):
    """v1(`base_rules`)부터 `edits`의 수정을 차례로 더해 v2, v3…를 커밋하고, 버전마다 `rules.check` 결과를 돌려준다."""
    repo.mkdir()
    _git(repo, "init", "-q")
    path = repo / "ml" / "g2-rules.json"
    write_json(path, base_rules())
    _git(repo, "add", ".")
    _git(repo, "commit", "-q", "-m", "v1")
    infos = [rules_mod.check(path)]
    for edit in edits:
        doc = json.loads(path.read_text(encoding="utf-8"))
        doc.update(version=doc["version"] + 1, supersedes=rules_mod.sha256_file(path))
        edit(doc)
        write_json(path, rules_mod.validate(doc))
        _git(repo, "commit", "-q", "-am", f"v{doc['version']}")
        infos.append(rules_mod.check(path))
    return infos


def _fill_sim_table(doc):
    doc["sim_table"] = {"path": "sim.json", "sha256": "a" * 64}


def _fill_w10(doc):
    doc["w10"] = {"rule": "classifier_top4_plus_text_slot"}


@pytest.fixture
def carry_env(tmp_path):
    """동결 manifest·차단 결과·설정을 만들고, 원장 행과 동결 기록의 규칙 SHA를 골라 기동하는 함수를 준다(S15P31E101-480)."""
    manifest = tmp_path / "frozen-manifest.json"
    write_json(manifest, {"bundles": [{"bundle_id": "ok"}]})
    block = tmp_path / "block.json"
    write_json(block, {"removed_count": 0})
    config = tmp_path / "config.yaml"
    config.write_text("epochs: 3\n", encoding="utf-8")
    calls, n = [], [0]

    def fake_launcher(run_id, command, timeout_seconds, log_path, ledger, fields, env=None):
        calls.append(fields)
        return {"run_id": run_id, **fields}

    def start(info, row_rules, record_rules="row", removed=0, manifest_path=manifest):
        n[0] += 1
        ledger = Ledger(tmp_path / f"ledger-{n[0]}.jsonl")
        ledger.append({"run_id": "b", "stage": "block_check", "manifest_sha": sha256_file(manifest_path),
                       "rules_sha": row_rules, "block_result_sha": sha256_file(block), "removed_count": removed,
                       "exit_code": 0})
        record = {"manifest_sha256": sha256_file(manifest), "block_result_sha256": sha256_file(block)}
        if record_rules is not None:
            record["rules_sha256"] = row_rules if record_rules == "row" else record_rules
        frozen = tmp_path / f"frozen-{n[0]}.json"
        write_json(frozen, record)
        return gpu_launch.start(f"g-{n[0]}", ["python", "train.py"], "S4", 3600, manifest_path, frozen,
                                tmp_path / f"log-{n[0]}.txt", ledger, info, config, env={"CUDA_VISIBLE_DEVICES": "0"},
                                smi=idle_smi, launcher=fake_launcher)

    return {"tmp": tmp_path, "start": start, "calls": calls, "block": block}


def _error(fn) -> GuardError:
    with pytest.raises(GuardError) as e:
        fn()
    return e.value


def test_frozen_older_rules_same_block_keys(carry_env):
    """480 T1: v1 차단 행과 동결 기록은, 차단 키가 아닌 늦은 슬롯만 채운 v3에서도 기동한다. 기동 행에 인정 근거가 남는다."""
    v1, _, v3 = _commit_chain(carry_env["tmp"] / "repo", [_fill_sim_table, _fill_w10])
    row = carry_env["start"](v3, v1["rules_sha"])
    assert row["rules_sha"] == v3["rules_sha"] and row["block_rules_sha"] == v1["rules_sha"]
    assert row["block_keys_sha"] == rules_mod.block_keys_sha(v3["rules"]) == rules_mod.block_keys_sha(v1["rules"])
    assert row["block_result_sha"] == sha256_file(carry_env["block"])


def test_frozen_current_rules_still_pass(carry_env):
    """480 T2: 현재 규칙과 같은 SHA의 행은 지금처럼 기동하고, `block_rules_sha`가 `rules_sha`와 같다."""
    v2 = _commit_chain(carry_env["tmp"] / "repo", [_fill_sim_table])[1]
    row = carry_env["start"](v2, v2["rules_sha"])
    assert row["block_rules_sha"] == row["rules_sha"] == v2["rules_sha"]


BLOCK_KEY_EDITS = {
    "fingerprint": lambda d: d["fingerprint"].update(dhash_max_distance=d["fingerprint"]["dhash_max_distance"] + 1),
    "d6": lambda d: d["d6"].update(extract_sha256="f" * 64),
    "dev_block": lambda d: d["dev_block"].update(list_sha256="e" * 64),
    "known_near": lambda d: d["known_near"].update(sha256="d" * 64),
    "block_policy": lambda d: d["block_policy"].update(action="remove_member"),
    "stops.S1": lambda d: d["stops"]["S1"].update(min_val_images=d["stops"]["S1"]["min_val_images"] + 1),
}


@pytest.mark.parametrize("key", sorted(BLOCK_KEY_EDITS))
def test_frozen_block_key_changed(carry_env, key):
    """480 T3: 차단 키 하나만 바꾼 v2에서는 v1 차단 행을 코드 4로 거부하고, 메시지에 그 키 이름이 있다. 기동하지 않는다."""
    v1, v2 = _commit_chain(carry_env["tmp"] / "repo", [BLOCK_KEY_EDITS[key]])
    e = _error(lambda: carry_env["start"](v2, v1["rules_sha"]))
    assert e.code == INPUT_PIN_MISMATCH and f"'{key}'" in str(e)
    assert carry_env["calls"] == []


def test_frozen_rules_outside_chain(carry_env):
    """480 T4: 커밋 이력에 없는 규칙 SHA(미커밋·갈라진 규칙)로 만든 행은 차단 키가 같아도 코드 4다."""
    tmp = carry_env["tmp"]
    v2 = _commit_chain(tmp / "repo", [_fill_sim_table])[1]
    forked = _commit_chain(tmp / "fork", [_fill_w10])[1]  # 다른 저장소에 커밋한 같은 버전 v2
    assert rules_mod.block_keys_sha(forked["rules"]) == rules_mod.block_keys_sha(v2["rules"])
    for sha in (forked["rules_sha"], "e" * 64):
        assert _error(lambda: carry_env["start"](v2, sha)).code == INPUT_PIN_MISMATCH
    assert carry_env["calls"] == []


def test_frozen_older_rules_removed_nonzero(carry_env):
    """480 T5: 차단 키가 같은 이전 버전 행이라도 제거 수가 1 이상이면 코드 5다(U1 유지)."""
    v1, v2 = _commit_chain(carry_env["tmp"] / "repo", [_fill_sim_table])
    assert _error(lambda: carry_env["start"](v2, v1["rules_sha"], removed=1)).code == BLOCK_RESIDUAL
    assert carry_env["calls"] == []


def test_frozen_original_candidate_manifest(carry_env):
    """480 T6: 동결 기록과 SHA가 다른 원래 후보 manifest는, 그 manifest의 이전 버전 행(제거 수 2)이 있어도 코드 4다(U1 유지)."""
    tmp = carry_env["tmp"]
    v1, v2 = _commit_chain(tmp / "repo", [_fill_sim_table])
    candidates = tmp / "candidates.json"
    write_json(candidates, {"bundles": [{"bundle_id": "ok"}, {"bundle_id": "leak"}, {"bundle_id": "leak2"}]})
    e = _error(lambda: carry_env["start"](v2, v1["rules_sha"], removed=2, manifest_path=candidates))
    assert e.code == INPUT_PIN_MISMATCH
    assert carry_env["calls"] == []


def test_frozen_record_rules_mismatch(carry_env):
    """480 T7: 동결 기록의 `rules_sha256`이 차단 행의 규칙 SHA와 다르거나 없으면 코드 4다."""
    v1, v2 = _commit_chain(carry_env["tmp"] / "repo", [_fill_sim_table])
    for record_rules in (v2["rules_sha"], None):
        e = _error(lambda: carry_env["start"](v2, v1["rules_sha"], record_rules=record_rules))
        assert e.code == INPUT_PIN_MISMATCH
    assert carry_env["calls"] == []


def test_frozen_noncanonical_value_change(carry_env):
    """480 T8: 차단 키 안 값의 순서만 바꾸거나 `4`를 `4.0`으로 써도(의미가 같아도) 투영 SHA가 다르므로 코드 4다(보수, 리뷰 U2)."""
    v1, v2 = _commit_chain(carry_env["tmp"] / "repo",
                           [lambda d: d["block_policy"].update(criteria=d["block_policy"]["criteria"][::-1])])
    e = _error(lambda: carry_env["start"](v2, v1["rules_sha"]))
    assert e.code == INPUT_PIN_MISMATCH and "'block_policy'" in str(e)

    distance = base_rules()["fingerprint"]["dhash_max_distance"]
    v1, v2 = _commit_chain(carry_env["tmp"] / "float",
                           [lambda d: d["fingerprint"].update(dhash_max_distance=float(distance))])
    assert rules_mod.block_keys_diff(v1["rules"], v2["rules"]) == []  # 파이썬 값으로는 같다
    assert _error(lambda: carry_env["start"](v2, v1["rules_sha"])).code == INPUT_PIN_MISMATCH
    assert carry_env["calls"] == []


def test_frozen_rules_recommitted_same_version(carry_env):
    """480 리뷰 U1: 같은 저장소에서 v2a를 버전을 올리지 않고 v2b로 다시 커밋한 뒤 v3(supersedes v2b)로 올리면,
    v2a는 이력에는 있어도 사슬 밖이다. `check`의 사슬에 v2a가 없고, 차단 키가 같아도 v2a 행은 코드 4다."""
    repo = carry_env["tmp"] / "repo"
    v1, v2a = _commit_chain(repo, [_fill_sim_table])
    path = repo / "ml" / "g2-rules.json"
    doc = json.loads(path.read_text(encoding="utf-8"))
    doc["sim_table"] = {"path": "sim.json", "sha256": "b" * 64}  # v2b: 버전을 올리지 않고 다시 커밋
    write_json(path, doc)
    _git(repo, "commit", "-q", "-am", "v2b")
    v2b_sha = rules_mod.sha256_file(path)
    doc.update(version=3, supersedes=v2b_sha)
    _fill_w10(doc)
    write_json(path, rules_mod.validate(doc))
    _git(repo, "commit", "-q", "-am", "v3")
    v3 = rules_mod.check(path)
    assert [sha for sha, _ in v3["chain"]] == [v3["rules_sha"], v2b_sha, v1["rules_sha"]]
    assert rules_mod.block_keys_sha(v2a["rules"]) == rules_mod.block_keys_sha(v3["rules"])
    assert _error(lambda: carry_env["start"](v3, v2a["rules_sha"])).code == INPUT_PIN_MISMATCH
    assert carry_env["calls"] == []
    assert carry_env["start"](v3, v2b_sha)["block_rules_sha"] == v2b_sha


def test_frozen_reverted_block_keys(carry_env):
    """480 T9: v2가 차단 키를 바꾸고 v3가 v1 값으로 되돌리면, v2에서는 v1 행이 코드 4이고 v3에서는 기동한다."""
    distance = base_rules()["fingerprint"]["dhash_max_distance"]
    v1, v2, v3 = _commit_chain(carry_env["tmp"] / "repo", [
        lambda d: d["fingerprint"].update(dhash_max_distance=distance + 1),
        lambda d: d["fingerprint"].update(dhash_max_distance=distance)])
    assert _error(lambda: carry_env["start"](v2, v1["rules_sha"])).code == INPUT_PIN_MISMATCH
    row = carry_env["start"](v3, v1["rules_sha"])
    assert row["block_rules_sha"] == v1["rules_sha"] and row["rules_sha"] == v3["rules_sha"]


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
