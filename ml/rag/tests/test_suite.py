import json
import tempfile
import unittest
from pathlib import Path

from ml.rag.audit_v2 import audit
from ml.rag.core import text_hash
from ml.rag.run import run


class FrozenSuite(unittest.TestCase):
    def fixture(self, root, bad_range=False, bad_source=False):
        source = {'id': 'S01', 'text': 'official source', 'sha256': text_hash('official source')}
        doc = dict(id='D01', text='supported claim', version='fixture', source_url='https://example.org',
                   source_id='S01', source_hash=source['sha256'], source_start=0, source_end=15)
        target = dict(doc_id='D01', document_hash=text_hash(doc['text']), source_id='S01',
                      source_hash=doc['source_hash'], start=0, end=100 if bad_range else 5,
                      source_refs=[dict(source_id='S01', source_hash='wrong' if bad_source else source['sha256'],
                                        start=0, end=5)])
        for condition in 'ABC':
            (root / f'{condition}-corpus.json').write_text(json.dumps({'documents': [doc]}), encoding='utf-8')
            (root / f'{condition}-queries.json').write_text(json.dumps([dict(id='q', evidence=[
                dict(span_id='g', alternatives=[[target]])])]), encoding='utf-8')
        (root / 'source-manifest.json').write_text(json.dumps({'S01': source}), encoding='utf-8')
        manifest = dict(version='fixture', scorer_version='grounding-v2', files={
            p.name: text_hash(p.read_text(encoding='utf-8')) for p in root.glob('*.json')})
        (root / 'suite-manifest.json').write_text(json.dumps(manifest), encoding='utf-8')

    def test_suite_tampering_fails_before_inference(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            self.fixture(root)
            self.assertEqual(audit(root)['C']['answerable'], 1)
            (root / 'C-queries.json').write_text('[]', encoding='utf-8')
            with self.assertRaisesRegex(ValueError, 'checksum'):
                audit(root)

    def test_gold_and_origin_bounds_are_checked_even_with_updated_manifest(self):
        for option in ('bad_range', 'bad_source'):
            with self.subTest(option=option), tempfile.TemporaryDirectory() as folder:
                root = Path(folder)
                self.fixture(root, **{option: True})
                with self.assertRaises(ValueError):
                    audit(root)

    def test_existing_result_is_preserved_before_reading_corpus(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            (root / 'results').mkdir()
            target = root / 'results/keyword-1.json'
            target.write_text('previous result', encoding='utf-8')
            with self.assertRaises(FileExistsError):
                run(root, 'keyword', 1)
            self.assertEqual(target.read_text(encoding='utf-8'), 'previous result')


if __name__ == '__main__':
    unittest.main()
