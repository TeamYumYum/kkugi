"""Select the v2 retrieval cutoff on the synthetic development set only."""
import json
from pathlib import Path

from app.rag_chat.personalized_routing import classify_route, ranked_documents

DEV = Path(__file__).with_name("dev.jsonl")


def main():
    rows = [json.loads(line) for line in DEV.read_text(encoding="utf-8").splitlines()]
    ranked = []
    mismatched = []
    for i, row in enumerate(rows, 1):
        route = classify_route(row["question"], row.get("previousQuestion"))
        if route != row["expected"]:
            mismatched.append((i, route))
        seen_sources, seen_texts, candidates = set(), set(), []
        for score, doc in ranked_documents(row["question"]):
            text = " ".join(doc["text"].split())
            if doc["source_url"] not in seen_sources and text not in seen_texts:
                candidates.append((score, doc["doc_id"]))
                seen_sources.add(doc["source_url"])
                seen_texts.add(text)
            if len(candidates) == 3:
                break
        ranked.append((candidates, set(row["documents"])))
    outcomes = []
    for n in range(700, 991):
        cutoff = n / 1000
        tp = fp = fn = 0
        for candidates, expected in ranked:
            selected = {doc for score, doc in candidates if score >= cutoff}
            tp += len(selected & expected)
            fp += len(selected - expected)
            fn += len(expected - selected)
        fscore = 2 * tp / max(1, 2 * tp + fp + fn)
        outcomes.append((fscore, -fp, cutoff, tp, fn))
    score, neg_fp, cutoff, tp, fn = max(outcomes)
    print(json.dumps(dict(rows=len(rows), route_mismatches=mismatched, cutoff=cutoff,
                          f1=score, true_positive=tp, false_positive=-neg_fp, false_negative=fn)))


if __name__ == "__main__":
    main()

