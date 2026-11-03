# Synthetic food scoring (W02)

This package accepts only in-memory synthetic `Definition` and `Run` dataclasses.
It does not load images, files, annotations, checkpoints, model predictions, or
models. It supplies no CLI, file writer, network client, or service/API schema.
Existing `photo_meal` and Production Top1 gates are unchanged.

`engine.evaluate_runs(definition, (baseline, candidate), audit_sink)` validates
the frozen manifest and truth. It evaluates each logical request once and matches
boxes. It then aggregates sparse cluster statistics and performs 10,000 shared
cluster bootstrap repetitions. Baseline/candidate model and preprocessing hashes may
differ. Actual common truth/manifest/cluster connections and shared versions
must match. A missing model response is a failed request, not missing truth.

Coordinates are upright continuous pixel boundaries supplied as integers,
finite decimal strings, or `Decimal`. Boolean and binary float tokens are
invalid. Fraction arithmetic preserves exact IoU, thresholds, optimization,
scores, regressions, and linear percentiles. Each coordinate must lie within
the declared image dimensions. Invalid truth holds the assessment; invalid
model boxes retain one false-positive slot apiece. Slots are never renumbered.

The matcher maximizes count, then exact IoU sum, then minimizes the raw-index
assignment vector in Unicode truth-ID order. It uses unit-capacity min-cost
max-flow with Bellman–Ford residual paths, O(KVE) arithmetic operations and
O(V+E) graph storage. Large integer/rational bit cost is additional. Candidate
names never influence matching. Normal targets are matched before remaining
predictions can overlap ignore regions at IoU >= 1/2. All ignore IDs and the
normal-overlap flag are retained. Unknown-name objects participate in detection.

Names use at most five raw ordered values, approved exact aliases, first-value
deduplication, and explicit directed substitutions. There is no sixth-rank
refill or reverse/transitive substitution. Empty/unknown-alone is abstention;
malformed names fail the entire region's naming result without erasing a valid
box. All exclusion reasons are retained. The primary reason follows the order
drink > sauce > uncertain. Excluded objects count once against the all-object base.

Approved sim pairs come only from the W03 sim table (S15P31E101-431). The
committed file is `ml/evaluation/sim_table/sim_table_v1.json`; its source is
`docs/ml/vision-supported-foods.md` sections 3.2 and 4. `sim_table.parse(bytes,
expected_sha256)` rejects a SHA mismatch, unknown keys, duplicate pairs, and an
unknown basis. It also rejects a truth outside `eval_only_ids` and an
evaluation-only candidate. Each `eval_only_ids` entry is `local-name:v1:<name>`.
`sim_table.apply(definition, table, canonical_id_version=...)` refuses
preset substitutions, a different canonical ID version, and supported-class
evaluation-only IDs. It also refuses candidates outside the dictionary. It then
appends missing evaluation-only IDs to the dictionary, sets `substitutions` to
the table pairs, and records `sim-table:<version>:<sha256>` in `versions`.
Evaluation-only IDs count only in the all-target micro. The module opens no
files; the caller reads the committed bytes. A changed table needs a new
version and file.

Request times are exact seconds since Spring completed receiving the photo.
Event histories retain raw order and terminal timestamps. Attempt numbering is
1/2. Only `transport_failure` permits attempt 2. `success`, `error`, `timeout`,
and `transport_failure` are terminal records. Identical terminal copies are
idempotent. Conflicting terminals invalidate the whole response. `partial` is
observation only. The synthetic caller explicitly marks a response as `late` if it arrives after
a recorded attempt terminal. A `late` response cannot rescue the request.
No success after 10 seconds is accepted. The first valid completion is retained;
malformed model output is not hidden by retry. This evaluates histories, not a
service retry implementation. All raw events remain in the photo result.

`Summary` exposes four naming aggregates for exact and sim:

- existing class macro
- new class macro
- balanced 50:50
- all-target food micro (including supported-outside dictionary IDs)

The following values are separate from these aggregates:

- per-class food/success/cluster counts and intervals
- regular and strict photo rates
- detection precision
- exclusion counts/rates and ignore counts
- request errors and raw attempt counts

 Zero denominators
remain `None` with reasons. Classes missing in any bootstrap repetition hold
all intervals. Any zero precision denominator holds precision intervals and
prevents quality passing. These repetitions are never discarded or redrawn.
Minimum original samples (30 group clusters, 10 foods/5 clusters per class)
are independent of the CI threshold tests. A synthetic success cannot authorize
real evaluation or Production promotion. Existing-class exact and sim regressions
must independently be nonnegative. Real Production Top1 and CPU gates remain
outside this standalone module.

## Full audit contract

The caller supplies `header`, `batch`, and `footer` methods. `header` returns the
identical `AuditHeader` value. Every immutable `AuditBatch` contains the actual
draws used in statistics, in order, bounded by `batch_size`. A draw retains
repeat/order/original-cluster-ID/cluster-index/used-counter. Before returning a
`Receipt`, the caller must preserve **all rows and their order** in its allowed
recording destination. It acknowledges number, count, first/last draw, and
digest. The product cannot independently inspect a caller's storage; a caller
that lies about storage violates this contract. Digest-only sinks are invalid.
Tests use a `MemoryAudit` caller retaining every tuple. No external-storage
implementation or permission is supplied here.

The next batch is not emitted until the current receipt agrees. The final
footer records generated/used/acknowledged counts, last identity, and next counter.
It also records accepted/rejected counts and stream digest. The sink must return that footer.
Missing sink/header/receipt/footer, mismatches, cancellation, exceptions, and
memory exhaustion yield `incomplete`, never completed CI/quality. Partial
counts are retained. No remaining audit rows are regenerated to hide a stop.
Statistical holds and audit completion are distinct.

SHA-256 input is UTF-8 `vision-w02-bootstrap-v1|20261028|` plus the counter's
decimal representation (starts zero); digest is unsigned big-endian. Rejection
uses X < 2^256 - (2^256 mod N), then index X mod N. All models and metrics share
the same continuous stream and Unicode-sorted clusters. Percentiles use exact
h=(10000-1)p and linear interpolation, p=1/40 and 39/40. Header records versions
and Python version; digest bytes use Python tuple repr plus newline per draw.

Product storage is sparse cluster statistics plus O(10000P) exact CI values,
O(N+classes+P+batch_size) working storage. Caller full audit storage is O(10000N).
Time is O(10000S + 10000P log 10000 + 10000N hash operations), beyond matching.
No arbitrary input-size or decimal precision cutoff replaces exact semantics.

## Verification

From the repository root, use the existing Python environment without installing
dependencies: `python -m pytest ml/evaluation/tests/test_food_scoring_*.py -q`.
PowerShell users can pass the twelve explicit paths or the tests directory.
The complete existing regression command is `python -m pytest ml/evaluation/tests -q`.
It additionally runs existing synthetic ONNX/Pillow/torch tests and the approved
closed local 127.0.0.1:9 error check. No real model, real data, remote MLflow,
GPU, or learning is authorized by these commands or synthetic results.
