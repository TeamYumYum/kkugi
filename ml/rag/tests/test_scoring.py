import copy
import unittest

from ml.rag.core import chunk, metrics, text_hash
from ml.rag.prepare_v2 import formula
from ml.rag.scoring import covered_range, group_covered


def document(name='D01', size=1000):
    return dict(id=name, text='x' * size, version='fixture-v2', source_url='https://example.org',
                source_id='S01', source_hash='source-v1', source_start=0, source_end=1000)


def interval(doc, start, end):
    return dict(doc_id=doc['id'], document_hash=text_hash(doc['text']), source_id=doc['source_id'],
                source_hash=doc['source_hash'], start=start, end=end)


def evidence(identity, alternatives):
    return dict(span_id=identity, evidence_id=identity, alternatives=alternatives)


class RangeScoring(unittest.TestCase):
    def test_required_paragraph_without_rest_of_document(self):
        doc = document()
        chunks = chunk([doc])
        required = interval(doc, 545, 565)
        self.assertTrue(covered_range(chunks[3:4], required))
        self.assertFalse(covered_range(chunks[:3], required))

    def test_partial_union_gap_and_overlap(self):
        doc = document(size=30)
        chunks = chunk([doc], 10)
        required = interval(doc, 8, 12)
        self.assertFalse(covered_range(chunks[:1], required))
        self.assertTrue(covered_range(chunks[:2], required))
        gap = copy.deepcopy(chunks[:2])
        gap[1]['start'] = 11
        self.assertFalse(covered_range(gap, required))
        overlap = copy.deepcopy(chunks[:2])
        overlap[1]['start'] = 9
        self.assertTrue(covered_range(overlap, required))

    def test_different_document_hash_or_source_cannot_fill_gap(self):
        doc = document(size=30)
        chunks = chunk([doc], 10)
        required = interval(doc, 8, 12)
        for field in ('doc_id', 'document_hash', 'source_hash', 'source_id'):
            with self.subTest(field=field):
                changed = copy.deepcopy(chunks[:2])
                changed[1][field] = 'different'
                self.assertFalse(covered_range(changed, required))

    def test_invalid_required_ranges_are_rejected(self):
        doc = document()
        chunks = chunk([doc])
        for start, end in [(4, 4), (-1, 4), (8, 4), (True, 4), (0, 1001)]:
            with self.subTest(start=start, end=end), self.assertRaises(ValueError):
                covered_range(chunks, interval(doc, start, end))

    def test_alternatives_and_conjunctive_bundle(self):
        one, two = document('D01', 30), document('D02', 30)
        chunks = chunk([one, two], 10)
        group = evidence('claim', [[interval(one, 8, 12), interval(two, 1, 4)], [interval(two, 25, 28)]])
        self.assertFalse(group_covered(chunks[:2], group))
        self.assertTrue(group_covered(chunks[:4], group))
        self.assertTrue(group_covered(chunks[-1:], group))

    def test_duplicate_alternative_and_group_do_not_inflate_metrics(self):
        doc = document(size=30)
        chunks = chunk([doc], 10)
        target = interval(doc, 1, 4)
        group = evidence('one-claim', [[target], [target]])
        query = dict(id='q', evidence=[group, group])
        result = metrics([query], {'q': chunks})
        self.assertEqual(result['metrics']['recall@1'], 1)
        self.assertEqual(result['multi_evidence_questions'], 0)

    def test_multiple_required_groups_and_excluded_denominator(self):
        doc = document(size=30)
        chunks = chunk([doc], 10)
        query = dict(id='q', evidence=[evidence('a', [[interval(doc, 1, 4)]]),
                                       evidence('b', [[interval(doc, 25, 28)]])])
        result = metrics([query, dict(id='excluded', evidence=[])], {'q': chunks[:2]})
        self.assertEqual((result['answerable'], result['excluded']), (1, 1))
        self.assertEqual(result['metrics']['recall@3'], .5)
        self.assertEqual(result['metrics']['hit@3'], 1)
        self.assertEqual(result['metrics']['multi_all@3'], 0)
        self.assertEqual(result['metrics']['unique_documents@3'], 1)
        self.assertEqual(result['metrics']['duplicate_chunks@3'], 1)

    def test_mrr_uses_first_prefix_covering_complete_claim(self):
        doc = document(size=30)
        chunks = chunk([doc], 10)
        group = evidence('boundary', [[interval(doc, 8, 12)]])
        result = metrics([dict(id='q', evidence=[group])], {'q': chunks})
        self.assertEqual(result['metrics']['mrr@5'], .5)

    def test_conflicting_groups_and_duplicate_queries_fail(self):
        doc = document(size=30)
        a = evidence('same', [[interval(doc, 1, 4)]])
        b = evidence('same', [[interval(doc, 11, 14)]])
        with self.assertRaisesRegex(ValueError, 'conflicting'):
            metrics([dict(id='q', evidence=[a, b])], {'q': []})
        with self.assertRaisesRegex(ValueError, 'duplicate query'):
            metrics([dict(id='q', evidence=[]), dict(id='q', evidence=[])], {})


class EvidenceFormula(unittest.TestCase):
    def test_top_level_and_separate_required_groups(self):
        self.assertEqual(formula('(D01 또는 D02) + D03'), [[['D01'], ['D02']], [['D03']]])

    def test_alternative_can_require_multiple_documents(self):
        self.assertEqual(formula('D01 또는 (D02 + D03)'), [[['D01'], ['D02', 'D03']]])

    def test_nested_or_is_distributed_without_consuming_tokens_twice(self):
        self.assertEqual(formula('((D01 또는 D02) + D03)'), [[['D01', 'D03'], ['D02', 'D03']]])
        self.assertEqual(formula('D01 또는 D02 + D03'), [[['D01'], ['D02', 'D03']]])

    def test_malformed_formulas_fail(self):
        for expression in ('', 'D01 +', '(D01', 'D01)', 'D01 + unknown', 'D01 D02'):
            with self.subTest(expression=expression), self.assertRaises(ValueError):
                formula(expression)


if __name__ == '__main__':
    unittest.main()
