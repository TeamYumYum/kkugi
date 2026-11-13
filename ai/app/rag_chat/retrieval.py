"""Read-only BM25 / Korean bigrams. Only the reviewed production documents are loaded."""
from collections import Counter
from functools import lru_cache
import json
import math
from pathlib import Path
import re

from app.services.rag_evidence import evidence_from_chunk
from .cited_guidance import CitedGuidanceCatalog
from .errors import ChatFailure
from .request import instructions
from .snapshot import SCOPE_REPLY


def terms(text):
    words = re.findall(r'[\w]+', text.casefold())
    return words + [w[i:i+2] for w in words if re.search('[가-힣]', w) for i in range(len(w)-1)]


class Index:
    def __init__(self, artifact):
        self.catalog = CitedGuidanceCatalog(artifact)  # Verifies corpus and chunk digests.
        self.docs = {d['id']:d for d in artifact['corpus']['documents']}
        self.chunks = artifact['chunks']
        self.weights = [Counter(terms(c['text'])) for c in self.chunks]
        self.lengths = [sum(w.values()) for w in self.weights]
        self.average = sum(self.lengths) / len(self.lengths)
        self.df = Counter(t for w in self.weights for t in w)
        self.originals = {c['id']:evidence_from_chunk(c,self.docs[c['doc_id']],0) for c in self.chunks}

    def retrieve(self, question):
        query = sorted(set(terms(question)))
        n = len(self.chunks)
        def score(i):
            w = self.weights[i]
            norm = 1.5 * (.25 + .75 * self.lengths[i] / self.average)
            return sum(math.log1p((n-self.df[t]+.5)/(self.df[t]+.5))*w[t]*2.5/(w[t]+norm)
                       for t in query if t in w)
        scores = [score(i) for i in range(n)]
        order = sorted(range(n), key=lambda i:(-scores[i],self.chunks[i]['doc_id'],self.chunks[i]['start']))
        return tuple(evidence_from_chunk(self.chunks[i],self.docs[self.chunks[i]['doc_id']],scores[i]) for i in order[:5])

    def route(self, question, evidence):
        return self.catalog.route(question, evidence, scope_reply=SCOPE_REPLY)


@lru_cache(maxsize=1)
def get_index():
    try:
        import hashlib
        directory = Path(__file__).parent
        manifest = json.loads((directory / 'manifest.json').read_bytes())
        required = ('__init__.py', 'broth_guidance.py', 'candidate.py', 'cited_guidance.py', 'corpus.json', 'errors.py', 'fact_catalog.py', 'inputs.py', 'instructions.txt', 'label_guidance.py', 'pipeline.py', 'proof.py', 'provider.py', 'quantity_and_fats.py', 'request.py', 'retrieval.py', 'scope.py', 'snapshot.py', '../services/claude_service.py', '../services/openai_service.py', '../services/rag_evidence.py', '../services/rag_output.py')
        required += ('../server_config.py', 'direct/__init__.py', 'direct/embedding.py',
                     'direct/engine.py', 'direct/verification.py', 'direct/observation_checks.py',
                     'direct/counter_checks.py', 'direct/interval_checks.py')
        if set(manifest) != set(required):
            raise ValueError('incomplete manifest')
        for path, expected in manifest.items():
            if path == 'instructions.txt':
                instructions.cache_clear()
                source = instructions().encode()
            else:
                source = (directory / path).read_text(encoding='utf8').encode()
            if hashlib.sha256(source).hexdigest() != expected:
                raise ValueError('pipeline integrity')
        index = Index(json.loads((directory / 'corpus.json').read_bytes()))
        index.version = 's5-' + hashlib.sha256(json.dumps(manifest,sort_keys=True).encode()).hexdigest()[:24]
        return index
    except (OSError, ValueError, KeyError, TypeError) as exc:
        raise ChatFailure('RAG_NOT_READY') from exc
