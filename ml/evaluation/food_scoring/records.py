"""Internal, synthetic-only records. No transport or file schema is provided."""
from dataclasses import dataclass, field
from fractions import Fraction
from typing import Any


@dataclass(frozen=True)
class Definition:
    dictionary: tuple[str, ...]
    existing: tuple[str, ...]
    new: tuple[str, ...]
    aliases: tuple[tuple[str, str], ...] = ()
    substitutions: tuple[tuple[str, str], ...] = ()
    approved: bool = True
    synthetic: bool = True
    versions: tuple[str, ...] = ("synthetic-definition-v1",)


@dataclass(frozen=True)
class Truth:
    id: str
    object_id: str
    box: Any
    name: str | None
    drink: bool = False
    sauce: bool = False
    uncertain: bool = False

    @property
    def ignored(self):
        return self.drink or self.sauce

    @property
    def excluded(self):
        return self.ignored or self.uncertain


@dataclass(frozen=True)
class Photo:
    id: str
    cluster: str
    width: Any
    height: Any
    objects: tuple[Truth, ...]
    upright: bool = True
    complete: bool = True
    boundaries_reviewed: bool = True


@dataclass(frozen=True)
class Slot:
    box: Any
    candidates: Any


@dataclass(frozen=True)
class Event:
    attempt: int
    time: Any
    status: str
    payload: Any = None


@dataclass(frozen=True)
class Request:
    id: str
    photo_id: str
    condition: str = "synthetic-c1"
    events: tuple[Event, ...] = ()


@dataclass(frozen=True)
class Run:
    model_hash: str
    preprocess_hash: str
    shared: tuple[str, ...]
    photos: tuple[Photo, ...]
    requests: tuple[Request, ...]
    # Frozen manifest is independent of response availability.
    manifest: tuple[tuple[str, str, str], ...]
    synthetic: bool = True


@dataclass(frozen=True)
class RequestResult:
    status: str
    payload: Any
    elapsed: Fraction
    attempts: tuple[Event, ...]
    observations: tuple[Event, ...] = ()
    reason: str | None = None


@dataclass(frozen=True)
class FoodResult:
    truth_id: str
    name: str
    exact: int
    sim: int
    prediction: int | None


@dataclass(frozen=True)
class PhotoResult:
    photo_id: str
    cluster: str
    foods: tuple[FoodResult, ...]
    tp: int
    fp: int
    fn: int
    ignored: tuple[tuple[int, tuple[str, ...], bool], ...]
    matches: tuple[tuple[str, int], ...]
    base: int
    excluded: int
    reasons: tuple[tuple[str, tuple[str, ...], str], ...]
    unnamed_tp: int
    name_errors: tuple[int, ...]
    box_errors: tuple[int, ...]
    request: RequestResult
    precision_unknown: bool = False


@dataclass(frozen=True)
class Summary:
    metrics: dict[str, Fraction | None]
    counts: dict[str, int]
    class_counts: dict[str, tuple[int, int, int, int]]
    reasons: tuple[str, ...]
    minimum_ok: bool


@dataclass(frozen=True)
class Draw:
    repeat: int
    order: int
    cluster_id: str
    cluster_index: int
    counter: int


@dataclass(frozen=True)
class AuditHeader:
    clusters: tuple[str, ...]
    versions: tuple[str, ...]
    models: tuple[tuple[str, str], ...]
    repeats: int = 10000
    algorithm: str = "vision-w02-bootstrap-v1|20261028"


@dataclass(frozen=True)
class AuditBatch:
    number: int
    draws: tuple[Draw, ...]
    digest: str


@dataclass(frozen=True)
class Receipt:
    number: int
    count: int
    first: Draw | None
    last: Draw | None
    digest: str


@dataclass(frozen=True)
class AuditFooter:
    generated: int
    used: int
    acknowledged: int
    last: Draw | None
    counter: int
    accepted: int
    rejected: int
    digest: str


@dataclass(frozen=True)
class BootstrapResult:
    complete: bool
    intervals: tuple[dict[str, tuple[Fraction, Fraction] | None], ...]
    reasons: tuple[tuple[str, ...], ...]
    generated: int
    used: int
    acknowledged: int
    error: str | None = None
    footer: AuditFooter | None = None


@dataclass(frozen=True)
class Evaluation:
    status: str
    summaries: tuple[Summary, ...] = ()
    bootstrap: BootstrapResult | None = None
    decisions: tuple[dict[str, Any], ...] = ()
    reasons: tuple[str, ...] = ()
    scope: str = "synthetic-only"
