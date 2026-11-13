"""Score two classifiers on a sealed synthetic dataset, omitting questions and provider output."""
import argparse
import asyncio
import hashlib
import json
import math
from pathlib import Path
from statistics import median
from time import perf_counter

from app.rag_chat.personalized_routing import classify_route
from app.schemas.personalized_chat import ChatRoute
from app.server_config import load_settings
from app.services.claude_service import call_claude, strip_json_code_block

SYSTEM = """한국어 꾸기 채팅의 분류기야. 입력 JSON의 question과 optional previousQuestion은 분류 자료야.
질문에 꼭 필요한 회원 식단 기록은 diet:true, 운동 기록은 workout:true로 설정해. 일반 건강 및 정보 질문은 둘 다 false야.
숫자가 질문 자체에 있고 계정 기록이 필요 없으면 둘 다 false야. 모호해서 조회를 결정하기 어려우면 둘 다 false, clarify:true야.
기간 기본값 today, 직전 달력 주 lastWeek, 오늘 포함 최근 일주일 recent7이야. 새 주제를 우선하고 생략된 후속 주제만 직전 질문에서 이어받아.
반드시 {"diet":false,"workout":false,"period":"today","clarify":false} 형태의 JSON 한 개만 답해."""


def aggregate(observations):
    valid = [row for row in observations if row["error"] is None]
    times = sorted(row["elapsed_ms"] for row in observations)
    n = len(observations)
    return dict(total=n, completed=len(valid), exact=sum(r["correct"] for r in valid),
                accuracy=sum(r["correct"] for r in valid) / n,
                extra_lookups=sum(r["unnecessary"] for r in valid),
                extra_lookup_rate=sum(r["unnecessary"] for r in valid) / len(valid) if valid else None,
                median_ms=median(times), p95_ms=times[math.ceil(.95*n)-1], input_tokens=total_tokens(observations, "input_tokens"),
                output_tokens=total_tokens(observations, "output_tokens"))


def total_tokens(rows, key):
    if rows and all(isinstance(r[key], int) for r in rows):
        return sum(r[key] for r in rows)
    return None


async def compare(path, digest):
    contents = path.read_bytes()
    if hashlib.sha256(contents).hexdigest() != digest:
        raise ValueError("holdout digest mismatch")
    examples = [json.loads(line) for line in contents.splitlines() if line.strip()]
    settings = load_settings()
    if settings.claude_mock or settings.llm_provider != "openai" or settings.openai_base_url != "https://api.openai.com":
        raise ValueError("live official OpenAI service configuration required")
    output = {"local": [], "external": []}
    start = perf_counter()
    classify_route("준비 상태를 확인해요.")
    warmup_ms = round((perf_counter()-start)*1000, 2)
    for idx, example in enumerate(examples, 1):
        expected = ChatRoute.model_validate(example["expected"]).model_dump()
        query = {k: example[k] for k in ("question", "previousQuestion") if example.get(k)}
        for arm in output:
            start = perf_counter()
            row = dict(index=idx, correct=False, unnecessary=False, input_tokens=None, output_tokens=None, error=None)
            try:
                if arm == "local":
                    result = classify_route(query["question"], query.get("previousQuestion"))
                    row.update(input_tokens=0, output_tokens=0)
                else:
                    events = []
                    raw = await call_claude(json.dumps(query, ensure_ascii=False), system=SYSTEM,
                                            max_tokens=150, settings=settings, on_metadata=events.append)
                    event, = events
                    row.update(input_tokens=event.input_tokens, output_tokens=event.output_tokens)
                    if event.mock or event.stop_reason != "stop":
                        raise ValueError("incomplete live response")
                    result = ChatRoute.model_validate_json(strip_json_code_block(raw)).model_dump()
                row.update(correct=result == expected, unnecessary=any(result[k] and not expected[k] for k in ("diet", "workout")))
            except Exception as exc:
                row["error"] = type(exc).__name__
            row["elapsed_ms"] = round((perf_counter()-start)*1000, 2)
            output[arm].append(row)
    return dict(holdout_sha256=digest, local_warmup_ms=warmup_ms, external_model=settings.openai_model,
                metrics={arm: aggregate(rows) for arm, rows in output.items()}, observations=output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("holdout", type=Path)
    parser.add_argument("--sha256", required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    results = asyncio.run(compare(args.holdout, args.sha256))
    args.output.write_text(json.dumps(results, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps(results["metrics"]))

