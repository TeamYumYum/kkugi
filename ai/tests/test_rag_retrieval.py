from pathlib import Path

import pytest

from app.rag_chat.errors import ChatFailure
from app.rag_chat.retrieval import get_index

def test_search_is_read_only_and_returns_authentic_source_versions():
    get_index.cache_clear()
    directory=Path(__file__).resolve().parents[1]/'app/rag_chat'
    before={name:(directory/name).read_bytes() for name in ['corpus.json','manifest.json','instructions.txt']}
    index=get_index();hits=index.retrieve('한 용기가 항상 한 제공량인가요?')
    assert hits and len(hits)<=5
    assert all(index.originals[e.id].text==e.text and index.originals[e.id].version==e.version for e in hits)
    assert before=={name:(directory/name).read_bytes() for name in before}

def test_modified_policy_source_fails_closed(monkeypatch):
    get_index.cache_clear();read=Path.read_text
    monkeypatch.setattr(Path,'read_text',lambda p,*a,**k:'tampered' if p.name=='proof.py' else read(p,*a,**k))
    try:
        with pytest.raises(ChatFailure) as error:get_index()
        assert error.value.code=='RAG_NOT_READY'
    finally:get_index.cache_clear()
