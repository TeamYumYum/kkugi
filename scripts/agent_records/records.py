#!/usr/bin/env python3
"""작업별 세션 연결과 MR 기록. 원문 대화는 저장하거나 게시하지 않는다."""
from __future__ import annotations

import argparse
import contextlib
import datetime as dt
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time

sys.dont_write_bytecode = True
ROOT = Path(__file__).resolve().parents[2]
TASK = re.compile(r"S15P31E101-\d+")
SECTIONS = ("hooks 기록", "에이전트 기록")


class RecordError(Exception):
    pass


def run(args, cwd=None, **kwargs):
    result = subprocess.run(args, cwd=cwd, capture_output=True, text=True,
                            encoding="utf-8", timeout=30, **kwargs)
    if result.returncode:
        # CLI stderr can include URLs or credentials. Keep it out of hook logs.
        raise RecordError(f"{args[0]} 실행 실패(종료 {result.returncode})")
    return result.stdout


def git(root, *args):
    return run(["git", "-C", str(root), *args]).strip()


def now():
    return dt.datetime.now(dt.timezone.utc).isoformat()


def moment(value):
    result = dt.datetime.fromisoformat(value.replace("Z", "+00:00"))
    if result.tzinfo is None:
        raise RecordError("시각에는 시간대가 필요하다")
    return result


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    fd, name = tempfile.mkstemp(dir=path.parent, prefix=".records-", suffix=".tmp")
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as handle:
            json.dump(value, handle, ensure_ascii=False, indent=2)
            handle.write("\n")
        os.replace(name, path)
    finally:
        if os.path.exists(name):
            os.unlink(name)


@contextlib.contextmanager
def lock(path):
    """OS releases the advisory lock even if a detached worker dies."""
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("a+b") as handle:
        handle.seek(0, os.SEEK_END)
        if handle.tell() == 0:
            handle.write(b"0")
            handle.flush()
        handle.seek(0)
        try:
            if os.name == "nt":
                import msvcrt
                msvcrt.locking(handle.fileno(), msvcrt.LK_NBLCK, 1)
            else:
                import fcntl
                fcntl.flock(handle, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError as exc:
            raise RecordError("다른 기록 작업이 진행 중이다. 다음 hook에서 재시도한다") from exc
        try:
            yield
        finally:
            handle.seek(0)
            if os.name == "nt":
                msvcrt.locking(handle.fileno(), msvcrt.LK_UNLCK, 1)
            else:
                fcntl.flock(handle, fcntl.LOCK_UN)


def load_module(path, name):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


class Records:
    def __init__(self, root):
        self.root = Path(git(Path(root), "rev-parse", "--show-toplevel"))
        common = Path(git(self.root, "rev-parse", "--path-format=absolute", "--git-common-dir"))
        self.state = common / "harness" / "task-records"
        self.summary = load_module(self.root / ".harness/summary.py", "task_summary")
        self.collect = self.summary.load_module(self.root / ".harness/metrics/collect.py", "task_collect")
        self.common = self.summary.load_module(self.root / ".claude/hooks/harness_common.py", "task_common")

    def task(self, key=None):
        branch = git(self.root, "branch", "--show-current")
        keys = TASK.findall(branch)
        key = key or (keys[0] if len(keys) == 1 else None)
        if not key or not TASK.fullmatch(key) or keys != [key]:
            raise RecordError("현재 작업 브랜치의 Jira 키와 작업 키가 일치해야 한다")
        return key, branch

    def config_path(self, key):
        return self.state / key / "task.json"

    def config(self, key):
        config = read(self.config_path(key))
        if config["branch"] != self.task(key)[1]:
            raise RecordError("등록한 작업 브랜치와 다르다")
        return config

    def bind(self, key=None, mr=None, disable=False):
        key, branch = self.task(key)
        path = self.config_path(key)
        with lock(self.state / "state.lock"):
            config = read(path) if path.exists() else {"task": key, "branch": branch}
            if config["branch"] != branch:
                raise RecordError("같은 작업이 다른 브랜치에 등록되어 있다")
            config["worktree"] = str(self.root)
            if mr is not None:
                if mr < 1:
                    raise RecordError("MR 번호는 양수여야 한다")
                config["mr"] = mr
            if disable:
                config.pop("mr", None)
            write(path, config)
        return config

    def links(self, key):
        return [read(p) for p in sorted((self.state / key / "sessions").glob("*.json"))]

    def transcript(self, tool, session, path=None):
        if path:
            result = Path(path).resolve()
        elif tool == "codex":
            paths = list((self.collect.codex_home() / "sessions").glob(f"**/rollout-*{session}.jsonl"))
            if len(paths) != 1:
                raise RecordError("세션 로그를 하나로 찾을 수 없다. --transcript를 지정한다")
            result = paths[0].resolve()
        else:
            raise RecordError("Claude 세션에는 --transcript가 필요하다")
        if result.suffix != ".jsonl" or not result.is_file():
            raise RecordError("읽을 수 있는 .jsonl 세션 로그가 필요하다")
        return result

    def events(self, link):
        path = Path(link["transcript"])
        if not path.is_file():
            raise RecordError("연결된 세션 로그가 없다. MR 갱신을 보류한다")
        if link["tool"] == "codex":
            root, events = self.collect.codex_session_records(path, [link["source"]])
            if not root or not events or events[0]["session"] != link["session"]:
                raise RecordError("세션 ID·원본 폴더·로그 형식이 맞지 않는다")
            return events
        # Read metadata and usage only. One assistant message can have multiple streaming blocks.
        messages = {}
        with path.open(encoding="utf-8") as handle:
            for line in handle:
                try:
                    record = json.loads(line)
                except ValueError:
                    continue
                if record.get("sessionId") not in (None, link["session"]):
                    raise RecordError("Claude 세션 ID가 다르다")
                msg = record.get("message")
                if record.get("type") == "assistant" and isinstance(msg, dict) and isinstance(msg.get("usage"), dict):
                    identity = msg.get("id") or record.get("uuid")
                    if identity and record.get("timestamp"):
                        messages[identity] = (record["timestamp"], msg.get("model", "unknown"),
                                              self.common._message_usage(msg["usage"]))
        totals, events = {}, []
        for stamp, model, usage in sorted(messages.values()):
            self.collect.add_usage(totals, {model: usage})
            events.append({"ts": stamp, "event": "usage", "usage": json.loads(json.dumps(totals))})
        # Actual response count comes from Stop invocations, never assistant tool-call blocks.
        for event in link.get("stops", []):
            events.append({"ts": event["ts"], "event": "stop"})
        return sorted(events, key=lambda e: moment(e["ts"]))

    def link(self, key, tool, session, source, transcript=None, role=None, since=None):
        self.config(key)
        if not re.fullmatch(r"[A-Za-z0-9_-]{1,160}", session):
            raise RecordError("세션 ID 형식이 올바르지 않다")
        source = str(Path(source).resolve())
        path = self.transcript(tool, session, transcript)
        identity = hashlib.sha256(f"{tool}:{session}".encode()).hexdigest()
        dest = self.state / key / "sessions" / f"{identity}.json"
        with lock(self.state / "state.lock"):
            history = []
            if dest.exists():
                existing = read(dest)
                if existing["source"] != source or existing["transcript"] != str(path):
                    raise RecordError("기존 세션 연결과 다르다. 종료 후 새 세션으로 연결한다")
                if "until" not in existing:
                    if role is not None and role != existing["role"]:
                        existing["role"] = role
                        write(dest, existing)
                    return existing
                history = existing.get("history", []) + [{k: v for k, v in existing.items() if k != "history"}]
            start = since or now()
            moment(start)
            if moment(start) > moment(now()):
                raise RecordError("미래 시각에는 연결할 수 없다")
            if history and any(moment(start) < moment(item["until"]) for item in history):
                raise RecordError("이미 집계한 작업 구간과 겹친다")
            link = {"session": session, "tool": tool, "role": role or "implementation", "source": source,
                    "transcript": str(path), "since": start, "stops": []}
            if history:
                link["history"] = history
            events = self.events(link)
            baseline = {}
            for e in events:
                if moment(e["ts"]) <= moment(start) and "usage" in e:
                    baseline = e["usage"]
            link["baseline"] = baseline
            # A single active link per source session across this repository's tasks.
            for old in self.state.glob(f"*/sessions/{identity}.json"):
                previous = read(old)
                if "until" not in previous:
                    if moment(start) < moment(previous["since"]):
                        raise RecordError("기존 작업보다 이른 시각으로 이동할 수 없다")
                    previous["until"] = start
                    write(old, previous)
            write(dest, link)
        return link

    def report(self, key):
        # A task switch must not close a segment halfway through this snapshot.
        with lock(self.state / "state.lock"):
            return self._report(key)

    def _report(self, key):
        config = self.config(key)
        branch, lines = config["branch"], []
        links = self.links(key)
        if not links:
            raise RecordError("연결된 세션이 없다. link로 구현·리뷰 세션을 등록한다")
        cumulative = {}
        segments = [segment for link in links for segment in link.get("history", []) + [link]]
        for link in sorted(segments, key=lambda item: moment(item["since"])):
            events = self.events(link)
            end, start = moment(link.get("until", now())), moment(link["since"])
            current = link["baseline"]
            base = {"session": f"{link['tool']}:{link['session']}", "tool": link["tool"], "branch": branch}
            lines.append(json.dumps({**base, "ts": link["since"], "event": "start"}))
            for e in events:
                stamp = moment(e["ts"])
                if stamp <= end and "usage" in e:
                    current = e["usage"]
                if start < stamp <= end and e["event"] == "stop":
                    lines.append(json.dumps({**base, "ts": e["ts"], "event": "stop"}))
            delta = {model: {field: max(counts[field] - link["baseline"].get(model, {}).get(field, 0), 0)
                             for field in self.collect.USAGE_FIELDS} for model, counts in current.items()}
            totals = cumulative.setdefault(base["session"], {})
            self.collect.add_usage(totals, delta)
            lines.append(json.dumps({**base, "ts": end.isoformat(), "event": "usage", "usage": totals}))
        summary = self.collect.summarize_sessions(lines, branch)
        config_repo = self.common.load_config(self.root)
        base = "origin/" + (config_repo.get("integration_branch") or "main")
        commits = self.summary.branch_commits(self.common, self.collect, self.root, base)
        if commits is None:
            raise RecordError("기준 브랜치가 없어 커밋 기록을 검증할 수 없다")
        missing = len(self.collect.unrecorded_commits(commits, summary["intervals"]))
        agent = self.collect.agent_markdown(summary, missing, len(commits), self.collect.merged_pricing(config_repo))
        roles = {role: sum(link["role"] == role for link in links) for role in ("implementation", "review", "helper")}
        agent += "\n- 작업 연결: 구현 {implementation} · 리뷰 {review} · 보조 {helper}\n".format(**roles)
        agent += "- 집계 범위: 이 PC에서 명시적으로 연결한 세션의 연결 시각 이후 기록. 진행 중인 응답은 완료 전에는 빠질 수 있다.\n"
        hooks, _ = self.summary.events_report(self.common, self.collect, self.root, branch)
        return hooks + "\n" + agent

    def api(self, route, payload=None):
        args = ["glab", "api", "--hostname", "lab.ssafy.com", route]
        kwargs = {}
        if payload is not None:
            args += ["--method", "PUT", "--header", "Content-Type: application/json", "--input", "-"]
            kwargs["input"] = json.dumps(payload, ensure_ascii=False)
        return json.loads(run(args, self.root, **kwargs))

    def sync(self, key, expected_sha=None):
        config = self.config(key)
        if not config.get("mr"):
            return False
        origin = git(self.root, "remote", "get-url", "origin")
        if origin not in ("https://lab.ssafy.com/s15-final/S15P31E101.git",
                          "git@lab.ssafy.com:s15-final/S15P31E101.git"):
            raise RecordError("승인된 kkugi origin이 아니다")
        with lock(self.state / key / "sync.lock"):
            report = self.report(key)
            route = f"projects/s15-final%2FS15P31E101/merge_requests/{config['mr']}"
            mr = self.api(route)
            if mr["state"] != "opened" or mr["source_branch"] != config["branch"] or mr["target_branch"] != "main":
                raise RecordError("열린 MR의 작업 브랜치·대상이 다르다")
            if expected_sha and mr["sha"] != expected_sha:
                raise RecordError("아직 Push 결과가 원격 MR에 반영되지 않았다")
            body = update_body(mr.get("description") or "", report)
            if body != mr.get("description"):
                if self.api(route).get("description") != mr.get("description"):
                    raise RecordError("MR 본문이 바뀌어 갱신을 보류한다")
                self.api(route, {"description": body})
            write(self.state / key / "status.json", {"ok": True, "at": now()})
        return True


def sections(text):
    """Ignore headings inside fenced code. Duplicate summary headings are ambiguous."""
    found, offset, fence = [], 0, None
    for line in text.splitlines(keepends=True):
        marker = re.match(r"^\s{0,3}(`{3,}|~{3,})", line)
        if marker:
            token = marker[1]
            if fence is None:
                fence = token
            elif token[0] == fence[0] and len(token) >= len(fence):
                fence = None
        elif fence is None and line.startswith("## "):
            found.append((line[3:].strip(), offset))
        offset += len(line)
    if fence is not None:
        raise RecordError("닫히지 않은 코드 블록이 있어 MR 갱신을 보류한다")
    return [(name, pos, found[i+1][1] if i+1 < len(found) else len(text))
            for i, (name, pos) in enumerate(found)]


def update_body(body, report):
    replacements = {name: report[start:end].strip()+"\n\n" for name, start, end in sections(report)}
    result = body
    spans = sections(body)
    for name in SECTIONS:
        if sum(title == name for title, _, _ in spans) > 1:
            raise RecordError("중복된 MR 집계 절이 있다")
    for name, start, end in reversed(spans):
        if name in SECTIONS:
            result = result[:start]+replacements.pop(name)+result[end:]
    return result.rstrip()+"\n\n"+"".join(replacements.values()) if replacements else result


def detach(root, key, expected_sha=None):
    args = [sys.executable, str(Path(__file__).resolve()), "--target", str(root), "refresh", "--task", key]
    if expected_sha:
        args += ["--wait-sha", expected_sha]
    kwargs = {"creationflags": subprocess.CREATE_NO_WINDOW | subprocess.CREATE_NEW_PROCESS_GROUP} if os.name == "nt" else {"start_new_session": True}
    subprocess.Popen(args, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                     close_fds=True, cwd=root, **kwargs)


def detach_capture(root, tool, payload):
    # Stop includes the last assistant message and prompts. Never pass them to another process.
    allowed = ("session_id", "agent_id", "transcript_path", "agent_transcript_path", "cwd", "hook_event_name", "turn_id")
    safe = {key: payload[key] for key in allowed if isinstance(payload.get(key), str)}
    safe["received_at"] = now()
    args = [sys.executable, str(Path(__file__).resolve()), "--target", str(root),
            "capture", "--tool", tool, "--payload", json.dumps(safe, ensure_ascii=False)]
    kwargs = {"creationflags": subprocess.CREATE_NO_WINDOW | subprocess.CREATE_NEW_PROCESS_GROUP} if os.name == "nt" else {"start_new_session": True}
    subprocess.Popen(args, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                     close_fds=True, cwd=root, **kwargs)


def hook(root, tool, payload):
    records = Records(root)
    key = None
    if tool != "git" and isinstance(payload.get("session_id"), str):
        identity = hashlib.sha256(f"{tool}:{payload['session_id']}".encode()).hexdigest()
        active = [p for p in records.state.glob(f"*/sessions/{identity}.json") if "until" not in read(p)]
        if len(active) > 1:
            raise RecordError("세션이 여러 작업에 연결되어 있어 자동 수집을 보류한다")
        if active:
            key = active[0].parent.parent.name
            config = read(records.config_path(key))
            if config.get("worktree"):
                records = Records(config["worktree"])
                root = records.root
    key, _ = records.task(key)
    records.bind(key)
    if tool != "git":
        session = payload.get("agent_id") or payload.get("session_id")
        path = payload.get("agent_transcript_path") or payload.get("transcript_path")
        source = payload.get("cwd") or root
        role = "helper" if payload.get("agent_id") else "implementation"
        for existing in records.links(key):
            if existing["session"] == session and existing["tool"] == tool:
                role = existing["role"]
                source = existing["source"]
                path = path or existing["transcript"]
                break
        since = payload.get("received_at")
        if payload.get("agent_id") and not any(item["session"] == session for item in records.links(key)):
            # Some runtimes deliver only SubagentStop. Its transcript belongs to this child,
            # so use the child's actual start rather than the parent's entire lifetime.
            with Path(path).open(encoding="utf-8") as handle:
                first = json.loads(handle.readline())
            since = (moment(first["timestamp"])-dt.timedelta(microseconds=1)).isoformat()
        link = records.link(key, tool, session, source, path, role, since)
        if tool == "claude" and payload.get("hook_event_name") == "Stop":
            identity_turn = payload.get("turn_id")
            if not identity_turn:
                with Path(link["transcript"]).open(encoding="utf-8") as handle:
                    for line in handle:
                        try:
                            event = json.loads(line)
                        except ValueError:
                            continue
                        if event.get("type") == "assistant" and isinstance(event.get("message"), dict):
                            identity_turn = event["message"].get("id") or event.get("uuid") or identity_turn
            if not identity_turn:
                raise RecordError("완료 응답 식별자가 없어 응답 수 기록을 보류한다")
            with lock(records.state / "state.lock"):
                identity = hashlib.sha256(f"{tool}:{session}".encode()).hexdigest()
                dest = records.state / key / "sessions" / f"{identity}.json"
                link = read(dest)
                if not any(item["id"] == identity_turn for item in link["stops"]):
                    link["stops"].append({"id": identity_turn, "ts": payload.get("received_at") or now()})
                    write(dest, link)
    detach(root, key, git(root, "rev-parse", "HEAD") if tool == "git" else None)


def install_git(root):
    hooks = Path(git(root, "rev-parse", "--path-format=absolute", "--git-path", "hooks"))
    dest = hooks / "pre-push"
    content = '''#!/bin/sh
# kkugi-agent-records-v1
# Record collection never blocks a push and does not replace another hook.
root=$(git rev-parse --show-toplevel 2>/dev/null) || exit 0
if [ -f "$root/scripts/agent_records/records.py" ]; then
  if command -v python >/dev/null 2>&1; then py=python; else py=python3; fi
  "$py" "$root/scripts/agent_records/records.py" --target "$root" hook --tool git >/dev/null 2>&1 || :
fi
exit 0
'''
    hooks.mkdir(parents=True, exist_ok=True)
    if dest.exists():
        if dest.read_text(encoding="utf-8") == content:
            return
        raise RecordError("기존 pre-push hook이 있어 설치하지 않았다. 기존 hook에서 명령을 연결한다")
    with dest.open("x", encoding="utf-8", newline="\n") as handle:
        handle.write(content)
    dest.chmod(dest.stat().st_mode | 0o111)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", type=Path, default=ROOT)
    sub = parser.add_subparsers(dest="command", required=True)
    bind = sub.add_parser("bind", help="작업 등록; --mr로 이 PC의 MR 자동 갱신 활성화")
    bind.add_argument("--mr", type=int)
    bind.add_argument("--disable-sync", action="store_true")
    link = sub.add_parser("link", help="다른 저장소에서 시작한 구현·리뷰 세션 연결")
    link.add_argument("--tool", choices=("codex", "claude"), required=True)
    link.add_argument("--session", default=os.environ.get("CODEX_THREAD_ID"))
    link.add_argument("--source", type=Path, default=Path.cwd())
    link.add_argument("--transcript")
    link.add_argument("--role", choices=("implementation", "review", "helper"))
    link.add_argument("--since", help="집계 시작 ISO 시각(기본 현재 시각)")
    sub.add_parser("report")
    refresh = sub.add_parser("refresh", help="로컬 기록 생성과 연결된 MR 갱신")
    refresh.add_argument("--wait-sha", help=argparse.SUPPRESS)
    h = sub.add_parser("hook")
    h.add_argument("--tool", choices=("codex", "claude", "git"), required=True)
    capture = sub.add_parser("capture", help=argparse.SUPPRESS)
    capture.add_argument("--tool", choices=("codex", "claude", "git"), required=True)
    capture.add_argument("--payload", required=True, help=argparse.SUPPRESS)
    sub.add_parser("install-git-hook")
    for p in (bind, link, refresh, sub.choices["report"]):
        p.add_argument("--task")
    args = parser.parse_args(argv)
    try:
        if args.command == "hook":
            payload = {} if args.tool == "git" else json.loads(sys.stdin.read().lstrip("\ufeff") or "{}")
            if not isinstance(payload, dict):
                raise RecordError("hook 입력은 객체여야 한다")
            detach_capture(args.target, args.tool, payload)
        elif args.command == "capture":
            try:
                hook(args.target, args.tool, json.loads(args.payload))
            except Exception:
                try:
                    records = Records(args.target)
                    key, _ = records.task()
                    write(records.state / key / "status.json", {"ok": False, "at": now(), "reason": "세션 연결 실패. link와 refresh로 재시도한다"})
                except Exception:
                    pass
                raise
        elif args.command == "install-git-hook":
            install_git(args.target)
        else:
            records = Records(args.target)
            key, _ = records.task(args.task)
            if args.command == "bind":
                records.bind(key, args.mr, args.disable_sync)
            elif args.command == "link":
                if not args.session:
                    raise RecordError("--session 또는 CODEX_THREAD_ID가 필요하다")
                records.link(key, args.tool, args.session, args.source, args.transcript, args.role, args.since)
            elif args.command == "report":
                sys.stdout.write(records.report(key))
            else:
                try:
                    if args.wait_sha:
                        for _ in range(12):
                            time.sleep(5)
                            try:
                                records.sync(key, args.wait_sha)
                                break
                            except RecordError as exc:
                                if "아직 Push" not in str(exc):
                                    raise
                        else:
                            raise RecordError("Push 반영 대기 만료. 다음 hook에서 재시도한다")
                    else:
                        records.sync(key)
                    report = records.report(key)
                    output = records.state / key / "report.md"
                    output.parent.mkdir(parents=True, exist_ok=True)
                    # Local preview is also serialized with the MR writer.
                    with lock(records.state / key / "sync.lock"):
                        output.write_text(report, encoding="utf-8")
                    write(records.state / key / "status.json", {"ok": True, "at": now(),
                          "mr_sync_enabled": bool(records.config(key).get("mr"))})
                except Exception:
                    write(records.state / key / "status.json", {"ok": False, "at": now(), "reason": "기록 또는 MR 갱신 실패. refresh로 재시도한다"})
                    raise
        return 0
    except Exception as exc:
        if args.command == "hook":
            return 0
        print(f"오류: {exc if isinstance(exc, RecordError) else '기록을 읽거나 갱신하지 못했다'}", file=sys.stderr)
        return 2
    finally:
        if args.command == "hook":
            print("{}")


if __name__ == "__main__":
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8")
    sys.exit(main())
