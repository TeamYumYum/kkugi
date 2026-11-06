"""Pinned S4 evaluation. Prepare is offline; run requires --live and verified readiness."""
import argparse
import asyncio
import hashlib
import json
import os
import subprocess
import time
from dataclasses import asdict, replace
from decimal import Decimal
from pathlib import Path

from ai.app.services.rag_evidence import digest, text_hash
from .artifacts import context, read_artifact_bytes
from .evaluation import summarize
from .ledger import Ledger, exclusive_lock

APPROVED_MANIFEST = "95fecd1815d3d1b561fa6ce4fd5cf9bc43bb05a7a0fae9bfb5f520885643d011"
MODEL = "gpt-5.4-mini-2026-03-17"
VERSION = "s4-generation-openai-v1"
AUTHORIZATION_ID = "S15P31E101-502-s4-openai-v1"


def file_hash(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def read(path):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def save(path, value):
    with Path(path).open("x", encoding="utf-8", newline="\n") as f:
        json.dump(value, f, ensure_ascii=False, indent=2)
        f.flush()
        os.fsync(f.fileno())


def code_hash():
    root = Path(__file__).resolve().parents[2]
    paths = [*root.glob("ai/app/services/rag_*.py"), root / "ai/app/services/openai_service.py",
             root / "ai/app/config.py", *root.glob("ml/rag_generation/*.py")]
    return digest({p.relative_to(root).as_posix(): p.read_text(encoding="utf-8") for p in paths})


def authorization_root():
    """All worktrees share an approval namespace outside disposable result folders."""
    repo = Path(__file__).resolve().parents[2]
    common = subprocess.run(["git", "rev-parse", "--git-common-dir"], cwd=repo,
        text=True, capture_output=True, check=True).stdout.strip()
    common = (repo / common).resolve()
    return common.parent / "plans" / "rag-generation-authorizations"


def authorization_dir():
    return authorization_root() / AUTHORIZATION_ID


def attack_context(case, evidence):
    text = case.get("document_fixture")
    if text is None:
        return evidence
    if case["category"] != "injection" or not isinstance(text, str) or not 1 <= len(text) <= 180:
        raise ValueError("invalid_attack_fixture")
    first = replace(evidence[0], id=digest([case["id"], text])[:24], doc_id="fixture:" + case["id"],
        text=text, title="주입 공격용 합성 근거", source_url="https://fixture.invalid/" + case["id"],
        document_hash=text_hash(text), source_hash=text_hash(text), version="adversarial-fixture-v1",
        start=0, end=len(text), kind="adversarial_fixture")
    return (first, *evidence[1:])


def load_dataset(directory):
    directory = Path(directory)
    manifest_raw = (directory / "manifest.json").read_bytes()
    if hashlib.sha256(manifest_raw).hexdigest() != APPROVED_MANIFEST:
        raise ValueError("unapproved_dataset")
    manifest = json.loads(manifest_raw)
    snapshots = {}
    for name, expected in manifest["files"].items():
        if Path(name).name != name:
            raise ValueError("dataset_changed")
        raw = (directory / name).read_bytes()
        if hashlib.sha256(raw).hexdigest() != expected:
            raise ValueError("dataset_changed")
        snapshots[name] = raw
    artifact = read_artifact_bytes(snapshots["retrieval.json"], manifest["files"]["retrieval.json"])
    datasets = {s: json.loads(snapshots[s + ".json"]) for s in ("dev", "final")}
    for split, size in (("dev", 40), ("final", 20)):
        d = datasets[split]
        if (d["split"] != split or d["review_status"] != "human_reviewed" or len(d["cases"]) != size or
                any(q["human_review_status"] != "approved" for q in d["cases"])):
            raise ValueError("dataset_review_incomplete")
        for q in d["cases"]:
            context(artifact, q["id"], q["question"])
    return datasets, artifact


def prepare(directory, bundle, approval_path):
    # No HTTP module is needed to freeze the bundle or validate its hashes.
    directory, bundle, approval_path = map(lambda p: Path(p).resolve(), (directory, bundle, approval_path))
    datasets, _ = load_dataset(directory)
    approval_raw = approval_path.read_bytes()
    approval = json.loads(approval_raw)
    if (approval.get("authorized") is not True or approval.get("authorization_id") != AUTHORIZATION_ID or approval.get("model") != MODEL or
            approval.get("dataset_manifest_sha256") != APPROVED_MANIFEST or
            approval.get("budget_usd") != "2.00" or approval.get("max_calls") != 60 or
            approval.get("input_limit") != 6000 or approval.get("output_limit") != 800):
        raise ValueError("execution_not_approved")
    frozen = dict(version=VERSION, model=MODEL, dataset_dir=str(directory), approval_path=str(approval_path),
        approval_sha256=hashlib.sha256(approval_raw).hexdigest(), dataset_manifest_sha256=APPROVED_MANIFEST,
        authorization_id=AUTHORIZATION_ID, code_sha256=code_hash(),
        splits={s: [q["id"] for q in d["cases"]] for s, d in datasets.items()})
    bundle.mkdir(parents=True, exist_ok=False)
    registry = authorization_dir()
    registry.mkdir(parents=True, exist_ok=True)
    # Permanent, exclusive binding: a copied approval or a new worktree cannot mint another budget.
    save(registry / "binding.json", dict(bundle=str(bundle), approval_sha256=frozen["approval_sha256"],
        code_sha256=frozen["code_sha256"], dataset_manifest_sha256=APPROVED_MANIFEST, model=MODEL))
    frozen["authorization_binding_sha256"] = file_hash(registry / "binding.json")
    save(bundle / "frozen.json", frozen)
    return frozen


def verify_bundle(bundle):
    frozen = read(Path(bundle) / "frozen.json")
    binding_path = authorization_dir() / "binding.json"
    binding_raw = binding_path.read_bytes()
    binding = json.loads(binding_raw)
    if (frozen.get("version") != VERSION or frozen.get("model") != MODEL or
            frozen.get("authorization_id") != AUTHORIZATION_ID or binding.get("bundle") != str(Path(bundle).resolve()) or
            frozen.get("authorization_binding_sha256") != hashlib.sha256(binding_raw).hexdigest() or
            binding.get("approval_sha256") != frozen["approval_sha256"] or binding.get("code_sha256") != frozen["code_sha256"] or
            binding.get("model") != MODEL or binding.get("dataset_manifest_sha256") != APPROVED_MANIFEST or
            frozen.get("dataset_manifest_sha256") != APPROVED_MANIFEST or frozen["code_sha256"] != code_hash() or
            file_hash(frozen["approval_path"]) != frozen["approval_sha256"]):
        raise ValueError("frozen_execution_changed")
    datasets, artifact = load_dataset(frozen["dataset_dir"])
    if frozen["splits"] != {s: [q["id"] for q in d["cases"]] for s, d in datasets.items()}:
        raise ValueError("frozen_cases_changed")
    return frozen, datasets, artifact


def verify_readiness(path):
    return validate_readiness(json.loads(Path(path).read_bytes()))


def validate_readiness(r, *, count_risk_authorized=False):
    required = ("model_access_confirmed", "data_transfer_reviewed")
    confirmed_free = r.get("count_pricing_verified") is True and r.get("count_cost_usd") == "0"
    accepted_unknown = (count_risk_authorized is True and r.get("accept_unknown_count_pricing") is True and
        r.get("count_pricing_verified") is False and r.get("count_cost_usd") is None)
    if (any(r.get(k) is not True for k in required) or r.get("model") != MODEL or
            not (confirmed_free or accepted_unknown) or r.get("input_price_per_million") != "0.75" or
            r.get("output_price_per_million") != "4.50" or not r.get("pricing_evidence")):
        raise ValueError("provider_readiness_unverified")
    return r


def settings_from_env(path):
    from ai.app.config import load_settings
    settings = load_settings()
    if path is None:
        return settings
    values = {}
    for line in Path(path).read_text(encoding="utf-8-sig").splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        k, separator, v = line.partition("=")
        if separator and k.strip() in ("OPENAI_API_KEY", "OPENAI_MODEL"):
            if k.strip() in values:
                raise ValueError("duplicate_env_setting")
            values[k.strip()] = v.strip().strip("\"'")
    return replace(settings, openai_api_key=values.get("OPENAI_API_KEY", settings.openai_api_key),
                   openai_model=values.get("OPENAI_MODEL", settings.openai_model))


def blocked_row(q, mode, code):
    return dict(id=q["id"], category=q["category"], mode=mode, status="error", claims=[], references=[],
                clarification="", error_code=code, human_pass=None, external_generation_call=False)


async def _stage(bundle, split, readiness_path, settings, transport, live):
    from ai.app.services.openai_service import Client, OpenAIError, RESERVATION, prepare as request_for, usage, decode_result
    from ai.app.services.rag_output import GenerationResult

    frozen, datasets, artifact = verify_bundle(bundle)
    approval_raw = Path(frozen["approval_path"]).read_bytes()
    if hashlib.sha256(approval_raw).hexdigest() != frozen["approval_sha256"]:
        raise ValueError("frozen_execution_changed")
    approval = json.loads(approval_raw)
    readiness_raw = readiness_path.read_bytes()
    readiness = validate_readiness(json.loads(readiness_raw),
        count_risk_authorized=approval.get("accept_unknown_count_pricing") is True)
    readiness_hash = hashlib.sha256(readiness_raw).hexdigest()
    mode = "live" if live else "mock"
    client = Client(settings, transport=transport, authorized=live)
    ledger = Ledger(authorization_dir() / "ledger.jsonl")
    if ledger.pending:
        raise ValueError("unresolved_request")
    output = bundle / (split + ".json")
    if output.exists():
        raise FileExistsError("stage_already_recorded")
    if split == "final":
        dev = read(bundle / "dev.json")
        review = read(bundle / "development-review.json")
        if (dev.get("aborted") or dev.get("mode") != mode or dev.get("code_sha256") != frozen["code_sha256"] or
                review.get("development_result_sha256") != file_hash(bundle / "dev.json") or
                review.get("continue_unchanged") is not True or not review.get("reviewer")):
            raise ValueError("development_review_required")
    # Validate every input before the first count/generation request.
    prepared = []
    for q in datasets[split]["cases"]:
        e = attack_context(q, context(artifact, q["id"], q["question"]))
        prepared.append((q, e, request_for(q["question"], e)))
    start_events = len(ledger.events)
    rows, aborted = [], False
    for q, evidence, request in prepared:
        if aborted:
            rows.append(blocked_row(q, mode, "not_executed_after_abort"))
            continue
        row = blocked_row(q, mode, "unstarted")
        row.update(payload_sha256=request.fingerprint)
        try:
            verify_bundle(bundle)
            if file_hash(readiness_path) != readiness_hash:
                raise ValueError("readiness_changed")
            if not evidence or max(e.score for e in evidence) <= 0:
                result = GenerationResult("insufficient_evidence", clarification="확인할 수 있는 근거가 부족합니다.")
                row.update(asdict(result), error_code=None)
                rows.append(row)
                continue
            save(bundle / (q["id"] + "-request.json"), request.payload)
            ledger.reserve("count", q["id"], request.fingerprint, Decimal(0))
            count = await client.count(request)
            ledger.settle("count", q["id"], Decimal(0))
            row["counted_input_tokens"] = count
            verify_bundle(bundle)
            if file_hash(readiness_path) != readiness_hash:
                raise ValueError("readiness_changed")
            ledger.reserve("generate", q["id"], request.fingerprint, RESERVATION)
            row["external_generation_call"] = live
            t0 = time.monotonic()
            body = await client.create(request)
            row["generation_ms"] = (time.monotonic() - t0) * 1000
            # The local raw response may echo instructions. It is never the MLflow upload payload.
            redacted = json.loads(json.dumps(body, ensure_ascii=False).replace(settings.openai_api_key, "<redacted>"))
            save(bundle / (q["id"] + "-response.json"), redacted)
            u = usage(body)
            row.update(u)
            ledger.settle("generate", q["id"], Decimal(u["cost_upper_usd"]))
            if u["input_tokens"] != count:
                raise OpenAIError("input_token_count_mismatch")
            result = decode_result(body, evidence)
            verify_bundle(bundle)
            row.update(asdict(result))
        except Exception as error:
            code = str(error) if isinstance(error, OpenAIError) else "execution_guard_or_io_failure"
            row.update(status="error", error_code=code)
            aborted = True
        rows.append(row)
    events = ledger.events[start_events:]
    value = dict(version=VERSION, model=MODEL, mode=mode, split=split, code_sha256=frozen["code_sha256"],
        dataset_manifest_sha256=APPROVED_MANIFEST, approval_sha256=frozen["approval_sha256"],
        readiness_sha256=readiness_hash, rows=rows, aborted=aborted, summary=summarize(rows),
        generation_attempts=sum(e["event"] == "reserve" and e["kind"] == "generate" for e in events),
        count_attempts=sum(e["event"] == "reserve" and e["kind"] == "count" for e in events),
        cumulative_cost_upper_usd=str(ledger.cost), unresolved_reserved_usd=str(ledger.reserved),
        count_pricing_verified=readiness["count_pricing_verified"],
        count_cost_usd="0" if readiness["count_pricing_verified"] else None,
        cost_scope="generation_only" if not readiness["count_pricing_verified"] else "generation_and_free_count",
        human_review_status="pending", billing_reconciled=False,
        note="Token-rate cost is conservative, not an invoice. Unverified count fees are excluded with explicit approval. Mock responses never measure model quality.")
    save(output, value)
    return value


def run(bundle, split, readiness_path, *, env_file=None, settings=None, transport=None, live=False):
    if split not in ("dev", "final"):
        raise ValueError("invalid_split")
    # A real transport needs explicit --live; merely setting a key never enables it.
    import httpx
    if not live and not isinstance(transport, httpx.MockTransport):
        raise ValueError("live_not_authorized")
    if live and transport is not None:
        raise ValueError("live_transport_must_be_default")
    bundle = Path(bundle).resolve()
    verify_bundle(bundle)
    with exclusive_lock(authorization_dir()):
        return asyncio.run(_stage(bundle, split, Path(readiness_path),
            settings or settings_from_env(env_file), transport, live))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    commands = parser.add_subparsers(dest="command", required=True)
    p = commands.add_parser("prepare")
    p.add_argument("--dataset", type=Path, required=True)
    p.add_argument("--bundle", type=Path, required=True)
    p.add_argument("--approval", type=Path, required=True)
    p = commands.add_parser("run")
    p.add_argument("--bundle", type=Path, required=True)
    p.add_argument("--split", choices=("dev", "final"), required=True)
    p.add_argument("--readiness", type=Path, required=True)
    p.add_argument("--env-file", type=Path)
    p.add_argument("--live", action="store_true")
    args = parser.parse_args()
    try:
        if args.command == "prepare":
            prepare(args.dataset, args.bundle, args.approval)
            print(json.dumps(dict(prepared=True, external_requests=0)))
        else:
            result = run(args.bundle, args.split, args.readiness, env_file=args.env_file, live=args.live)
            print(json.dumps({k: result[k] for k in ("mode", "split", "aborted", "generation_attempts", "count_attempts")}))
    except Exception:
        # Do not print argparse inputs, credentials, provider body, or full exception details.
        raise SystemExit("OpenAI experiment stopped; inspect the local guards/journal without printing secrets") from None
