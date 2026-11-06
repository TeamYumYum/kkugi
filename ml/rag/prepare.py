"""Freeze the five explicitly approved sources and S1 tables; no crawling."""
import argparse
import hashlib
import json
import re
import urllib.request
from html.parser import HTMLParser
from pathlib import Path


class Text(HTMLParser):
    def __init__(self):
        super().__init__()
        self.parts, self.hidden = [], 0

    def handle_starttag(self, tag, attrs):
        if tag in ('script', 'style', 'noscript'):
            self.hidden += 1

    def handle_endtag(self, tag):
        if tag in ('script', 'style', 'noscript'):
            self.hidden = max(0, self.hidden - 1)

    def handle_data(self, data):
        if not self.hidden:
            self.parts.append(data)


ANCHORS = {
    'S01': ['total energy intake is balanced', 'Free sugars include', 'Fat is an essential nutrient',
            'Unsaturated fat (found', 'Saturated and trans fat can be replaced', 'In particular, industrially',
            'In adults, salt intake', 'Salt intake can be reduced'],
    'S02': ['Calories provide a measure', 'Total Sugars on the Nutrition Facts',
            'Added Sugars on the Nutrition Facts', 'Nutrients to get more of:',
            'Nutrients to get less of:', 'That is two times'],
    'S03': ['A portion is how much', 'Different products have different',
            'To see how many servings', 'The serving size on a food label may'],
    'S04': ['whole grains such as brown rice', 'a salad or other different-colored vegetables'],
    'S05': ['균형 있는 식품 섭취', '채소·과일 섭취 권장', '나트륨·당류·포화지방산 섭취 줄이기'],
}
END_ANCHORS = {
    ('S01', 2): 'fruit juice concentrates.',
    ('S02', 3): 'grams of Total Sugars in the product.',
    ('S03', 2): 'Depending on how much',
    ('S03', 3): 'Do a little math',
    ('S03', 4): 'For example,',
    ('S04', 1): 'Treats are okay',
    ('S04', 2): 'lean beef, pork,',
}


def source_range(sid, number, text, anchor):
    start = text.find(anchor)
    if start < 0:
        raise ValueError(f'anchor missing: {sid}:P{number:02}')
    if (sid, number) in END_ANCHORS:
        marker = END_ANCHORS[sid, number]
        end = text.find(marker, start)
        if end < 0:
            raise ValueError(f'end anchor missing: {sid}:P{number:02}')
        if marker.endswith('.'):
            end += len(marker)
    elif sid == 'S05':
        end = start + len(anchor)
    else:
        match = re.search(r'\.(?:\s+(?=[A-Z])|$)', text[start:])
        if not match:
            raise ValueError(f'sentence boundary missing: {sid}:P{number:02}')
        end = start + match.start() + 1
    return start, end


def prepare(approved, output):
    output.mkdir(parents=True, exist_ok=True)
    markdown = approved.read_text(encoding='utf-8')
    if 'human_approved' not in markdown or '`s1-v1`' not in markdown:
        raise ValueError('human-approved S1 required')
    sources, spans = {}, {}
    for sid, anchors in ANCHORS.items():
        line = next(x for x in markdown.splitlines() if x.startswith(f'| {sid} |'))
        url = re.search(r'\]\((https://[^)]+)\)', line)[1]
        snapshot = output / f'{sid}.json'
        if snapshot.exists():
            source = json.loads(snapshot.read_text(encoding='utf-8'))
        else:
            request = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0 (compatible; KkugiResearch/1.0)'})
            with urllib.request.urlopen(request, timeout=30) as response:
                parser = Text()
                parser.feed(response.read().decode('utf-8'))
            text = re.sub(r'\s+', ' ', ' '.join(parser.parts)).strip()
            source = {'id': sid, 'url': url, 'text': text, 'sha256': hashlib.sha256(text.encode()).hexdigest(),
                      'normalizer': 'html-data-whitespace-v1', 'metadata': line}
            snapshot.write_text(json.dumps(source, ensure_ascii=False), encoding='utf-8')
        sources[sid] = source
        text = source['text']
        if source['url'] != url or source['sha256'] != hashlib.sha256(text.encode()).hexdigest():
            raise ValueError(f'source snapshot mismatch: {sid}')
        for i, anchor in enumerate(anchors, 1):
            start, end = source_range(sid, i, text, anchor)
            spans[f'{sid}:P{i:02}'] = {'source_id': sid, 'source_hash': source['sha256'], 'start': start, 'end': end}
    documents = []
    for line in markdown.splitlines():
        if not re.match(r'^\| D\d{2} \|', line):
            continue
        did, title, text, span = [x.strip() for x in line.strip('|').split('|')]
        evidence = spans[span]
        documents.append({'id': did, 'title': title, 'text': text, 'version': 's1-v1',
                          'source_url': sources[evidence['source_id']]['url'], 'source_id': evidence['source_id'],
                          'source_hash': evidence['source_hash'], 'source_start': evidence['start'],
                          'source_end': evidence['end'], 'span_id': span})
    lookup = {d['id']: d for d in documents}
    splits = {'dev': [], 'final': []}
    for line in markdown.splitlines():
        if not re.match(r'^\| (DEV|FINAL)\d{2} \|', line):
            continue
        qid, kind, question, answer, reference = [x.strip() for x in line.strip('|').split('|')]
        evidence = []
        for did in re.findall(r'\bD\d{2}\b', reference):
            doc = lookup[did]
            evidence.append({**spans[doc['span_id']], 'span_id': doc['span_id'], 'support_docs': [did]})
        splits['dev' if qid.startswith('DEV') else 'final'].append(
            {'id': qid, 'kind': kind, 'question': question, 'expected': answer, 'evidence': evidence})
    payload = {'documents': documents, 'spans': spans, 'version': 's1-v1'}
    for name, value in [('corpus', payload), *splits.items()]:
        (output / f'{name}.json').write_text(json.dumps(value, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps({'documents': len(documents), 'dev': len(splits['dev']), 'final': len(splits['final'])}))


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('approved', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    prepare(args.approved, args.output)
