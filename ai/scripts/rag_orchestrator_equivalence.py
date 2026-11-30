"""Compare RAG_ORCHESTRATOR=legacy and lcel on the frozen chat question sets (S15P31E101-822).

For every question both orchestrators run with the same request, the same retrieval and a
mocked OpenAI-compatible endpoint. The comparison covers the retrieved evidence ids, every
provider request body (system and user messages, model, token limit), and the final result
or error code. No network call is made and no question text is written to the output.

Real E5 retrieval (recommended):
  python ai/scripts/rag_orchestrator_equivalence.py --cache <MODEL_CACHE_DIR> --output <json>
Without --cache a deterministic synthetic index is used.
"""
from __future__ import annotations

import argparse
import asyncio
import hashlib
import json
import os
import sys
from pathlib import Path

import numpy as np

AI = Path(__file__).resolve().parents[1]
ROOT = AI.parent
sys.path.insert(0, str(AI))

import httpx  # noqa: E402

from app.rag_chat import personalized_generation as pg  # noqa: E402
from app.rag_chat import personalized_routing as routing  # noqa: E402
from app.rag_chat.errors import ChatFailure  # noqa: E402
from app.rag_chat.lc.chain import run_personal_chain  # noqa: E402
from app.schemas.personalized_chat import GenerationRequest  # noqa: E402
from app.services import claude_service  # noqa: E402

SETS = ("dev", "holdout", "confirmation", "root_holdout")
EVAL_DIR = ROOT / "ml" / "evaluation" / "personalized_chat_674"
DIET = dict(startDate="2026-11-30", endDate="2026-11-30", mealCount=2, loggedDays=1, periodDays=1,
            targetKcal=2000.0, intakeKcal=1200.0, carbG=150.0, proteinG=55.0, fatG=40.0)
WORKOUT = dict(startDate="2026-11-30", endDate="2026-11-30", workoutCount=2, workoutTarget=3)
# The first draft of every third question carries unsupported numbers, so the repair step runs too.
UNSUPPORTED = dict(status="answered", text="체중 60kg이라면 하루 72~120g이 필요해요.", refs=[])
PLAIN = dict(status="answered", text="좋은 질문이에요. 포장의 영양 표시를 먼저 확인해 보세요.", refs=[])


def load_sets(names=SETS):
    rows = []
    for name in names:
        path = EVAL_DIR / f"{name}.jsonl"
        for i, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            if line.strip():
                rows.append(dict(json.loads(line), set=name, index=i))
    return rows


def request_of(row):
    route = row["expected"]
    context = {}
    if not route["clarify"] and (route["diet"] or route["workout"]):
        context = {**(DIET if route["diet"] else {}), **(WORKOUT if route["workout"] else {})}
    body = dict(question=row["question"], route=route, context=context)
    if row.get("previousQuestion"):
        body["previousQuestion"] = row["previousQuestion"]
    return GenerationRequest.model_validate(body)


class SyntheticIndex:
    """Deterministic 384-d index whose scores straddle the 0.857 cutoff."""
    version = "synthetic"

    def __init__(self, docs=20, per_doc=3):
        rng = np.random.default_rng(822)
        self.chunks, texts = [], {}
        for d in range(docs):
            for c in range(per_doc):
                text = f"문서 {d}의 {c}번째 문장이에요."
                start = sum(len(t) for t in texts.get(d, []))
                texts.setdefault(d, []).append(text)
                self.chunks.append(dict(id=f"c{d}-{c}", doc_id=f"D{d}", version="v1", title=f"문서 {d}",
                                        source_url=f"https://example.org/{d}", text=text,
                                        start=start, end=start + len(text)))
        self.documents = {f"D{d}": "".join(t) for d, t in texts.items()}
        vectors = rng.normal(size=(len(self.chunks), 384))
        self.vectors = vectors / np.linalg.norm(vectors, axis=1, keepdims=True)

    def encode(self, text):
        seed = int(hashlib.sha256(text.encode()).hexdigest()[:8], 16)
        rng = np.random.default_rng(seed)
        picks = rng.choice(len(self.chunks), size=3, replace=False)
        weights = (1.0, *rng.uniform(0.0, 0.9, size=2))
        vector = sum(w * self.vectors[k] for w, k in zip(weights, picks))
        vector = vector + rng.normal(scale=0.01, size=384)
        return vector / np.linalg.norm(vector)


class Recorder:
    """A mocked OpenAI-compatible endpoint that records every request body."""

    def __init__(self, drafts):
        self.drafts, self.bodies = drafts, []

    def __call__(self, request):
        body = json.loads(request.content)
        self.bodies.append(dict(url=str(request.url), body=body))
        draft = self.drafts[min(len(self.bodies), len(self.drafts)) - 1]
        return httpx.Response(200, json={"choices": [{"message": {"role": "assistant",
                                                                  "content": json.dumps(draft, ensure_ascii=False)},
                                                      "finish_reason": "stop"}],
                                         "usage": {"prompt_tokens": 100, "completion_tokens": 20}})


async def run_one(orchestrator, request, drafts, patch):
    """patch(name, value) installs a temporary attribute (pytest monkeypatch or a local stub)."""
    recorder = Recorder(drafts)
    retrieved = []
    original_client = httpx.AsyncClient
    original_retrieve = routing.retrieve_evidence

    def client(*args, **kwargs):
        return original_client(*args, **{**kwargs, "transport": httpx.MockTransport(recorder)})

    def spy(query):
        hits = original_retrieve(query)
        retrieved.append([h["id"] for h in hits])
        return hits

    patch(claude_service.httpx, "AsyncClient", client)
    patch(pg, "retrieve_evidence", spy)
    summary = pg._summary(request)
    try:
        if orchestrator == "lcel":
            result = ("ok", *await run_personal_chain(request, summary))
        else:
            result = ("ok", *await pg._legacy(request, summary))
    except ChatFailure as failure:
        result = ("error", failure.code)
    return dict(result=list(result), retrieved=retrieved, requests=recorder.bodies)


def drafts_for(position):
    return (UNSUPPORTED, PLAIN) if position % 3 == 0 else (PLAIN,)


class _Patcher:
    def __init__(self):
        self.saved = []

    def __call__(self, target, name, value):
        self.saved.append((target, name, getattr(target, name)))
        setattr(target, name, value)

    def undo(self):
        while self.saved:
            target, name, value = self.saved.pop()
            setattr(target, name, value)


def configure_env(environ=os.environ):
    environ.update(CLAUDE_MOCK="false", LLM_PROVIDER="xai", XAI_API_KEY="synthetic-equivalence-key")
    for name in ("XAI_MODEL", "XAI_BASE_URL"):
        environ.pop(name, None)


async def compare(rows, index=None):
    report = []
    for position, row in enumerate(rows, 1):
        request = request_of(row)
        sides = {}
        for orchestrator in ("legacy", "lcel"):
            patcher = _Patcher()
            if index is not None:
                patcher(routing, "get_embedding_index", lambda: index)
            try:
                sides[orchestrator] = await run_one(orchestrator, request, drafts_for(position), patcher)
            finally:
                patcher.undo()
        legacy, lcel = sides["legacy"], sides["lcel"]
        report.append(dict(set=row["set"], index=row["index"],
                           same_evidence=legacy["retrieved"] == lcel["retrieved"],
                           same_requests=legacy["requests"] == lcel["requests"],
                           same_result=legacy["result"] == lcel["result"],
                           retrieval_skipped=not legacy["retrieved"],
                           evidence_ids=legacy["retrieved"][0] if legacy["retrieved"] else [],
                           llm_calls=len(legacy["requests"]), outcome=legacy["result"][0],
                           error=legacy["result"][1] if legacy["result"][0] == "error" else None))
    return report


def summarize(report):
    total = len(report)
    summary = dict(questions=total,
                   same_evidence=sum(r["same_evidence"] for r in report),
                   same_requests=sum(r["same_requests"] for r in report),
                   same_result=sum(r["same_result"] for r in report),
                   retrieval_skipped=sum(r["retrieval_skipped"] for r in report),
                   with_evidence=sum(bool(r["evidence_ids"]) for r in report),
                   repaired=sum(r["llm_calls"] == 2 for r in report),
                   errors=sorted({r["error"] for r in report if r["error"]}))
    return summary


def dev_threshold_metrics(rows):
    """TP/FP/FN of retrieve_evidence at 0.857 on the dev set, scored like calibrate.py (S15P31E101-674)."""
    tp = fp = fn = 0
    for row in (r for r in rows if r["set"] == "dev"):
        selected = {h["doc_id"] for h in routing.retrieve_evidence(row["question"])}
        expected = set(row["documents"])
        tp += len(selected & expected)
        fp += len(selected - expected)
        fn += len(expected - selected)
    return dict(threshold=routing.DOCUMENT_THRESHOLD, true_positive=tp, false_positive=fp, false_negative=fn)


def route_accuracy(rows):
    out = {}
    for name in SETS:
        subset = [r for r in rows if r["set"] == name]
        correct = sum(routing.classify_route(r["question"], r.get("previousQuestion")) == r["expected"] for r in subset)
        extra = sum(any(routing.classify_route(r["question"], r.get("previousQuestion"))[k] and not r["expected"][k]
                        for k in ("diet", "workout")) for r in subset)
        out[name] = dict(total=len(subset), exact=correct, unnecessary_lookups=extra)
    return out


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--cache", type=Path, help="MODEL_CACHE_DIR holding rag-chat/ (real E5)")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    configure_env()
    index = None
    if args.cache:
        os.environ["MODEL_CACHE_DIR"] = str(args.cache)
    else:
        index = SyntheticIndex()
    rows = load_sets()
    report = asyncio.run(compare(rows, index))
    real = index is None
    result = dict(index="e5" if real else "synthetic", summary=summarize(report),
                  routes=route_accuracy(rows) if real else None,
                  dev_retrieval=dev_threshold_metrics(rows) if real else None, rows=report)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({k: result[k] for k in ("index", "summary", "routes", "dev_retrieval")}, ensure_ascii=False))


if __name__ == "__main__":
    main()
