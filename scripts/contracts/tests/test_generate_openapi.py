"""generate_openapi.py가 계약을 쓴 뒤 웹 생성 타입도 다시 만드는지 본다(S15P31E101-770).

Gradle과 npm은 실행하지 않는다. subprocess.run을 가짜로 바꿔 호출 순서와 종료 코드만 확인한다.
python -m pytest scripts/contracts/tests -q로 실행한다.
"""

import importlib.util
import subprocess
from pathlib import Path

import pytest

SCRIPT = Path(__file__).resolve().parents[1] / "generate_openapi.py"


@pytest.fixture
def generate(tmp_path, monkeypatch):
    spec = importlib.util.spec_from_file_location("generate_openapi", SCRIPT)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    (tmp_path / "contracts").mkdir()
    (tmp_path / "web" / "node_modules").mkdir(parents=True)
    monkeypatch.setattr(module, "ROOT", tmp_path)
    monkeypatch.setattr(module, "BACKEND", tmp_path / "backend")
    monkeypatch.setattr(module, "CONTRACT", tmp_path / "contracts" / "openapi.json")
    monkeypatch.setattr(module, "WEB", tmp_path / "web")
    monkeypatch.setattr(module.shutil, "which", lambda name: "/usr/bin/npm" if name == "npm" else None)
    return module


def fake_run(module, calls, npm_returncode=0):
    def run(command, **kwargs):
        calls.append(command)
        if "gen:api" in command:
            return subprocess.CompletedProcess(command, npm_returncode)
        module.CONTRACT.write_text("{}", encoding="utf-8")
        return subprocess.CompletedProcess(command, 0)

    return run


def test_계약을_쓴_뒤_웹_생성_타입을_한_번_다시_만든다(generate, monkeypatch):
    calls = []
    monkeypatch.setattr(generate.subprocess, "run", fake_run(generate, calls))

    assert generate.main() == 0
    assert len(calls) == 2
    assert "gen:api" not in calls[0]
    assert calls[1] == ["/usr/bin/npm", "--prefix", str(generate.WEB), "run", "gen:api"]


def test_npm이_없으면_경고하고_성공으로_끝낸다(generate, monkeypatch, capsys):
    calls = []
    monkeypatch.setattr(generate.subprocess, "run", fake_run(generate, calls))
    monkeypatch.setattr(generate.shutil, "which", lambda name: None)

    assert generate.main() == 0
    assert all("gen:api" not in command for command in calls)
    assert "npm --prefix web run gen:api" in capsys.readouterr().err


def test_web_node_modules가_없으면_경고하고_성공으로_끝낸다(generate, monkeypatch, capsys):
    calls = []
    monkeypatch.setattr(generate.subprocess, "run", fake_run(generate, calls))
    (generate.WEB / "node_modules").rmdir()

    assert generate.main() == 0
    assert all("gen:api" not in command for command in calls)
    assert "npm --prefix web ci" in capsys.readouterr().err


def test_웹_생성_타입_생성이_실패하면_실패로_끝내고_계약은_남는다(generate, monkeypatch, capsys):
    calls = []
    monkeypatch.setattr(generate.subprocess, "run", fake_run(generate, calls, npm_returncode=3))

    assert generate.main() == 3
    assert generate.CONTRACT.read_text(encoding="utf-8") == "{}"
    assert "npm --prefix web run gen:api" in capsys.readouterr().err


def test_Gradle이_실패하면_웹_생성_타입을_만들지_않는다(generate, monkeypatch):
    calls = []

    def run(command, **kwargs):
        calls.append(command)
        return subprocess.CompletedProcess(command, 5)

    monkeypatch.setattr(generate.subprocess, "run", run)

    assert generate.main() == 5
    assert len(calls) == 1


def test_계약_파일을_쓰지_않으면_웹_생성_타입을_만들지_않는다(generate, monkeypatch):
    calls = []

    def run(command, **kwargs):
        calls.append(command)
        return subprocess.CompletedProcess(command, 0)

    monkeypatch.setattr(generate.subprocess, "run", run)

    assert generate.main() == 1
    assert len(calls) == 1
