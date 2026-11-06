import copy
import hashlib
import importlib.util
import json
from dataclasses import replace
from decimal import Decimal

import pytest

from ai.app.services.rag_evidence import digest, text_hash
from ml.rag_generation import artifacts
from ml.rag_generation import run_openai as runner
from ml.rag_generation.ledger import Ledger, exclusive_lock


def test_reservation_budget_and_duplicate_survive_reload(tmp_path):
    path = tmp_path / "ledger.jsonl"
    ledger = Ledger(path, budget=Decimal("0.4"))
    ledger.reserve("generate", "first", "hash", Decimal("0.3036"))
    with pytest.raises(ValueError, match="unresolved"):
        Ledger(path, budget=Decimal("0.4")).reserve("generate", "second", "hash", Decimal("0.3036"))
    ledger.settle("generate", "first", Decimal("0.1"))
    with pytest.raises(ValueError, match="budget"):
        ledger.reserve("generate", "second", "hash", Decimal("0.3036"))
    with pytest.raises(ValueError, match="duplicate"):
        Ledger(path).reserve("generate", "first", "hash", Decimal("0.3036"))
    assert Ledger(path).cost == Decimal("0.1")


def test_invalid_settlement_does_not_release_reservation(tmp_path):
    ledger = Ledger(tmp_path / "ledger.jsonl")
    ledger.reserve("generate", "q", "hash", "0.3036")
    for bad in ("-1", "NaN", "0.3037"):
        with pytest.raises(ValueError):
            ledger.settle("generate", "q", bad)
    assert Ledger(ledger.path).reserved == Decimal("0.3036")


def test_request_count_lock_and_incomplete_journal(tmp_path):
    ledger = Ledger(tmp_path / "ledger.jsonl", max_calls=1, max_counts=1)
    ledger.reserve("count", "q", "hash", 0)
    ledger.settle("count", "q", 0)
    with pytest.raises(ValueError, match="count_limit"):
        ledger.reserve("count", "q2", "hash", 0)
    with exclusive_lock(tmp_path):
        with pytest.raises(FileExistsError):
            with exclusive_lock(tmp_path): pass
    with ledger.path.open("ab") as f: f.write(b"{")
    with pytest.raises(ValueError, match="incomplete"):
        Ledger(ledger.path)


@pytest.fixture
def package(tmp_path, monkeypatch):
    monkeypatch.setattr(runner, "authorization_root", lambda: tmp_path / "authorizations")
    data = tmp_path / "data"
    data.mkdir()
    docs, chunks = [], []
    for i in range(80):
        text = f"제공량 {i}의 합성 근거입니다."
        d = dict(id=f"D{i:02}", text=text, title="합성 근거", version="fixture", source_id="S",
            source_hash="source", source_url="https://example.invalid/source", source_start=0, source_end=100)
        docs.append(d)
        chunks.append(dict(d, doc_id=d["id"], document_hash=text_hash(text), start=0, end=len(text),
            id=digest([d["id"], digest(d), 0, len(text)])[:24]))
    corpus = dict(version="fixture", documents=docs)
    monkeypatch.setattr(artifacts, "CORPUS_HASH", digest(corpus))
    monkeypatch.setattr(artifacts, "CHUNKS_HASH", digest(chunks))
    queries = []
    for split, size in (("dev", 40), ("final", 20)):
        cases = []
        for i in range(1, size + 1):
            qid = f"GEN-{split.upper()}-{i:02}"
            q = dict(id=qid, category="answerable", question=f"제공량 질문 {qid}", human_review_status="approved")
            cases.append(q)
            scores = {c["id"]: (0.0 if qid == "GEN-DEV-33" else 1.0) for c in chunks}
            queries.append(dict(id=qid, question=q["question"], scores=scores,
                ordered_ids=[c["id"] for c in chunks], selected_ids=[c["id"] for c in chunks[:5]]))
        runner.save(data / (split + ".json"), dict(split=split, review_status="human_reviewed", cases=cases))
    runner.save(data / "retrieval.json", dict(policy=artifacts.POLICY, search_code_hash=artifacts.SEARCH_CODE_HASH,
        corpus=corpus, chunks=chunks, cases=queries))
    runner.save(data / "manifest.json", dict(files={p.name: runner.file_hash(p) for p in data.iterdir()}))
    monkeypatch.setattr(runner, "APPROVED_MANIFEST", runner.file_hash(data / "manifest.json"))
    approval = tmp_path / "approval.json"
    runner.save(approval, dict(authorized=True, accept_unknown_count_pricing=True, authorization_id=runner.AUTHORIZATION_ID, model=runner.MODEL, dataset_manifest_sha256=runner.APPROVED_MANIFEST,
        budget_usd="2.00", max_calls=60, input_limit=6000, output_limit=800))
    readiness = tmp_path / "readiness.json"
    runner.save(readiness, dict(model=runner.MODEL, model_access_confirmed=True, count_pricing_verified=True,
        data_transfer_reviewed=True, count_cost_usd="0", input_price_per_million="0.75",
        output_price_per_million="4.50", pricing_evidence="synthetic test fixture; not production evidence"))
    bundle = tmp_path / "bundle"
    runner.prepare(data, bundle, approval)
    return data, bundle, approval, readiness


def test_approval_input_code_and_readiness_guards(package, monkeypatch):
    data, bundle, approval, readiness = package
    assert runner.verify_bundle(bundle)[0]["model"] == runner.MODEL
    r = runner.read(readiness)
    r["count_pricing_verified"] = False
    readiness.write_text(json.dumps(r))
    with pytest.raises(ValueError, match="readiness"):
        runner.verify_readiness(readiness)
    approval.write_text("{}")
    with pytest.raises(ValueError, match="changed"):
        runner.verify_bundle(bundle)


@pytest.mark.parametrize("target", ["question", "manifest", "code"])
def test_frozen_input_changes_fail_before_network(package, monkeypatch, target):
    data, bundle, _, _ = package
    if target == "code": monkeypatch.setattr(runner, "code_hash", lambda: "changed")
    else:
        p = data / ("manifest.json" if target == "manifest" else "dev.json")
        p.write_text("{}")
    with pytest.raises(ValueError):
        runner.verify_bundle(bundle)


def test_unknown_count_pricing_requires_matching_explicit_approval(package):
    _, _, _, path = package
    ready = runner.read(path)
    ready.update(count_pricing_verified=False, count_cost_usd=None, accept_unknown_count_pricing=True)
    with pytest.raises(ValueError, match="readiness"):
        runner.validate_readiness(ready)
    assert runner.validate_readiness(ready, count_risk_authorized=True)["count_cost_usd"] is None
    ready["accept_unknown_count_pricing"] = False
    with pytest.raises(ValueError, match="readiness"):
        runner.validate_readiness(ready, count_risk_authorized=True)


def test_accepted_unknown_fee_is_never_reported_as_free(package):
    _, bundle, _, path = package
    ready = runner.read(path)
    ready.update(count_pricing_verified=False, count_cost_usd=None, accept_unknown_count_pricing=True)
    path.write_text(json.dumps(ready))
    transport, _ = _transport()
    result = runner.run(bundle, "dev", path, settings=_execution_settings(), transport=transport)
    assert not result["aborted"]
    assert result["cost_scope"] == "generation_only"
    assert result["count_pricing_verified"] is False and result["count_cost_usd"] is None


def _execution_settings():
    from ai.app.config import load_settings
    return replace(load_settings(), openai_api_key="synthetic-only", openai_model=runner.MODEL)


def _transport(kind="ok", mutate=None):
    httpx = pytest.importorskip("httpx", reason="execution additionally verified in the existing AI environment")
    seen = []

    def handler(r):
        seen.append(r.url.path)
        payload = json.loads(r.content)
        if r.url.path.endswith("input_tokens"):
            if mutate: mutate()
            return httpx.Response(200, json=dict(object="response.input_tokens", input_tokens=20))
        u = dict(input_tokens=20, output_tokens=30, total_tokens=50)
        if kind == "timeout": raise httpx.ReadTimeout("synthetic-only", request=r)
        if kind == "usage": u = None
        if kind == "mismatch": u = dict(input_tokens=21, output_tokens=30, total_tokens=51)
        evidence = json.loads(payload["input"])["evidence"]
        text = json.dumps(dict(status="answered", claims=[dict(text="합성 근거입니다.",
            citation_ids=[evidence[0]["id"]])], clarification=""), ensure_ascii=False)
        if kind == "json": text = "invalid json"
        return httpx.Response(200, json=dict(model=runner.MODEL, service_tier="default", status="completed",
            error=None, incomplete_details=None, usage=u, output=[dict(type="message", status="completed",
                role="assistant", content=[dict(type="output_text", text=text, annotations=[])])]))

    return httpx.MockTransport(handler), seen


def test_mock_full_stage_counts_and_final_review_gate(package):
    _, bundle, _, ready = package
    transport, seen = _transport()
    result = runner.run(bundle, "dev", ready, settings=_execution_settings(), transport=transport)
    assert len(result["rows"]) == 40 and result["generation_attempts"] == result["count_attempts"] == 39
    assert result["rows"][32]["status"] == "insufficient_evidence"
    assert not result["aborted"] and result["mode"] == "mock"
    assert all(s["quality_rate"] is None for s in result["summary"].values())
    with pytest.raises(FileNotFoundError):
        runner.run(bundle, "final", ready, settings=_execution_settings(), transport=transport)
    runner.save(bundle / "development-review.json", dict(development_result_sha256=runner.file_hash(bundle / "dev.json"),
        reviewer="synthetic test review", continue_unchanged=True))
    final = runner.run(bundle, "final", ready, settings=_execution_settings(), transport=transport)
    assert len(final["rows"]) == 20 and final["generation_attempts"] == 20
    assert len(seen) == 118 and Ledger(runner.authorization_dir() / "ledger.jsonl").calls == 59
    before = len(seen)
    with pytest.raises(FileExistsError):
        runner.run(bundle, "dev", ready, settings=_execution_settings(), transport=transport)
    assert len(seen) == before


@pytest.mark.parametrize("kind", ["timeout", "usage", "mismatch", "json"])
def test_failures_keep_full_denominator_and_no_retry(package, kind):
    _, bundle, _, ready = package
    transport, seen = _transport(kind)
    result = runner.run(bundle, "dev", ready, settings=_execution_settings(), transport=transport)
    assert result["aborted"] and len(result["rows"]) == 40
    assert result["generation_attempts"] == 1 and len(seen) == 2
    assert result["rows"][1]["error_code"] == "not_executed_after_abort"
    ledger = Ledger(runner.authorization_dir() / "ledger.jsonl")
    assert (ledger.reserved == Decimal("0.3036")) is (kind in ("timeout", "usage"))


def test_input_mutation_after_count_never_generates(package):
    data, bundle, _, ready = package
    transport, seen = _transport(mutate=lambda: (data / "dev.json").write_text("{}"))
    result = runner.run(bundle, "dev", ready, settings=_execution_settings(), transport=transport)
    assert result["aborted"] and result["generation_attempts"] == 0 and len(seen) == 1


def test_actual_live_is_off_by_default(package):
    pytest.importorskip("httpx", reason="AI environment executes the offline run gate")
    _, bundle, _, ready = package
    with pytest.raises(ValueError, match="live_not_authorized"):
        runner.run(bundle, "dev", ready, settings=_execution_settings())


def test_new_bundle_and_copied_approval_cannot_reset_budget(package, tmp_path):
    data, bundle, approval, _ = package
    copied_approval = tmp_path / "approval-copy.json"
    copied_approval.write_bytes(approval.read_bytes())
    with pytest.raises(FileExistsError):
        runner.prepare(data, tmp_path / "second-bundle", copied_approval)
    second = tmp_path / "copied-bundle"
    second.mkdir()
    (second / "frozen.json").write_bytes((bundle / "frozen.json").read_bytes())
    with pytest.raises(ValueError, match="changed"):
        runner.verify_bundle(second)
    ledger = Ledger(runner.authorization_dir() / "ledger.jsonl")
    ledger.reserve("generate", "GEN-DEV-01", "hash", "0.3036")
    # A result directory has no authority to erase the approval-scoped request history.
    assert not (bundle / "ledger.jsonl").exists()
    with pytest.raises(ValueError, match="unresolved"):
        Ledger(runner.authorization_dir() / "ledger.jsonl").reserve("generate", "GEN-DEV-02", "hash", "0.3036")


def test_verified_data_bytes_are_the_only_parsed_bytes(package, monkeypatch):
    from pathlib import Path
    data, _, _, _ = package
    target = data / "dev.json"
    original = target.read_bytes()
    tampered = json.loads(original)
    tampered["cases"][0]["question"] = "unapproved transfer"
    attempts = []
    read_bytes = Path.read_bytes

    def alternate(p):
        if p == target:
            attempts.append(p)
            return original if len(attempts) == 1 else json.dumps(tampered).encode()
        return read_bytes(p)

    monkeypatch.setattr(Path, "read_bytes", alternate)
    loaded, _ = runner.load_dataset(data)
    assert len(attempts) == 1
    assert loaded["dev"]["cases"][0]["question"] != "unapproved transfer"


def test_mlflow_upload_is_compact_and_mock_quality_stays_unmeasured():
    from ml.rag_generation.track_openai import compact_result
    from ml.rag_generation.evaluation import summarize
    rows = [dict(id=f"GEN-DEV-{i:02}", category="answerable", mode="live", status="error",
        error_code="invalid_generation_output", human_pass=None, prompt="local-only-secret-text",
        claims=[dict(text="local-only-answer")]) for i in range(1, 41)]
    r = dict(version=runner.VERSION, model=runner.MODEL, mode="live", split="dev", rows=rows,
        code_sha256="code", dataset_manifest_sha256="data", approval_sha256="approval", readiness_sha256="ready",
        generation_attempts=1, count_attempts=1, cumulative_cost_upper_usd="0.001",
        unresolved_reserved_usd="0", aborted=True, human_review_status="pending")
    r.update(cost_scope="generation_only", count_pricing_verified=False, count_cost_usd=None)
    compact = compact_result(r)
    serialized = json.dumps(compact)
    assert "local-only-secret-text" not in serialized and "local-only-answer" not in serialized
    assert compact["summary"]["answerable"]["total"] == 40
    assert compact["summary"]["answerable"]["quality_rate"] is None
    assert compact["count_pricing_verified"] is False and compact["count_cost_usd"] is None
    for field in ("cost_scope", "count_pricing_verified", "count_cost_usd"):
        broken = {k: v for k, v in r.items() if k != field}
        with pytest.raises(ValueError, match="count_pricing"):
            compact_result(broken)
    broken = dict(r, count_pricing_verified=True)
    with pytest.raises(ValueError, match="count_pricing"):
        compact_result(broken)
    r["mode"] = "mock"
    with pytest.raises(ValueError, match="live_stage"):
        compact_result(r)
    assert summarize([dict(category="answerable", mode="mock", status="answered", human_pass=True)])["answerable"]["quality_rate"] is None


def test_mlflow_failure_never_mutates_or_reexecutes_results(tmp_path, monkeypatch):
    import subprocess
    from ml.rag_generation import track_openai
    result_path = tmp_path / "result.json"
    result_path.write_text('{"local_only":"unchanged"}')
    original = result_path.read_bytes()
    monkeypatch.setattr(track_openai, "compact_result", lambda r: dict(version="fixture"))

    def unavailable(*args, **kwargs):
        assert args[0][0] == "ssh" and "kkugi-data" in args[0]
        assert "local_only" not in kwargs["input"]
        raise subprocess.CalledProcessError(1, args[0])

    monkeypatch.setattr(track_openai.subprocess, "run", unavailable)
    with pytest.raises(subprocess.CalledProcessError):
        track_openai.log_result(result_path)
    assert result_path.read_bytes() == original and not result_path.with_suffix(".mlflow.json").exists()
