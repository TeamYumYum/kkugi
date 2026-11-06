import hashlib
import json
import tempfile
import unittest
from pathlib import Path

import numpy as np

from ml.rag.core import chunk
from ml.rag.index_store import save_index
from ml.rag.run_chunk import read_build_metadata


class CacheMetadata(unittest.TestCase):
    def test_build_metadata_tampering_cannot_keep_same_identity(self):
        with tempfile.TemporaryDirectory() as directory:
            folder=Path(directory)
            path=folder/'build.json'
            path.write_text(json.dumps(dict(max_tokens=100,document_embedding_seconds=4)),encoding='utf-8')
            manifest=dict(build_file_sha256=hashlib.sha256(path.read_bytes()).hexdigest())
            self.assertEqual(read_build_metadata(folder,manifest)['max_tokens'],100)
            path.write_text(json.dumps(dict(max_tokens=2,document_embedding_seconds=0)),encoding='utf-8')
            with self.assertRaisesRegex(ValueError,'checksum'):
                read_build_metadata(folder,manifest)

    def test_overlap_index_manifest_uses_actual_chunk_configuration(self):
        doc=dict(id='d',text='x'*200,version='fixture',source_url='https://example.org',
                 source_id='s',source_hash='h',source_start=0,source_end=200)
        chunks=chunk([doc],180,45)
        with tempfile.TemporaryDirectory() as directory:
            manifest=save_index(directory,chunks,np.ones((len(chunks),1),dtype=np.float32),
                dict(model='fixture',dimension=1),'dataset',dict(chunk_size=180,overlap=45))
            self.assertEqual((manifest['chunk_size'],manifest['overlap']),(180,45))

    def test_sentence_overlap_manifest_distinguishes_target_from_actual_overlap(self):
        with tempfile.TemporaryDirectory() as directory:
            manifest=save_index(directory,[],np.empty((0,1),dtype=np.float32),
                dict(model='fixture',dimension=1),'dataset',
                dict(chunk_policy='sentence-overlap',chunk_size=180,overlap=None,overlap_target=45))
            self.assertIsNone(manifest['overlap'])
            self.assertEqual(manifest['context']['overlap_target'],45)


if __name__=='__main__':
    unittest.main()
