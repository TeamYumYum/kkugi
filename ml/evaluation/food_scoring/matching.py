"""Exact cardinality / IoU sum / assignment-vector optimization."""
from fractions import Fraction
from .numbers import iou


def optimize(ids, raw_count, weights):
    """Unit-capacity min-cost max-flow; weights keyed by (truth ID, raw slot)."""
    ids = sorted(ids)
    if not ids or not raw_count:
        return ()
    g = len(ids); source = g + raw_count; sink = source + 1
    graph = [[] for _ in range(sink + 1)]

    def edge(a, b, cost):
        forward = [b, len(graph[b]), 1, cost]
        reverse = [a, len(graph[a]), 0, (-cost[0], -cost[1])]
        graph[a].append(forward); graph[b].append(reverse)
        return forward

    zero = (Fraction(), 0)
    selected = []
    for i, id in enumerate(ids):
        edge(source, i, zero)
        for j in range(raw_count):
            if (id, j) in weights:
                cost = (-weights[id, j], (j-raw_count)*(raw_count+1)**(g-1-i))
                selected.append((id, j, edge(i, g+j, cost)))
    for j in range(raw_count):
        edge(g+j, sink, zero)
    while True:
        distances = [None]*len(graph); distances[source] = zero
        parents = [None]*len(graph)
        for _ in range(len(graph)-1):
            changed = False
            for a, adjacency in enumerate(graph):
                if distances[a] is None:
                    continue
                for k, e in enumerate(adjacency):
                    if not e[2]:
                        continue
                    candidate = (distances[a][0]+e[3][0], distances[a][1]+e[3][1])
                    if distances[e[0]] is None or candidate < distances[e[0]]:
                        distances[e[0]] = candidate; parents[e[0]] = (a, k); changed = True
            if not changed:
                break
        if parents[sink] is None:
            break
        node = sink
        while node != source:
            a, k = parents[node]; e = graph[a][k]
            e[2] -= 1; graph[node][e[1]][2] += 1
            node = a
    return tuple((id, j) for id, j, e in selected if not e[2])


def match(truth_boxes, prediction_boxes, raw_count):
    weights = {}
    for id, a in truth_boxes.items():
        for j, b in prediction_boxes.items():
            value = iou(a, b)
            if value >= Fraction(1, 2):
                weights[id, j] = value
    return optimize(truth_boxes, raw_count, weights)


def ignore_remaining(matches, truth_boxes, ignores, predictions):
    used = {j for _, j in matches}
    result = []
    for j, b in predictions.items():
        if j in used:
            continue
        ids = tuple(sorted(id for id, a in ignores.items() if iou(a, b) >= Fraction(1, 2)))
        if ids:
            overlap = any(iou(a, b) >= Fraction(1, 2) for a in truth_boxes.values())
            result.append((j, ids, overlap))
    return tuple(result)
