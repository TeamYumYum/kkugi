"""E5 ONNX as a LangChain Embeddings: the same encoder, prefixes and long-input batching."""
import numpy as np
from langchain_core.embeddings import Embeddings

from ..direct.embedding import get_embedding_index

QUERY_PREFIX = "query: "
PASSAGE_PREFIX = "passage: "


def encode_with_prefix(index, text, prefix):
    """Mirror of EmbeddingIndex.encode with a selectable E5 prefix.

    With QUERY_PREFIX the result equals index.encode(text) bit for bit (tested), so the
    passage variant follows the same tokenizer, 512-token split and mean-pool rules.
    """
    ids = index.tokenizer.encode((prefix + text).rstrip()).ids
    if len(ids) > 512:
        marker = index.tokenizer.encode(prefix.rstrip(), add_special_tokens=False).ids
        width = 510 - len(marker)
        content = ids[1:-1]
        batches = [[ids[0], *marker, *content[i:i + width], ids[-1]] for i in range(0, len(content), width)]
    else:
        batches = [ids]
    vectors = []
    for batch in batches:
        tokens = np.asarray([batch], dtype=np.int64)
        vectors.append(index.session.run(["embedding"], {"input_ids": tokens,
                                                         "attention_mask": np.ones_like(tokens)})[0][0])
    vector = np.mean(vectors, axis=0)
    norm = np.linalg.norm(vector)
    if not np.isfinite(vector).all() or not norm > 0:
        raise ValueError("embedding values")
    return vector / norm


class E5OnnxEmbeddings(Embeddings):
    """Queries use the service encoder itself; documents use the E5 passage prefix.

    The serving index (vectors.npy) is still built offline by ml/rag/export_service_embedding.py.
    """

    def __init__(self, index=None):
        self._index = index

    @property
    def index(self):
        return self._index if self._index is not None else get_embedding_index()

    def embed_query(self, text):
        return self.index.encode(text).tolist()

    def embed_documents(self, texts):
        index = self.index
        return [encode_with_prefix(index, text, PASSAGE_PREFIX).tolist() for text in texts]
