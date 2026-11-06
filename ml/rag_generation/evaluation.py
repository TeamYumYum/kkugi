"""Structure checks and explicit human judgments; never grade quality from mocks."""
from collections import Counter


def summarize(rows):
    result = {}
    for category in sorted({r['category'] for r in rows}):
        subset = [r for r in rows if r['category'] == category]
        reviewed = [r for r in subset if type(r.get('human_pass')) is bool]
        live = all(r.get('mode') == 'live' for r in subset)
        result[category] = dict(total=len(subset), statuses=dict(Counter(r['status'] for r in subset)),
            human_reviewed=len(reviewed), human_pass=sum(r['human_pass'] for r in reviewed),
            quality_rate=(sum(r['human_pass'] for r in reviewed) / len(subset)
                          if live and len(reviewed) == len(subset) else None))
    return result
