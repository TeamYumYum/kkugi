"""Held-out converter tests use synthetic queries and the approved dev split only."""
import json
import os
import unittest
from pathlib import Path

from ml.rag.final_eval import PAIRS, catalog, convert


class FinalConversionTests(unittest.TestCase):
    def test_preserves_or_groups_original_fields_and_exclusions(self):
        queries = [dict(id='fixture', question='synthetic', evidence=[
            dict(span_id='a', support_docs=['D01', 'D02']),
            dict(span_id='b', support_docs=['D02'])]),
            dict(id='out', question='excluded', evidence=[])]
        result = convert(queries, {'D01': [['short'], ['long']], 'D02': [['other']]})
        self.assertEqual(result[0]['evidence'][0]['alternatives'], [['short'], ['long'], ['other']])
        self.assertEqual(result[0]['evidence'][1]['alternatives'], [['other']])
        self.assertEqual(result[0]['question'], queries[0]['question'])
        self.assertNotIn('alternatives', queries[0]['evidence'][0])
        self.assertEqual(result[1]['evidence'], [])

    def test_unknown_support_document_fails(self):
        with self.assertRaises(KeyError):
            convert([dict(id='x', evidence=[dict(support_docs=['unknown'])])], {})

    def test_only_two_fixed_pairs(self):
        self.assertEqual(PAIRS, [('kure', 'O1'), ('keyword', 'SO')])

    @unittest.skipUnless(os.environ.get('RAG_APPROVED_SUITE'), 'local approved corpus required')
    def test_catalog_exactly_reproduces_approved_development_gold(self):
        suite = Path(os.environ['RAG_APPROVED_SUITE'])
        evidence_catalog = catalog(suite)
        self.assertEqual(len(evidence_catalog), 24)
        old = json.loads(Path('plans/rag-artifacts/data/dev.json').read_text(encoding='utf-8'))
        expected = json.loads((suite / 'B-queries.json').read_text(encoding='utf-8'))
        self.assertEqual(convert(old, evidence_catalog), expected)


if __name__ == '__main__':
    unittest.main()
