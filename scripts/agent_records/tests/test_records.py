"""Run with python -m pytest scripts/agent_records/tests -q. No network."""
import importlib.util
import json
from pathlib import Path
import shutil
import subprocess
import sys
from unittest.mock import Mock

import pytest

SOURCE = Path(__file__).resolve().parents[3]
spec = importlib.util.spec_from_file_location("agent_records", SOURCE / "scripts/agent_records/records.py")
records = importlib.util.module_from_spec(spec)
spec.loader.exec_module(records)
TASK = "S15P31E101-188"
BRANCH = f"chore/{TASK}-records"
T0, T1, T2, T3 = [f"2026-10-21T10:0{i}:00+00:00" for i in range(4)]


def mock_origin(monkeypatch):
    original = records.git
    monkeypatch.setattr(records, "git", lambda root, *args:
        "https://lab.ssafy.com/s15-final/S15P31E101.git" if args == ("remote", "get-url", "origin") else original(root, *args))


@pytest.fixture
def repo(tmp_path, monkeypatch):
    root = tmp_path / "consumer with spaces"
    root.mkdir()
    for args in (["init", "-b", BRANCH], ["config", "user.name", "Fixture"],
                 ["config", "user.email", "fixture@example.invalid"]):
        subprocess.run(["git", "-C", str(root), *args], check=True, capture_output=True)
    for directory in [".harness", ".claude/hooks"]:
        shutil.copytree(SOURCE / directory, root / directory, ignore=shutil.ignore_patterns("__pycache__"))
    shutil.copyfile(SOURCE / "harness.json", root / "harness.json")
    subprocess.run(["git", "-C", str(root), "add", "."], check=True, capture_output=True)
    subprocess.run(["git", "-C", str(root), "commit", "-qm", "fixture"], check=True, capture_output=True)
    subprocess.run(["git", "-C", str(root), "update-ref", "refs/remotes/origin/main", "HEAD"], check=True)
    monkeypatch.setattr(records, "now", lambda: T3)
    return records.Records(root)


def codex(path, source, session="session-1", extra=True):
    lines = [
        {"timestamp": T0, "type": "session_meta", "payload": {"id": session, "cwd": str(source), "git": {"branch": "main"}}},
        {"timestamp": T0, "type": "turn_context", "payload": {"model": "gpt-5.3-codex"}},
        {"timestamp": T0, "type": "token_usage_record", "payload": {"usage": {"input_tokens": 100, "output_tokens": 10}}},
        {"timestamp": T0, "type": "event_msg", "payload": {"type": "task_complete"}},
    ]
    if extra:
        lines += [{"timestamp": T2, "type": "token_usage_record", "payload": {"usage": {"input_tokens": 40, "output_tokens": 4}}},
                  {"timestamp": T2, "type": "event_msg", "payload": {"type": "task_complete"}}]
    path.write_text("\n".join(json.dumps(v) for v in lines)+"\n", encoding="utf-8")
    return path


def linked(repo, tmp_path):
    repo.bind(TASK)
    source = tmp_path / "another repository"
    source.mkdir()
    transcript = codex(tmp_path / "session.jsonl", source)
    repo.link(TASK, "codex", "session-1", source, transcript, "review", T1)
    return source, transcript


def test_linked_cross_repo_counts_only_new_usage(repo, tmp_path):
    linked(repo, tmp_path)
    text = repo.report(TASK)
    assert "- 도구: codex 1\n" in text
    assert "- 응답: 1\n" in text
    assert "입력 40 · 출력 4" in text
    assert "리뷰 1" in text
    assert "another repository" not in text


def test_idempotent_link_keeps_original_boundary(repo, tmp_path):
    source, transcript = linked(repo, tmp_path)
    repo.link(TASK, "codex", "session-1", source, transcript, "review", T2)
    assert len(repo.links(TASK)) == 1
    assert repo.links(TASK)[0]["since"] == T1


def test_switch_task_closes_old_link_and_resume_is_not_double_counted(repo, tmp_path, monkeypatch):
    source, transcript = linked(repo, tmp_path)
    other = "S15P31E101-189"
    records.git(repo.root, "switch", "-c", f"chore/{other}-next")
    repo.bind(other)
    repo.link(other, "codex", "session-1", source, transcript, "implementation", T2)
    assert repo.links(TASK)[0]["until"] == T2
    records.git(repo.root, "switch", BRANCH)
    repo.link(TASK, "codex", "session-1", source, transcript, "review", T3)
    assert len(repo.links(TASK)[0]["history"]) == 1
    assert "- 도구: codex 1\n" in repo.report(TASK)
    assert "입력 40 · 출력 4" in repo.report(TASK)


@pytest.mark.parametrize("session", ["../escape", "bad session", "", None])
def test_invalid_session_does_not_write(repo, tmp_path, session):
    repo.bind(TASK)
    with pytest.raises((records.RecordError, TypeError)):
        repo.link(TASK, "codex", session, tmp_path)
    assert not repo.links(TASK)


def test_wrong_branch_rejected(repo):
    with pytest.raises(records.RecordError):
        repo.bind("S15P31E101-189")


def test_missing_log_never_becomes_zero_and_no_mr_write(repo, tmp_path, monkeypatch):
    _, transcript = linked(repo, tmp_path)
    repo.bind(TASK, mr=114)
    transcript.unlink()
    api = Mock()
    monkeypatch.setattr(repo, "api", api)
    mock_origin(monkeypatch)
    with pytest.raises(records.RecordError, match="로그가 없다"):
        repo.sync(TASK)
    api.assert_not_called()


def test_no_link_report_is_explicit_error(repo):
    repo.bind(TASK)
    with pytest.raises(records.RecordError, match="연결된 세션이 없다"):
        repo.report(TASK)


def test_body_preserves_user_sections_and_fenced_headings():
    original = "intro\n\n## 변경 내용\nkeep\n```md\n## 에이전트 기록\nexample\n```\n\n## hooks 기록\nold1\n\n## 에이전트 기록\nold2\n\n## 리뷰 결과\nkeep-review\n"
    report = "## hooks 기록\nnew-hooks\n\n## 에이전트 기록\nnew-agent\n"
    updated = records.update_body(original, report)
    assert "old1" not in updated and "old2" not in updated
    assert "## 에이전트 기록\nexample" in updated
    assert updated.startswith(original[:original.index("## hooks 기록")])
    assert updated.endswith("## 리뷰 결과\nkeep-review\n")


def test_duplicate_sections_fail_instead_of_deleting():
    with pytest.raises(records.RecordError, match="중복"):
        records.update_body("## 에이전트 기록\na\n## 에이전트 기록\nb\n", "## hooks 기록\nx\n## 에이전트 기록\ny")


def test_unclosed_code_fence_is_not_published():
    with pytest.raises(records.RecordError, match="닫히지 않은"):
        records.update_body("## 설명\n```\nexample", "## hooks 기록\nx\n## 에이전트 기록\ny")


def mr(repo, **changes):
    return {"state": "opened", "source_branch": BRANCH, "target_branch": "main", "sha": "a"*40,
            "description": "## 변경 내용\nkeep\n", **changes}


@pytest.mark.parametrize("changes", [{"state": "merged"}, {"source_branch": "main"}, {"target_branch": "release"}])
def test_wrong_mr_is_not_written(repo, tmp_path, monkeypatch, changes):
    linked(repo, tmp_path)
    repo.bind(TASK, mr=114)
    api = Mock(return_value=mr(repo, **changes))
    monkeypatch.setattr(repo, "api", api)
    mock_origin(monkeypatch)
    with pytest.raises(records.RecordError):
        repo.sync(TASK)
    assert api.call_count == 1


def test_concurrent_mr_edit_is_not_overwritten(repo, tmp_path, monkeypatch):
    linked(repo, tmp_path)
    repo.bind(TASK, mr=114)
    api = Mock(side_effect=[mr(repo), mr(repo, description="edited by user")])
    monkeypatch.setattr(repo, "api", api)
    mock_origin(monkeypatch)
    with pytest.raises(records.RecordError, match="본문이 바뀌어"):
        repo.sync(TASK)
    assert api.call_count == 2


def test_successful_sync_changes_only_description(repo, tmp_path, monkeypatch):
    linked(repo, tmp_path)
    repo.bind(TASK, mr=114)
    api = Mock(side_effect=[mr(repo), mr(repo), {}])
    monkeypatch.setattr(repo, "api", api)
    mock_origin(monkeypatch)
    assert repo.sync(TASK)
    payload = api.call_args.args[1]
    assert list(payload) == ["description"]
    assert payload["description"].startswith("## 변경 내용\nkeep\n")
    assert records.read(repo.state / TASK / "status.json")["ok"] is True


def test_sync_opt_in_and_disable(repo):
    repo.bind(TASK)
    assert repo.sync(TASK) is False
    repo.bind(TASK, mr=114)
    repo.bind(TASK, disable=True)
    assert repo.sync(TASK) is False


def test_sync_waits_for_pushed_head(repo, tmp_path, monkeypatch):
    linked(repo, tmp_path)
    repo.bind(TASK, mr=114)
    api = Mock(return_value=mr(repo))
    monkeypatch.setattr(repo, "api", api)
    mock_origin(monkeypatch)
    with pytest.raises(records.RecordError, match="아직 Push"):
        repo.sync(TASK, "b"*40)
    assert api.call_count == 1


def test_hook_bad_payload_is_success_json(monkeypatch, capsys):
    import io
    monkeypatch.setattr(sys, "stdin", io.StringIO('{"prompt":"never store this"'))
    assert records.main(["hook", "--tool", "codex"]) == 0
    assert capsys.readouterr().out == "{}\n"


def test_hook_link_failure_is_success_json(monkeypatch, capsys):
    import io
    monkeypatch.setattr(sys, "stdin", io.StringIO("{}"))
    monkeypatch.setattr(records, "detach_capture", Mock(side_effect=PermissionError("private path")))
    assert records.main(["hook", "--tool", "claude"]) == 0
    captured = capsys.readouterr()
    assert captured.out == "{}\n" and captured.err == ""


def test_existing_git_hook_preserved_and_install_idempotent(repo):
    hooks = Path(records.git(repo.root, "rev-parse", "--path-format=absolute", "--git-path", "hooks"))
    p = hooks / "pre-push"
    p.write_text("#!/bin/sh\nexit 9\n", encoding="utf-8")
    with pytest.raises(records.RecordError, match="기존 pre-push"):
        records.install_git(repo.root)
    assert "exit 9" in p.read_text()
    p.unlink()
    records.install_git(repo.root)
    before = p.read_bytes()
    records.install_git(repo.root)
    assert p.read_bytes() == before


def test_other_writer_is_locked_and_lock_released(tmp_path):
    p = tmp_path / "state.lock"
    with records.lock(p):
        with pytest.raises(records.RecordError):
            with records.lock(p):
                pass
    with records.lock(p):
        pass


def test_detached_capture_drops_prompt_and_response(tmp_path, monkeypatch):
    spawn = Mock()
    monkeypatch.setattr(records.subprocess, "Popen", spawn)
    records.detach_capture(tmp_path, "codex", {"session_id": "session-1", "cwd": str(tmp_path),
        "last_assistant_message": "PRIVATE RESPONSE", "prompt": "PRIVATE PROMPT", "token": "PRIVATE TOKEN"})
    args = spawn.call_args.args[0]
    forwarded = json.loads(args[-1])
    assert set(forwarded) == {"session_id", "cwd", "received_at"}
    assert "PRIVATE" not in str(spawn.call_args)
    assert spawn.call_args.kwargs["stdin"] == subprocess.DEVNULL
    assert spawn.call_args.kwargs["close_fds"] is True
    assert "shell" not in spawn.call_args.kwargs


def test_retroactive_resume_cannot_overlap_history(repo, tmp_path):
    source, transcript = linked(repo, tmp_path)
    identity = next((repo.state / TASK / "sessions").glob("*.json"))
    item = records.read(identity)
    item["until"] = T2
    records.write(identity, item)
    with pytest.raises(records.RecordError, match="겹친다"):
        repo.link(TASK, "codex", "session-1", source, transcript, "review", T1)


def test_network_failure_never_calls_put(repo, tmp_path, monkeypatch):
    linked(repo, tmp_path)
    repo.bind(TASK, mr=114)
    mock_origin(monkeypatch)
    api = Mock(side_effect=records.RecordError("network unavailable"))
    monkeypatch.setattr(repo, "api", api)
    with pytest.raises(records.RecordError):
        repo.sync(TASK)
    assert api.call_count == 1


def test_claude_uses_message_latest_usage_without_tool_call_turns(repo, tmp_path):
    repo.bind(TASK)
    p = tmp_path / "claude.jsonl"
    p.write_text("\n".join(json.dumps({"type": "assistant", "sessionId": "claude-1", "timestamp": t,
        "message": {"id": "same-message", "model": "claude-model", "usage": {"input_tokens": n},
                    "content": "PRIVATE PROMPT"}}) for t,n in [(T1,10),(T2,20)]), encoding="utf-8")
    repo.link(TASK, "claude", "claude-1", tmp_path, p, since=T0)
    report = repo.report(TASK)
    assert "입력 20" in report and "- 응답: 0\n" in report
    assert "PRIVATE PROMPT" not in report
    assert all("PRIVATE PROMPT" not in p.read_text() for p in repo.state.rglob("*.json"))


def test_hook_routes_session_to_its_explicit_task(repo, tmp_path, monkeypatch):
    source, transcript = linked(repo, tmp_path)
    target = repo.root
    # A second worktree represents a session's original checkout. Its branch is another task.
    other = tmp_path / "original checkout"
    records.git(target, "worktree", "add", "-b", "chore/S15P31E101-189-original", str(other))
    detached = Mock()
    monkeypatch.setattr(records, "detach", detached)
    records.hook(other, "codex", {"session_id": "session-1", "cwd": str(source),
        "transcript_path": str(transcript), "hook_event_name": "Stop", "received_at": T3})
    assert detached.call_args.args[:2] == (target, TASK)
    assert not (repo.state / "S15P31E101-189" / "task.json").exists()


def test_subagent_stop_includes_child_start_usage(repo, tmp_path, monkeypatch):
    repo.bind(TASK)
    transcript = codex(tmp_path / "child.jsonl", tmp_path, session="child-1")
    monkeypatch.setattr(records, "detach", Mock())
    records.hook(repo.root, "codex", {"session_id": "parent-1", "agent_id": "child-1", "cwd": str(tmp_path),
        "agent_transcript_path": str(transcript), "hook_event_name": "SubagentStop", "received_at": T3})
    assert "입력 140 · 출력 14" in repo.report(TASK)
    assert "보조 1" in repo.report(TASK)


def test_claude_duplicate_stop_uses_response_identity(repo, tmp_path, monkeypatch):
    repo.bind(TASK)
    p = tmp_path / "claude.jsonl"
    p.write_text(json.dumps({"type": "assistant", "sessionId": "claude-1", "timestamp": T2,
        "message": {"id": "message-1", "model": "claude-model", "usage": {"input_tokens": 20}}}), encoding="utf-8")
    repo.link(TASK, "claude", "claude-1", tmp_path, p, since=T1)
    monkeypatch.setattr(records, "detach", Mock())
    payload = {"session_id": "claude-1", "cwd": str(tmp_path), "transcript_path": str(p), "hook_event_name": "Stop"}
    records.hook(repo.root, "claude", {**payload, "received_at": T2})
    records.hook(repo.root, "claude", {**payload, "received_at": T3})
    assert "- 응답: 1\n" in repo.report(TASK)


def test_install_respects_configured_hooks_path(repo):
    records.git(repo.root, "config", "core.hooksPath", ".custom hooks")
    records.install_git(repo.root)
    assert (repo.root / ".custom hooks/pre-push").exists()


def test_report_cannot_interleave_with_task_switch(repo, monkeypatch):
    snapshot = Mock(return_value="snapshot")
    monkeypatch.setattr(repo, "_report", snapshot)
    with records.lock(repo.state / "state.lock"):
        with pytest.raises(records.RecordError):
            repo.report(TASK)
    snapshot.assert_not_called()
    assert repo.report(TASK) == "snapshot"


def test_explicit_review_role_after_session_start_keeps_time_boundary(repo, tmp_path):
    repo.bind(TASK)
    source = tmp_path / "source"
    source.mkdir()
    transcript = codex(tmp_path / "session.jsonl", source)
    repo.link(TASK, "codex", "session-1", source, transcript, since=T1)
    repo.link(TASK, "codex", "session-1", source, transcript, role="review", since=T2)
    repo.link(TASK, "codex", "session-1", source, transcript)
    item = repo.links(TASK)[0]
    assert item["role"] == "review" and item["since"] == T1
    assert "리뷰 1" in repo.report(TASK)
