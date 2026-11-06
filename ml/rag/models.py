"""Pinned local transformer encoders, with explicit model-specific pooling."""
import hashlib
import json
from pathlib import Path

import numpy as np
import torch
from transformers import AutoModel, AutoTokenizer

from ml.rag.core import digest
from ml.rag.index_store import save_index

SPECS = {
    'e5': dict(model='intfloat/multilingual-e5-small', revision='614241f622f53c4eeff9890bdc4f31cfecc418b3',
               dimension=384, limit=512, pooling='mean', query_prefix='query: ', passage_prefix='passage: '),
    'bge': dict(model='BAAI/bge-m3', revision='5617a9f61b028005a4858fdac845db406aefb181',
                dimension=1024, limit=8192, pooling='cls', query_prefix='', passage_prefix=''),
    'kure': dict(model='nlpai-lab/KURE-v1', revision='8b418a58414668e75532ed045c22d9ca018ae2b2',
                 dimension=1024, limit=8192, pooling='cls', query_prefix='', passage_prefix=''),
}


class Encoder:
    def __init__(self, alias, folder):
        self.spec = SPECS[alias].copy()
        folder = Path(folder)
        provenance = json.loads((folder / 'provenance.json').read_text(encoding='utf-8'))
        if (provenance['model'], provenance['revision']) != (self.spec['model'], self.spec['revision']):
            raise ValueError('model revision mismatch')
        for item in provenance['files']:
            with (folder / item['file']).open('rb') as file:
                if hashlib.file_digest(file, 'sha256').hexdigest() != item['sha256']:
                    raise ValueError('model file checksum mismatch')
        self.spec['weights_provenance_hash'] = digest(provenance)
        torch.set_num_threads(8)
        torch.set_num_interop_threads(1)
        torch.manual_seed(0)
        self.tokenizer = AutoTokenizer.from_pretrained(folder, local_files_only=True, trust_remote_code=False)
        self.model = AutoModel.from_pretrained(folder, local_files_only=True, trust_remote_code=False,
                                               use_safetensors=alias != 'bge', weights_only=True,
                                               dtype=torch.float32).eval()

    def encode(self, texts, query=False):
        result, lengths = [], []
        prefix = self.spec['query_prefix' if query else 'passage_prefix']
        with torch.inference_mode():
            for text in texts:
                inputs = self.tokenizer(prefix + text, return_tensors='pt', truncation=False)
                length = inputs['input_ids'].shape[1]
                if length > self.spec['limit']:
                    raise ValueError(f'input exceeds model limit: {length}')
                states = self.model(**inputs).last_hidden_state
                if self.spec['pooling'] == 'mean':
                    mask = inputs['attention_mask'][..., None]
                    vector = (states * mask).sum(1) / mask.sum(1)
                else:
                    vector = states[:, 0]
                result.append(torch.nn.functional.normalize(vector, dim=1)[0].cpu().numpy())
                lengths.append(length)
        return np.asarray(result, dtype=np.float32), lengths


