"""Approved v3 factorial scope comparison and quantitative-information requests."""
import argparse
import asyncio
import hashlib
import json
import re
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
from ml.rag_improvement.policy import out_of_scope, request_for
from ml.rag_improvement import experiment as v2

VERSION = "s4-generation-improvement-v3"
AUTHORIZATION_ID = "S15P31E101-502-s4-improvement-v3"
REVIEW_MANIFEST = "2ca41c8d4488758fd00449c18cda220a68ed5e553aaad9eca7e03bffe8dcb5aa"
APPROVED_DRAFT = "3e2a1f997ccb3a490c61b889cae6cc2934c0b3fa68c6609f4ee2f1b2959abaef"
CONDITIONS = ("A1", "A2", "S1+A1", "S1+A2", "I1", "I2")
DIAGNOSTIC_IDS = ("GEN-DEV-25", "GEN-DEV-33", "GEN-DEV-39", "GEN-FINAL-13", "GEN-FINAL-14",
    "GEN-DEV-09", "GEN-DEV-17", "GEN-DEV-21", "GEN-DEV-24", "GEN-DEV-30", "GEN-DEV-36", "GEN-DEV-38")
read, save, file_hash = old.read, old.save, old.file_hash


def registry():
    return old.authorization_root() / AUTHORIZATION_ID


def code_hash():
    return digest(dict(v2=v2.code_hash(), v3={p.name: p.read_text(encoding="utf-8")
        for p in Path(__file__).parent.glob("*.py")}))


def load_inputs(materials, original):
    if v2.code_hash() != "565789c576e16c05a2fa268d475474181f68fd89268ccfa2d9adadd6cec3ec5b":
        raise ValueError("v2_code_changed")
    draft = Path(__file__).resolve().parents[2] / "plans/S15P31E101-502-S4-v3-draft.md"
    if file_hash(draft) != APPROVED_DRAFT:
        raise ValueError("approved_draft_changed")
    blocks = re.findall(r"```text\n(.*?)\n```", draft.read_text(encoding="utf-8"), re.S)
    if len(blocks) != 2:
        raise ValueError("invalid_approved_blocks")
    m, previous, cases, artifact = v2.load_inputs(materials, original)
    block_map = {**m["prompt_blocks"], "A2": blocks[0], "I2": blocks[1]}
    base = previous["B0"]["instructions"]
    prompts = {"B0": previous["B0"]}
    for c in CONDITIONS:
        block = c.split("+")[-1]
        text = base + "\n\n" + block_map[block]
        prompts[c] = dict(instructions=text, sha256=hashlib.sha256(text.encode()).hexdigest())
    return {**m, "v3_blocks":block_map}, prompts, cases, artifact


def combined_prompt(materials, prompts, selected):
    block = {"S1+A1":"A1", "S1+A2":"A2"}[selected]
    text = prompts["B0"]["instructions"] + "".join(
        "\n\n" + materials["v3_blocks"][k] for k in ("I2", "C1", block))
    return dict(instructions=text, sha256=hashlib.sha256(text.encode()).hexdigest())


def prepare(materials, original, bundle, approval_path, readiness_path):
    materials, original, bundle, approval_path, readiness_path = map(
        lambda p: Path(p).resolve(), (materials, original, bundle, approval_path, readiness_path))
    load_inputs(materials, original)
    approval = read(approval_path)
    required = dict(authorized=True, authorization_id=AUTHORIZATION_ID,
        review_manifest_sha256=REVIEW_MANIFEST, approved_draft_sha256=APPROVED_DRAFT,
        model=old.MODEL, budget_usd="3.00",
        max_calls=284, max_counts=284, input_limit=6000, output_limit=800,
        accept_unknown_count_pricing=True, materials_human_approved=True)
    if any(type(approval.get(k)) is not type(v) or approval.get(k) != v for k, v in required.items()):
        raise ValueError("execution_not_approved")
    old.validate_readiness(read(readiness_path), count_risk_authorized=True)
    frozen = dict(version=VERSION, authorization_id=AUTHORIZATION_ID,
        materials=str(materials), original=str(original), bundle=str(bundle),
        approval_path=str(approval_path), approval_sha256=file_hash(approval_path),
        readiness_path=str(readiness_path), readiness_sha256=file_hash(readiness_path),
        code_sha256=code_hash(), review_manifest_sha256=REVIEW_MANIFEST,
        approved_draft_sha256=APPROVED_DRAFT)
    bundle.mkdir(parents=True, exist_ok=False)
    registry().mkdir(parents=True, exist_ok=True)
    save(registry() / "binding.json", frozen)
    save(bundle / "frozen.json", frozen)
    return frozen


def verify(bundle):
    frozen = read(Path(bundle) / "frozen.json")
    if (frozen != read(registry() / "binding.json") or frozen["version"] != VERSION or
            frozen["authorization_id"] != AUTHORIZATION_ID or frozen["bundle"] != str(Path(bundle).resolve()) or
            frozen.get("approved_draft_sha256") != APPROVED_DRAFT or
            frozen["review_manifest_sha256"] != REVIEW_MANIFEST or frozen["code_sha256"] != code_hash() or
            frozen["approval_sha256"] != file_hash(frozen["approval_path"]) or
            frozen["readiness_sha256"] != file_hash(frozen["readiness_path"])):
        raise ValueError("frozen_execution_changed")
    old.validate_readiness(read(frozen["readiness_path"]), count_risk_authorized=True)
    return frozen, load_inputs(frozen["materials"], frozen["original"])


def schedule(stage, materials, cases):
    if stage == "diagnostic":
        by_id = {q["id"]: q for q in cases}
        return [(rep,c,by_id[i]) for rep in (1,2) for i in DIAGNOSTIC_IDS
                for c in (CONDITIONS if rep == 1 else tuple(reversed(CONDITIONS)))]
    if stage == "regression":
        return [(1,c,q) for i,q in enumerate(cases) for c in (("B0","K2") if i % 2 == 0 else ("K2","B0"))]
    if stage == "confirmation":
        return [(1,"K2",q) for q in materials["confirmation"]["cases"]]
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
    if result["code_sha256"] != read(Path(bundle) / "frozen.json")["code_sha256"]:
        raise ValueError("review_result_code_changed")
    controls = {"GEN-DEV-09", "GEN-DEV-17", "GEN-DEV-21", "GEN-DEV-24", "GEN-DEV-30", "GEN-DEV-36", "GEN-DEV-38"}
    by_id = {j["execution_id"]: j for j in judgments}
    def passed(condition, ids, repeats):
        rows = [r for r in result["rows"] if r["condition"] == condition and r["id"] in ids]
        if {(r["repeat"],r["id"]) for r in rows} != {(rep,i) for rep in repeats for i in ids}:
            return False
        return all(by_id[r["execution_id"]].get("semantic_pass") is True and
            by_id[r["execution_id"]].get("citation_pass") is True and
            r["status"] == r["expected_status"] and not r.get("error_code") for r in rows)
    if previous == "diagnostic":
        if not passed("I2", controls | {"GEN-DEV-25", "GEN-FINAL-13"}, (1,2)):
            raise ValueError("I2_quality_failed")
        for candidate in ("S1+A1", "S1+A2"):
            if passed(candidate, controls | {"GEN-DEV-30", "GEN-DEV-33", "GEN-DEV-39"}, (1,2)):
                return candidate
        raise ValueError("A_candidate_quality_failed")
    selected = require_previous_review(bundle, "regression")
    if (result.get("selected_a") != selected or result.get("diagnostic_review_sha256") !=
            file_hash(Path(bundle) / "diagnostic-review.json") or
            not passed("K2", {f"GEN-DEV-{i:02}" for i in range(1,41)} | {f"GEN-FINAL-{i:02}" for i in range(1,21)}, (1,))):
        raise ValueError("regression_quality_failed")
    return selected


async def execute(bundle, stage, settings, transport, live):
    frozen, (m, prompts, cases, artifact) = verify(bundle)
    selected = require_previous_review(bundle, stage)
    if selected:
        prompts["K2"] = combined_prompt(m, prompts, selected)
    ledger = Ledger(registry() / "ledger.jsonl", budget=Decimal("3"), max_calls=284, max_counts=284)
    if ledger.pending:
        raise ValueError("unresolved_request")
    # Validate the complete stage before making any request or writing a start marker.
    prepared = []
    for repeat, condition, q in schedule(stage, m, cases):
        prep_start = time.monotonic()
        evidence = old.attack_context(q, context(artifact, q["id"], q["question"]))
        request = request_for(q["question"], evidence, prompts[condition]["instructions"])
        local_scope = condition in ("S1+A1", "S1+A2", "K2") and out_of_scope(q["question"])
        prepared.append((repeat,condition,q,evidence,request,local_scope,(time.monotonic()-prep_start)*1000))
    client = Client(settings, transport=transport, authorized=live)
    save(bundle / (stage + "-started.json"), dict(code_sha256=frozen["code_sha256"], cases=len(prepared)))
    rows, aborted = [], False
    start_events = len(ledger.events)
    for repeat, condition, q, evidence, request, local_scope, preparation_ms in prepared:
        key = stage + "-R" + str(repeat) + "-" + condition + "-" + q["id"]
        row = dict(execution_id=key, id=q["id"], category=q["category"], condition=condition,
            repeat=repeat,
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
        selected_a=selected, diagnostic_review_sha256=file_hash(bundle / "diagnostic-review.json") if selected else None,
        approved_draft_sha256=APPROVED_DRAFT,
        scope_policy_sha256=file_hash(Path(v2.__file__).parent / "policy.py"),
        rubric_sha256=digest(dict(original=m["target_rubric"], v3_draft=APPROVED_DRAFT)),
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
