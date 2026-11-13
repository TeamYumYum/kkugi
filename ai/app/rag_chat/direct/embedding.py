"""Read-only E5 ONNX retrieval. No local text-generation model is loaded."""
from functools import lru_cache
import hashlib
import json
from pathlib import Path
from threading import Lock

import numpy as np

from app.server_config import load_settings
from ..errors import ChatFailure

MODEL = 'intfloat/multilingual-e5-small'
REVISION = '614241f622f53c4eeff9890bdc4f31cfecc418b3'
INDEX_HASH = '4320d3fd47e8489b4e2a79759961d9924036aa5386095e7f27b627b2a876ec45'
_load_lock = Lock()


def documents_from_chunks(chunks):
    """Reconstruct the pinned original so an excerpt cannot start mid-sentence."""
    grouped = {}
    for chunk in chunks:
        grouped.setdefault(chunk['doc_id'], []).append(chunk)
    documents = {}
    for doc_id, items in grouped.items():
        length = items[0]['document_length']
        if type(length) is not int or not 1 <= length <= 100000:
            raise ValueError('document length')
        text = [None] * length
        for item in items:
            if (item['document_length'] != length or item['document_hash'] != items[0]['document_hash'] or
                    not 0 <= item['start'] < item['end'] <= length):
                raise ValueError('document identity')
            for i, char in enumerate(item['text'], item['start']):
                if text[i] is not None and text[i] != char:
                    raise ValueError('overlapping chunk mismatch')
                text[i] = char
        if any(char is None for char in text):
            raise ValueError('incomplete source')
        document = ''.join(text)
        if hashlib.sha256(document.encode()).hexdigest() != items[0]['document_hash']:
            raise ValueError('document hash')
        documents[doc_id] = document
    return documents


class EmbeddingIndex:
    def __init__(self, directory):
        import onnxruntime as ort
        from tokenizers import Tokenizer

        directory = Path(directory)
        raw = (directory / 'manifest.json').read_bytes()
        manifest = json.loads(raw)
        if (manifest.get('model') != MODEL or manifest.get('revision') != REVISION or
                manifest.get('source_index_sha256') != INDEX_HASH or
                manifest.get('pooling') != 'masked-mean-l2' or manifest.get('dimension') != 384 or
                manifest.get('limit') != 512 or manifest.get('query_prefix') != 'query: ' or
                set(manifest.get('files', {})) != {'encoder.onnx', 'tokenizer.json', 'chunks.json', 'vectors.npy'}):
            raise ValueError('embedding identity')
        for name, expected in manifest['files'].items():
            with (directory / name).open('rb') as handle:
                if hashlib.file_digest(handle, 'sha256').hexdigest() != expected:
                    raise ValueError('embedding integrity')
        self.tokenizer = Tokenizer.from_file(str(directory / 'tokenizer.json'))
        self.tokenizer.no_truncation()
        self.tokenizer.no_padding()
        options = ort.SessionOptions()
        options.intra_op_num_threads = 8
        options.inter_op_num_threads = 1
        self.session = ort.InferenceSession(str(directory / 'encoder.onnx'),
                                           sess_options=options, providers=['CPUExecutionProvider'])
        self.chunks = json.loads((directory / 'chunks.json').read_bytes())
        self.vectors = np.load(directory / 'vectors.npy', allow_pickle=False)
        if (self.vectors.shape != (len(self.chunks), 384) or
                not np.isfinite(self.vectors).all() or len(self.chunks) < 5):
            raise ValueError('index shape')
        for c in self.chunks:
            if (any(not isinstance(c.get(k), str) or not c[k] for k in
                    ('id', 'doc_id', 'text', 'title', 'source_url', 'version')) or
                    not c['source_url'].startswith('https://') or
                    type(c.get('start')) is not int or type(c.get('end')) is not int or
                    not 0 <= c['start'] < c['end'] or c['end']-c['start'] != len(c['text'])):
                raise ValueError('chunk metadata')
        self.documents = documents_from_chunks(self.chunks)
        self.version = 'e5-' + hashlib.sha256(raw).hexdigest()[:24]
        self.encode('준비 확인')

    def encode(self, question):
        # AutoTokenizer's E5 backend strips trailing whitespace before encoding.
        ids = self.tokenizer.encode(('query: ' + question).rstrip()).ids
        if len(ids) > 512:
            # Preserve every token of long accepted requests, without silent truncation.
            prefix = self.tokenizer.encode('query:', add_special_tokens=False).ids
            width = 510-len(prefix)
            content = ids[1:-1]
            batches = [[ids[0], *prefix, *content[i:i+width], ids[-1]]
                       for i in range(0, len(content), width)]
        else:
            batches = [ids]
        vectors = []
        for batch in batches:
            tokens = np.asarray([batch], dtype=np.int64)
            vectors.append(self.session.run(['embedding'],
                           {'input_ids': tokens, 'attention_mask': np.ones_like(tokens)})[0][0])
        vector = np.mean(vectors, axis=0)
        norm = np.linalg.norm(vector)
        if not np.isfinite(vector).all() or not norm > 0:
            raise ValueError('embedding values')
        return vector / norm

    def retrieve(self, question):
        scores = self.vectors @ self.encode(question)
        order = sorted(range(len(self.chunks)), key=lambda i:
                       (-float(scores[i]), self.chunks[i]['doc_id'], self.chunks[i]['start']))
        return [dict(self.chunks[i], document_text=self.documents[self.chunks[i]['doc_id']]) for i in order[:5]]


@lru_cache(maxsize=2)
def _cached(directory):
    return EmbeddingIndex(directory)


def get_embedding_index():
    try:
        # lru_cache alone permits two simultaneous initializations.
        with _load_lock:
            return _cached(str(Path(load_settings().model_cache_dir) / 'rag-chat'))
    except Exception:
        raise ChatFailure('RAG_NOT_READY') from None


def warmup():
    if not load_settings().claude_mock:
        try:
            get_embedding_index()
        except ChatFailure:
            # The RAG request returns 503; unrelated AI endpoints remain available.
            pass
