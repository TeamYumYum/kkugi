"""LangChain adapters delegate to the existing functions (S15P31E101-822)."""
import asyncio
import json
from collections import namedtuple

import numpy as np
import pytest
from langchain_core.messages import HumanMessage, SystemMessage

from app.rag_chat import personalized_generation as pg
from app.rag_chat.direct.embedding import EmbeddingIndex
from app.rag_chat.lc.chat_model import GatewayChatModel
from app.rag_chat.lc.embeddings import PASSAGE_PREFIX, QUERY_PREFIX, E5OnnxEmbeddings, encode_with_prefix
from app.rag_chat.lc.prompts import PROMPT, prompt_values
from app.rag_chat.lc.retriever import ThresholdDocRetriever, hits_of


class FakeTokenizer:
    def __init__(self):
        self.seen = []

    def encode(self, text, add_special_tokens=True):
        self.seen.append(text)
        body = [ord(c) % 997 + 3 for c in text]
        return namedtuple("Encoding", "ids")([1, *body, 2] if add_special_tokens else body)


class FakeSession:
    def run(self, names, feeds):
        ids = feeds["input_ids"][0]
        vector = np.zeros(384)
        for i, token in enumerate(ids):
            vector[(int(token) * 7 + i) % 384] += 1 + (i % 3)
        return [np.asarray([vector])]


class FakeIndex:
    encode = EmbeddingIndex.encode  # the real service encoder over fake tokenizer and session

    def __init__(self):
        self.tokenizer, self.session = FakeTokenizer(), FakeSession()


@pytest.mark.parametrize("text", ["단백질은 하루에 얼마나?", "  공백 뒤  ", "가" * 1300])
def test_query_prefix_mirror_equals_service_encoder(text):
    index = FakeIndex()
    assert np.array_equal(encode_with_prefix(index, text, QUERY_PREFIX), index.encode(text))


def test_embeddings_wrapper_prefixes():
    index = FakeIndex()
    embeddings = E5OnnxEmbeddings(index)
    assert embeddings.embed_query("질문") == index.encode("질문").tolist()
    index.tokenizer.seen.clear()
    vectors = embeddings.embed_documents(["문장 하나", "문장 둘"])
    assert len(vectors) == 2 and all(len(v) == 384 for v in vectors)
    assert index.tokenizer.seen == [PASSAGE_PREFIX + "문장 하나", PASSAGE_PREFIX + "문장 둘"]
    assert abs(np.linalg.norm(vectors[0]) - 1) < 1e-9


def test_retriever_returns_retrieve_evidence_hits_in_order(monkeypatch):
    hits = [dict(id="c2", doc_id="d2", text="둘", source_url="https://e/2"),
            dict(id="c1", doc_id="d1", text="하나", source_url="https://e/1")]
    seen = []
    monkeypatch.setattr(pg, "retrieve_evidence", lambda q: seen.append(q) or [dict(h) for h in hits])
    documents = ThresholdDocRetriever().invoke("질문")
    assert seen == ["질문"]
    assert hits_of(documents) == hits
    assert [d.page_content for d in documents] == ["둘", "하나"]


def test_prompt_renders_exact_legacy_messages():
    context = dict(question="{중괄호} 질문", sources=[dict(id="c1", text="{\"a\":1}")])
    messages = PROMPT.format_messages(**prompt_values(pg.SYSTEM, context))
    assert messages == [SystemMessage(pg.SYSTEM), HumanMessage(json.dumps(context, ensure_ascii=False))]
    assert "{\"status\":\"answered\"" in messages[0].content  # SYSTEM's JSON braces are not template variables


def _gateway(monkeypatch, calls, stop_reason="stop"):
    async def call_claude(prompt, *, system, max_tokens, on_metadata):
        calls.append(dict(prompt=prompt, system=system, max_tokens=max_tokens))
        on_metadata(pg.claude_service.CallMetadata("grok", False, 11, 7, stop_reason))
        return "응답"
    monkeypatch.setattr(pg.claude_service, "call_claude", call_claude)


def test_gateway_model_forwards_one_call(monkeypatch):
    calls = []
    _gateway(monkeypatch, calls)
    message = asyncio.run(GatewayChatModel(max_tokens=850).ainvoke([SystemMessage("시스템"), HumanMessage("질문")]))
    assert calls == [dict(prompt="질문", system="시스템", max_tokens=850)]
    assert message.content == "응답"
    assert message.usage_metadata["input_tokens"] == 11 and message.usage_metadata["output_tokens"] == 7
    assert message.response_metadata["calls"][0]["stop_reason"] == "stop"


@pytest.mark.parametrize("messages", [[HumanMessage("a"), HumanMessage("b")],
                                      [SystemMessage("a"), SystemMessage("b"), HumanMessage("c")], []])
def test_gateway_model_rejects_other_shapes(monkeypatch, messages):
    calls = []
    _gateway(monkeypatch, calls)
    with pytest.raises(ValueError):
        asyncio.run(GatewayChatModel().ainvoke(messages))
    assert calls == []


def test_gateway_model_never_sends_stop(monkeypatch):
    calls = []
    _gateway(monkeypatch, calls)
    with pytest.raises(ValueError):
        asyncio.run(GatewayChatModel().ainvoke([HumanMessage("a")], stop=["\n"]))
    assert calls == []
