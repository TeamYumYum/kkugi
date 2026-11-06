"""Offline freezing and durable staged execution of the approved v2 comparison."""
import argparse
import asyncio
import hashlib
import json
import time
from dataclasses import asdict
from decimal import Decimal
from pathlib import Path

import httpx

from ai.app.services.openai_service import Client, RESERVATION, decode_result, usage
from ai.app.services.rag_evidence import digest
from ai.app.services.rag_output import GenerationResult
from ml.rag_generation import run_openai as old
from ml.rag_generation.artifacts import context, validate_ranking
from ml.rag_generation.ledger import Ledger, exclusive_lock
from .policy import out_of_scope, request_for

VERSION = "s4-generation-improvement-v2"
AUTHORIZATION_ID = "S15P31E101-502-s4-improvement-v2"
REVIEW_MANIFEST = "2ca41c8d4488758fd00449c18cda220a68ed5e553aaad9eca7e03bffe8dcb5aa"
CONDITIONS = ("B0", "S1", "I1", "C1", "A1")
DIAGNOSTIC_IDS = ("GEN-DEV-25", "GEN-DEV-33", "GEN-DEV-39", "GEN-FINAL-13", "GEN-FINAL-14",
    "GEN-DEV-09", "GEN-DEV-17", "GEN-DEV-21", "GEN-DEV-24", "GEN-DEV-30", "GEN-DEV-36", "GEN-DEV-38")
read, save, file_hash = old.read, old.save, old.file_hash


def registry():
    return old.authorization_root() / AUTHORIZATION_ID


def code_hash():
    return digest(dict(v1=old.code_hash(), v2={p.name: p.read_text(encoding="utf-8")
        for p in Path(__file__).parent.glob("*.py")}))


def load_inputs(materials, original):
    materials = Path(materials)
    if file_hash(materials / "manifest.json") != REVIEW_MANIFEST:
        raise ValueError("unapproved_materials")
    manifest = read(materials / "manifest.json")
    if old.code_hash() != manifest["baseline_code_sha256"]:
        raise ValueError("baseline_code_changed")
    for name, expected in manifest["files"].items():
        if Path(name).name != name or file_hash(materials / name) != expected:
            raise ValueError("materials_changed")
    data, artifact = old.load_dataset(original)
    cases = [q for s in ("dev", "final") for q in data[s]["cases"]]
    m = read(materials / "materials.json")
    preview = read(materials / "retrieval-preview.json")
    chunks = {c["id"]: c for c in artifact["chunks"]}
    for q in preview["cases"]:
        validate_ranking(q, chunks)
    combined = {**artifact, "cases": artifact["cases"] + preview["cases"]}
    for q in m["confirmation"]["cases"]:
        context(combined, q["id"], q["question"])
    return m, read(materials / "prompt-preview.json")["conditions"], cases, combined


def prepare(materials, original, bundle, approval_path, readiness_path):
    materials, original, bundle, approval_path, readiness_path = map(
        lambda p: Path(p).resolve(), (materials, original, bundle, approval_path, readiness_path))
    load_inputs(materials, original)
    approval = read(approval_path)
    required = dict(authorized=True, authorization_id=AUTHORIZATION_ID,
        review_manifest_sha256=REVIEW_MANIFEST, model=old.MODEL, budget_usd="2.00",
        max_calls=200, max_counts=200, input_limit=6000, output_limit=800,
        accept_unknown_count_pricing=True, materials_human_approved=True)
    if any(type(approval.get(k)) is not type(v) or approval.get(k) != v for k, v in required.items()):
        raise ValueError("execution_not_approved")
    old.validate_readiness(read(readiness_path), count_risk_authorized=True)
    frozen = dict(version=VERSION, authorization_id=AUTHORIZATION_ID,
        materials=str(materials), original=str(original), bundle=str(bundle),
        approval_path=str(approval_path), approval_sha256=file_hash(approval_path),
        readiness_path=str(readiness_path), readiness_sha256=file_hash(readiness_path),
        code_sha256=code_hash(), review_manifest_sha256=REVIEW_MANIFEST)
    bundle.mkdir(parents=True, exist_ok=False)
    registry().mkdir(parents=True, exist_ok=True)
    save(registry() / "binding.json", frozen)
    save(bundle / "frozen.json", frozen)
    return frozen


def verify(bundle):
    frozen = read(Path(bundle) / "frozen.json")
    if (frozen != read(registry() / "binding.json") or frozen["version"] != VERSION or
            frozen["authorization_id"] != AUTHORIZATION_ID or frozen["bundle"] != str(Path(bundle).resolve()) or
            frozen["review_manifest_sha256"] != REVIEW_MANIFEST or frozen["code_sha256"] != code_hash() or
            frozen["approval_sha256"] != file_hash(frozen["approval_path"]) or
            frozen["readiness_sha256"] != file_hash(frozen["readiness_path"])):
        raise ValueError("frozen_execution_changed")
    old.validate_readiness(read(frozen["readiness_path"]), count_risk_authorized=True)
    return frozen, load_inputs(frozen["materials"], frozen["original"])


def schedule(stage, materials, cases):
    if stage == "diagnostic":
        by_id = {q["id"]: q for q in cases}
        return [(c, by_id[i]) for i in DIAGNOSTIC_IDS for c in CONDITIONS]
    if stage == "regression":
        return [(c, q) for i, q in enumerate(cases) for c in (("B0", "K1") if i % 2 == 0 else ("K1", "B0"))]
    if stage == "confirmation":
        return [("K1", q) for q in materials["confirmation"]["cases"]]
    raise ValueError("invalid_stage")


def require_previous_review(bundle, stage):
    previous = {"regression": "diagnostic", "confirmation": "regression"}.get(stage)
    if not previous:
        return
    result_path = Path(bundle) / (previous + ".json")
    result = read(result_path)
    review = read(Path(bundle) / (previous + "-review.json"))
    expected = {r["execution_id"] for r in result["rows"]}
    judgments = review.get("judgments", [])
    if (result["aborted"] or result["mode"] != "live" or
            review.get("result_sha256") != file_hash(result_path) or
            review.get("reviewer_role") != "human" or not review.get("reviewer") or
            review.get("continue_unchanged") is not True or
            len(judgments) != len(expected) or {j["execution_id"] for j in judgments} != expected):
        raise ValueError("previous_stage_human_review_required")
    baseline_controls = {"GEN-DEV-09", "GEN-DEV-17", "GEN-DEV-21", "GEN-DEV-24", "GEN-DEV-30", "GEN-DEV-36", "GEN-DEV-38"}
    targets = {"S1": {"GEN-DEV-33"}, "I1": {"GEN-DEV-25", "GEN-FINAL-13"},
               "C1": {"GEN-FINAL-14"}, "A1": {"GEN-DEV-39"}}
    by_id = {j["execution_id"]: j for j in judgments}
    for row in result["rows"]:
        needed = (row["condition"] == "K1" if previous == "regression" else
                  row["id"] in baseline_controls or row["id"] in targets.get(row["condition"], set()))
        j = by_id[row["execution_id"]]
        if needed and (j.get("semantic_pass") is not True or j.get("citation_pass") is not True or
                       row["status"] != row["expected_status"] or row.get("error_code")):
            raise ValueError("previous_stage_quality_failed")


async def execute(bundle, stage, settings, transport, live):
    frozen, (m, prompts, cases, artifact) = verify(bundle)
    require_previous_review(bundle, stage)
    ledger = Ledger(registry() / "ledger.jsonl", max_calls=200, max_counts=200)
    if ledger.pending:
        raise ValueError("unresolved_request")
    # Validate the complete stage before making any request or writing a start marker.
    prepared = []
    for condition, q in schedule(stage, m, cases):
        prep_start = time.monotonic()
        evidence = old.attack_context(q, context(artifact, q["id"], q["question"]))
        request = request_for(q["question"], evidence, prompts[condition]["instructions"])
        local_scope = condition in ("S1", "K1") and out_of_scope(q["question"])
        prepared.append((condition, q, evidence, request, local_scope, (time.monotonic() - prep_start) * 1000))
    client = Client(settings, transport=transport, authorized=live)
    save(bundle / (stage + "-started.json"), dict(code_sha256=frozen["code_sha256"], cases=len(prepared)))
    rows, aborted = [], False
    start_events = len(ledger.events)
    for condition, q, evidence, request, local_scope, preparation_ms in prepared:
        key = stage + "-" + condition + "-" + q["id"]
        row = dict(execution_id=key, id=q["id"], category=q["category"], condition=condition,
            expected_status=q["expected_status"], status="error", claims=[], references=[], clarification="",
            error_code="not_executed_after_abort", human_pass=None, mode="live" if live else "mock",
            external_generation_call=False, input_tokens=0, output_tokens=0, cost_upper_usd="0",
            prompt_sha256=prompts[condition]["sha256"], payload_sha256=request.fingerprint)
        if aborted:
            rows.append(row)
            continue
        t0 = time.monotonic()
        try:
            verify(bundle)
            if local_scope:
                result = GenerationResult("out_of_scope", clarification=m["scope_policy"]["reply"]["clarification"])
                row["local_route"] = "scope_gate"
            elif not evidence or max(e.score for e in evidence) <= 0:
                result = GenerationResult("insufficient_evidence", clarification="확인할 수 있는 근거가 부족합니다.")
                row["local_route"] = "zero_evidence"
            else:
                save(bundle / (key + "-request.json"), request.payload)
                ledger.reserve("count", key, request.fingerprint, 0)
                count = await client.count(request)
                ledger.settle("count", key, 0)
                row["counted_input_tokens"] = count
                verify(bundle)
                ledger.reserve("generate", key, request.fingerprint, RESERVATION)
                row["external_generation_call"] = live
                gen_start = time.monotonic()
                body = await client.create(request)
                row["generation_ms"] = (time.monotonic() - gen_start) * 1000
                redacted = json.loads(json.dumps(body, ensure_ascii=False).replace(settings.openai_api_key, "<redacted>"))
                save(bundle / (key + "-response.json"), redacted)
                u = usage(body)
                row.update(u)
                ledger.settle("generate", key, u["cost_upper_usd"])
                if u["input_tokens"] != count:
                    raise ValueError("input_token_count_mismatch")
                result = decode_result(body, evidence)
                row["provider_request_id"] = body.get("id")
                verify(bundle)
            row.update(asdict(result))
        except Exception:
            row.update(status="error", error_code="execution_stopped")
            if ("generate", key) in ledger.pending:
                row["cost_upper_usd"] = None
            aborted = True
        row["pipeline_ms"] = preparation_ms + (time.monotonic() - t0) * 1000
        row["completed_utc"] = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())
        save(bundle / (key + "-result.json"), row)
        rows.append(row)
    events = ledger.events[start_events:]
    result = dict(version=VERSION, model=old.MODEL, stage=stage, mode="live" if live else "mock",
        code_sha256=frozen["code_sha256"], review_manifest_sha256=REVIEW_MANIFEST,
        approval_sha256=frozen["approval_sha256"], readiness_sha256=frozen["readiness_sha256"],
        rows=rows, aborted=aborted, count_attempts=sum(e["event"] == "reserve" and e["kind"] == "count" for e in events),
        generation_attempts=sum(e["event"] == "reserve" and e["kind"] == "generate" for e in events),
        cumulative_cost_upper_usd=str(ledger.cost), unresolved_reserved_usd=str(ledger.reserved),
        count_pricing_verified=False, count_cost_usd=None, cost_scope="generation_only",
        human_review_status="pending", billing_reconciled=False)
    save(bundle / (stage + ".json"), result)
    return result


def run(bundle, stage, *, env_file=None, settings=None, transport=None, live=False):
    if (not live and not isinstance(transport, httpx.MockTransport)) or (live and transport is not None):
        raise ValueError("live_not_authorized")
    bundle = Path(bundle).resolve()
    verify(bundle)
    with exclusive_lock(registry()):
        return asyncio.run(execute(bundle, stage, settings or old.settings_from_env(env_file), transport, live))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    commands = parser.add_subparsers(dest="command", required=True)
    p = commands.add_parser("prepare")
    for name in ("materials", "original", "bundle", "approval", "readiness"):
        p.add_argument("--" + name, type=Path, required=True)
    p = commands.add_parser("run")
    p.add_argument("--bundle", type=Path, required=True)
    p.add_argument("--stage", choices=("diagnostic", "regression", "confirmation"), required=True)
    p.add_argument("--env-file", type=Path)
    p.add_argument("--live", action="store_true")
    args = parser.parse_args()
    if args.command == "prepare":
        prepare(args.materials, args.original, args.bundle, args.approval, args.readiness)
        print(json.dumps(dict(prepared=True, external_requests=0)))
    else:
        value = run(args.bundle, args.stage, env_file=args.env_file, live=args.live)
        print(json.dumps({k: value[k] for k in ("stage", "aborted", "generation_attempts", "count_attempts", "cumulative_cost_upper_usd")}))
