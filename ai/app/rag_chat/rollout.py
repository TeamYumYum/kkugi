"""Which v2 chat orchestrator serves one request (S15P31E101-823).

RAG_ORCHESTRATOR=legacy|lcel forces one path for every request (the rollback switch).
RAG_ORCHESTRATOR=auto (the default) sends RAG_LCEL_RATIO percent of requests to lcel.

The split is deterministic: bucket = sha256(salt:rollout key) mod 100, lcel when bucket < ratio.
- The same key always lands in the same bucket, so a caller that sends a stable key per member
  (X-Rollout-Key) keeps that member on one path. Without the header the key is the request id,
  so every request is an independent draw.
- Raising the ratio only moves buckets from legacy to lcel, never back, so a member never flips
  between paths while the rollout advances. Lowering it is the reverse.
- The salt is fixed; changing it reshuffles every member.
The key itself is never logged, only its bucket.
"""
from dataclasses import dataclass
import hashlib
import re

from app.server_config import RAG_ORCHESTRATORS

SALT = "kkugi-rag-lcel-canary-v1"
_RATIO = re.compile(r"100|[1-9]?[0-9]")


class RolloutConfigError(ValueError):
    """RAG_ORCHESTRATOR or RAG_LCEL_RATIO has a value that must not silently pick a path."""


@dataclass(frozen=True)
class Decision:
    path: str  # legacy | lcel
    mode: str  # forced | ratio
    ratio: int | None
    bucket: int | None


def parse_ratio(raw):
    value = str(raw).strip()
    if not _RATIO.fullmatch(value):
        raise RolloutConfigError("RAG_LCEL_RATIO")
    return int(value)


def bucket(key):
    digest = hashlib.sha256(f"{SALT}:{key}".encode("utf-8")).digest()
    return int.from_bytes(digest[:8], "big") % 100


def decide(orchestrator, raw_ratio, key):
    if orchestrator not in RAG_ORCHESTRATORS:
        raise RolloutConfigError("RAG_ORCHESTRATOR")
    if orchestrator != "auto":
        # A forced path ignores the ratio, so the rollback switch works even if the ratio is broken.
        return Decision(orchestrator, "forced", None, None)
    ratio = parse_ratio(raw_ratio)
    position = bucket(key)
    return Decision("lcel" if position < ratio else "legacy", "ratio", ratio, position)
