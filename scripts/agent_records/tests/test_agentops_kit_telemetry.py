"""`.harness/agentops.py` push falls back to the kit 0.4.0 telemetry settings (S15P31E101-227).

`telemetry setup` removes plaintext OTLP headers from Claude Code settings, so agentops must find the collector and
token in harness.json and the user credentials file. Run with python -m pytest scripts/agent_records/tests -q.
Only a loopback collector is used.
"""
import importlib.util
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import shutil
import subprocess
import threading

import pytest

SOURCE = Path(__file__).resolve().parents[3]
SECRET = "Bearer secret-sentinel"
OTEL = ("OTEL_EXPORTER_OTLP_ENDPOINT", "OTEL_EXPORTER_OTLP_LOGS_ENDPOINT",
        "OTEL_EXPORTER_OTLP_HEADERS", "OTEL_EXPORTER_OTLP_LOGS_HEADERS")


@pytest.fixture
def collector():
    seen = []

    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *args):
            pass

        def do_POST(self):  # noqa: N802
            self.rfile.read(int(self.headers["Content-Length"]))
            seen.append(self.headers.get("Authorization"))
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(b"{}")

    server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    yield f"http://127.0.0.1:{server.server_address[1]}", seen
    server.shutdown()
    server.server_close()


@pytest.fixture
def consumer(tmp_path, monkeypatch):
    root = tmp_path / "consumer"
    root.mkdir()
    for args in (["init", "-q"], ["config", "user.name", "Fixture"], ["config", "user.email", "fixture@example.invalid"]):
        subprocess.run(["git", "-C", str(root), *args], check=True, capture_output=True)
    for directory in (".harness", ".claude/hooks"):
        shutil.copytree(SOURCE / directory, root / directory, ignore=shutil.ignore_patterns("__pycache__"))
    subprocess.run(["git", "-C", str(root), "add", "."], check=True, capture_output=True)
    subprocess.run(["git", "-C", str(root), "commit", "-qm", "fixture"], check=True, capture_output=True)  # Store reads HEAD
    for name in OTEL:
        monkeypatch.delenv(name, raising=False)
    monkeypatch.setenv("APPDATA", str(tmp_path / "appdata"))  # kit credentials location (Windows)
    monkeypatch.setenv("XDG_CONFIG_HOME", str(tmp_path / "appdata"))  # and POSIX
    spec = importlib.util.spec_from_file_location("agentops_under_test", root / ".harness" / "agentops.py")
    agentops = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(agentops)
    return root, tmp_path / "appdata" / "harness" / "credentials.json", agentops


def configure(root, telemetry):
    (root / "harness.json").write_text(json.dumps({"project_name": "demo", **({"telemetry": telemetry} if telemetry else {})}),
                                       encoding="utf-8")


def credentials(path, endpoint, value=SECRET):
    path.parent.mkdir(parents=True)
    path.write_text(json.dumps({"endpoints": {endpoint: {"headers": {"Authorization": value}}}}), encoding="utf-8")


def store_with_event(agentops, root):
    store = agentops.Store(root)
    store.emit("heartbeat", {"status": "watching", "interval_sec": 30})
    return store


def test_kit_settings_supply_endpoint_and_token(consumer, collector):
    root, creds, agentops = consumer
    url, seen = collector
    configure(root, {"endpoint": url})
    credentials(creds, url)
    state = agentops.push(store_with_event(agentops, root))
    assert state["status"] == "delivered"
    assert seen == [SECRET]
    assert not (root / ".claude" / "hooks" / "__pycache__").exists()  # kit check would report it


def test_environment_still_wins(consumer, collector, monkeypatch):
    root, creds, agentops = consumer
    url, seen = collector
    configure(root, {"endpoint": "https://unused.example"})
    credentials(creds, url, "Bearer from-file")
    monkeypatch.setenv("OTEL_EXPORTER_OTLP_ENDPOINT", url)
    monkeypatch.setenv("OTEL_EXPORTER_OTLP_HEADERS", "Authorization=Bearer%20from-env")
    agentops.push(store_with_event(agentops, root))
    assert seen == ["Bearer from-env"]


def test_unconfigured_or_disabled_keeps_old_error(consumer):
    root, creds, agentops = consumer
    for telemetry in (None, {"endpoint": "https://collector.example", "harness_events": False}):
        configure(root, telemetry)
        with pytest.raises(agentops.EvidenceError, match="OTLP endpoint unavailable"):
            agentops.push(store_with_event(agentops, root))


def test_broken_credentials_do_not_leak(consumer, collector):
    root, creds, agentops = consumer
    url, seen = collector
    configure(root, {"endpoint": url})
    creds.parent.mkdir(parents=True)
    creds.write_text('{"endpoints": {"' + SECRET, encoding="utf-8")
    with pytest.raises(agentops.EvidenceError) as caught:
        agentops.push(store_with_event(agentops, root))
    assert "secret-sentinel" not in str(caught.value)
    assert seen == []


def test_dry_run_needs_no_network(consumer, collector):
    root, creds, agentops = consumer
    url, seen = collector
    configure(root, {"endpoint": url})
    result = agentops.push(store_with_event(agentops, root), dry_run=True)
    assert result["pending"] == 1
    assert seen == []
