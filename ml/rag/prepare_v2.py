"""Compile the human-approved v2 document and Boolean evidence tables."""
import argparse
import copy
import itertools
import json
import re
from pathlib import Path

from ml.rag.core import chunk, digest, text_hash, validate
from ml.rag.scoring import group_covered

VERSION = 'dev-v2'
LINE_MAP = {
    'S06': [[84], [95], [89, 94], [86], [96], [99], [99], [84, 86, 99]],
    'S07': [[86], [101, 102], [95], [95], [93], [111, 112], [113], [95, 101, 102]],
    'S08': [[84, 87], [86], [102, 107], [89], [100], [109], [110], [123]],
    'S09': [[84, 88], [103, 104], [95], [96], [108, 109], [114, 116, 117], [116, 117], [120]],
}
# The selected sentences are the required claim, not the entire long document.
SENTENCES = {
    'L01': [[0, 1], [0, 1], [0, 1], [0, 1], [0, 2], [0, 1], [0], [0, 1]],
    'L02': [[0], [0, 1], [0, 1], [0, 1], [0, 2], [0, 1], [0], [0, 2]],
    'L03': [[0], [1], [0, 1], [0, 1], [1], [1, 2], [0], [0]],
    'L04': [[0, 1], [1], [0, 1], [0], [0], [0], [0, 1], [0, 1]],
    'L05': [[0], [0], [0], [1], [0], [0], [0, 1], [0]],
    'L06': [[0], [0], [0], [0], [0], [0, 1], [1], [0]],
}
# Corpus-wide equivalences, independent of held-out questions.
LONG_FOR_OLD = {'D01': 'L04.P01', 'D03': 'L04.P04', 'D05': 'L02.P02', 'D06': 'L02.P03',
                'D13': 'L06.P02', 'D15': 'L06.P03', 'D23': 'L01.P02', 'D24': 'L01.P06'}
OLD_FOR_LONG = {'L02.P02': 'D05', 'L02.P03': 'D06', 'L04.P01': 'D01', 'L04.P04': 'D03',
                'L06.P02': 'D13', 'L06.P03': 'D15', 'L01.P02': 'D23', 'L01.P06': 'D24'}


def formula(expression):
    """Parse + (AND), 또는 (OR), and parentheses to DNF, without eval."""
    pattern = r'L\d{2}\.P\d{2}|D\d{2}|또는|\+|\(|\)'
    tokens = re.findall(pattern, expression)
    if re.sub(pattern, '', expression).strip():
        raise ValueError('unknown evidence token')
    position = 0

    def atom():
        nonlocal position
        if position >= len(tokens):
            raise ValueError('incomplete evidence expression')
        token = tokens[position]
        position += 1
        if token == '(':
            result = disjunction()
            if position >= len(tokens) or tokens[position] != ')':
                raise ValueError('missing closing parenthesis')
            position += 1
            return result
        if not re.fullmatch(r'L\d{2}\.P\d{2}|D\d{2}', token):
            raise ValueError('expected evidence reference')
        return [[token]]

    def conjunction():
        nonlocal position
        value = atom()
        while position < len(tokens) and tokens[position] == '+':
            position += 1
            right = atom()
            value = [a + b for a in value for b in right]
        return value

    def disjunction():
        nonlocal position
        value = conjunction()
        while position < len(tokens) and tokens[position] == '또는':
            position += 1
            value += conjunction()
        return value

    # Top-level ANDs are distinct required evidence groups, preserving inner AND bundles.
    groups, depth, start, top_or = [], 0, 0, False
    for index, token in enumerate(tokens):
        depth += (token == '(') - (token == ')')
        if depth < 0:
            raise ValueError('unexpected closing parenthesis')
        if token == '+' and depth == 0:
            groups.append(tokens[start:index])
            start = index + 1
        if token == '또는' and depth == 0:
            top_or = True
    groups.append(tokens[start:])
    if len(groups) > 1 and not top_or:
        return [formula(' '.join(group))[0] for group in groups]
    value = disjunction()
    if position != len(tokens):
        raise ValueError('trailing evidence token')
    return [value]


def make_resolver(documents, paragraphs, source_data):
    lookup = {d['id']: d for d in documents}

    def resolve(ref, qid='', selected_sentences=None):
        doc = lookup[ref.split('.')[0]]
        if ref.startswith('D'):
            spans = [(0, len(doc['text']))]
            origins = [dict(source_id=doc['source_id'], source_hash=doc['source_hash'],
                            start=doc['source_start'], end=doc['source_end'])]
        else:
            paragraph = paragraphs[ref]
            number = int(ref[-2:]) - 1
            selected = {('XDEV10', 'L02.P03'): [2], ('XDEV22', 'L04.P02'): [2],
                        ('XDEV08', 'L06.P05'): [1]}.get((qid, ref), SENTENCES[doc['id']][number])
            if selected_sentences is not None:
                selected = selected_sentences
            spans = [(paragraph['start'] + paragraph['sentences'][i].start(),
                      paragraph['start'] + paragraph['sentences'][i].start() +
                      len(paragraph['sentences'][i].group().rstrip())) for i in selected]
            source = source_data[doc['source_id']]
            if doc['source_id'] in LINE_MAP:
                origins = [dict(source_id=source['id'], source_hash=source['sha256'],
                                start=source['offsets'][str(n)][0], end=source['offsets'][str(n)][1])
                           for n in LINE_MAP[doc['source_id']][number]]
            else:
                sections = {'L05': ['How can I keep track', 'How can I manage food portions at home',
                                    'How can I manage portions when eating out'],
                            'L06': ['How can I eat healthier', 'How can I handle roadblocks to healthy eating',
                                    'How can I eat well when away from home', 'I can do it!']}
                anchors = sections[doc['id']]
                starts = [source['text'].rfind(anchor) for anchor in anchors]
                if any(x < 0 for x in starts) or starts != sorted(starts):
                    raise ValueError('source section missing')
                if doc['id'] == 'L05':
                    section_index = 0 if number in (0, 1, 7) else 1
                    left, right = starts[section_index:section_index + 2]
                else:
                    section_index = 0 if number <= 2 else (1 if number in (3, 4, 6) else 2)
                    left, right = starts[section_index:section_index + 2]
                origins = [dict(source_id=doc['source_id'], source_hash=source['sha256'], start=left, end=right)]
        return [dict(doc_id=doc['id'], document_hash=text_hash(doc['text']), source_id=doc['source_id'],
                     source_hash=doc['source_hash'], start=left, end=right, source_refs=origins) for left, right in spans]

    def alternatives(ref, qid='', include_long=True):
        result = [resolve(ref, qid)]
        if ref == 'L01.P04':
            result.append(resolve(ref, qid, [2]))
        alias = LONG_FOR_OLD.get(ref) if ref.startswith('D') else OLD_FOR_LONG.get(ref)
        if alias and (include_long or alias.startswith('D')) and not (qid == 'XDEV10' and ref == 'L02.P03'):
            result.append(resolve(alias, qid))
        return result

    return alternatives


def prepare(approved, legacy, output):
    markdown = approved.read_text(encoding='utf-8')
    baseline = json.loads((legacy / 'corpus.json').read_text(encoding='utf-8'))
    old_queries = json.loads((legacy / 'dev.json').read_text(encoding='utf-8'))
    documents = copy.deepcopy(baseline['documents'])
    source_data = {}
    for path in legacy.glob('S*.json'):
        source = json.loads(path.read_text(encoding='utf-8'))
        source_data[source['id']] = source
    for sid in LINE_MAP:
        path = output / 'sources' / f'{sid}.json'
        source = json.loads(path.read_text(encoding='utf-8'))
        if sid == 'S08':
            source['lines']['123'] = (output / 'sources/S08-line123.txt').read_text(encoding='utf-8').strip()
        text, offsets = '', {}
        for line, value in sorted(source['lines'].items(), key=lambda x: int(x[0])):
            start = len(text)
            text += re.sub(r'\s+', ' ', value).strip() + '\n'
            offsets[line] = (start, len(text) - 1)
        source.update(text=text, sha256=text_hash(text), offsets=offsets)
        source_data[sid] = source
    paragraphs = {}
    for match in re.finditer(r'^### (L\d{2})\.[^\n]*\n(.*?)(?=^### L\d{2}\.|^## 4\.)', markdown, re.M | re.S):
        did, section = match.groups()
        sid = {'L01': 'S06', 'L02': 'S08', 'L03': 'S09', 'L04': 'S07', 'L05': 'S03', 'L06': 'S04'}[did]
        source = source_data.get(sid) or json.loads((legacy / f'{sid}.json').read_text(encoding='utf-8'))
        body = ''
        for ref, text in re.findall(r'^\*\*(L\d{2}\.P\d{2})\*\* (.*)$', section, re.M):
            start = len(body)
            body += text + '\n\n'
            sentences = list(re.finditer(r'[^.!?]+[.!?](?:\s+|$)', text))
            paragraphs[ref] = {'doc_id': did, 'start': start, 'text': text, 'sentences': sentences}
        body = body.removesuffix('\n\n')
        documents.append(dict(id=did, text=body, title=match[0].splitlines()[0], version=VERSION,
                              source_id=sid, source_url=source['url'], source_hash=source['sha256'],
                              source_start=0, source_end=len(source['text'])))
        source_data[sid] = source
    alternatives = make_resolver(documents, paragraphs, source_data)

    def convert_old(include_long):
        queries = copy.deepcopy(old_queries)
        for query in queries:
            for i, evidence in enumerate(query['evidence']):
                refs = evidence['support_docs']
                evidence['alternatives'] = [bundle for ref in refs for bundle in alternatives(ref, include_long=include_long)]
                evidence['evidence_id'] = f'{query["id"]}:G{i + 1}'
            query['family'] = 'legacy:' + query['id']
        return queries

    new_queries = []
    for line in markdown.splitlines():
        if not re.match(r'^\| XDEV\d{2} \|', line):
            continue
        cells = [x.strip() for x in line.strip('|').split('|')]
        qid, question, expected = cells[:3]
        number = int(qid[-2:])
        query = dict(id=qid, question=question, expected=expected, evidence=[],
                     kind=['synonym', 'ellipsis', 'similar', 'multi', 'excluded'][(number - 1) // 8],
                     family=next((name for name, values in {
                         'serving': [1, 2, 9, 19, 22, 30], 'sugars': [3, 10, 17, 26],
                         'dv': [4, 12, 13, 14, 18], 'claim-vs-energy': [5, 11, 20],
                         'portion-practice': [6, 7, 15, 23, 28], 'meal-preparation': [8, 16, 24, 29, 32],
                         'energy-reference': [21, 31], 'combined-labels': [25, 27]}.items() if number in values), 'excluded'))
        if number <= 32:
            for i, group in enumerate(formula(cells[3])):
                bundles = []
                for alternative in group:
                    for options in itertools.product(*(alternatives(ref, qid) for ref in alternative)):
                        bundles.append([target for option in options for target in option])
                # Remove exact duplicate alternatives without changing logical meaning.
                bundles = list({digest(bundle): bundle for bundle in bundles}.values())
                query['evidence'].append(dict(span_id=f'{qid}:G{i + 1}', evidence_id=f'{qid}:G{i + 1}', alternatives=bundles))
        new_queries.append(query)
    validate(documents)
    if len(documents) != 30 or len(new_queries) != 40:
        raise ValueError('unexpected approved data count')
    old_chunks = chunk(baseline['documents'])
    for query in new_queries:
        query['long_dependency_by_gold'] = bool(query['evidence']) and not all(group_covered(old_chunks, e) for e in query['evidence'])
    for condition, corpus, queries in [('A', baseline, convert_old(False)),
                                        ('B', {**baseline, 'version': VERSION, 'documents': documents}, convert_old(True)),
                                        ('C', {**baseline, 'version': VERSION, 'documents': documents}, new_queries)]:
        for name, value in [('corpus', corpus), ('queries', queries)]:
            path = output / f'{condition}-{name}.json'
            content = json.dumps(value, ensure_ascii=False, indent=2)
            if path.exists() and path.read_text(encoding='utf-8') != content:
                raise ValueError('existing suite differs; use a new version directory')
            path.write_text(content, encoding='utf-8', newline='\n')
    (output / 'A-legacy-queries.json').write_text(json.dumps(old_queries, ensure_ascii=False, indent=2), encoding='utf-8', newline='\n')
    (output / 'source-manifest.json').write_text(json.dumps(source_data, ensure_ascii=False, indent=2), encoding='utf-8', newline='\n')
    manifest = dict(version=VERSION, scorer_version='grounding-v2', approval_hash=text_hash(markdown),
                    prepare_code_hash=text_hash(Path(__file__).read_text(encoding='utf-8')),
                    files={p.name: text_hash(p.read_text(encoding='utf-8')) for p in output.glob('*.json')
                           if p.name != 'suite-manifest.json'})
    (output / 'suite-manifest.json').write_text(json.dumps(manifest, indent=2), encoding='utf-8', newline='\n')
    print(json.dumps({'version': VERSION, 'documents': len(documents), 'new_queries': len(new_queries),
                      'approval_hash': text_hash(markdown)}))


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('approved', type=Path)
    parser.add_argument('legacy', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    prepare(args.approved, args.legacy, args.output)
