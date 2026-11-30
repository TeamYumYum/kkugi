"""retrieve_evidence as a LangChain retriever, with its exact semantics.

cosine similarity >= DOCUMENT_THRESHOLD (0.857), best chunk per document, distinct source
URL and excerpt, at most 3, stable score order. LangChain's similarity_score_threshold
search cannot express the per-document and de-duplication rules, so the rules stay in
retrieve_evidence and this class only converts the result.
"""
from langchain_core.documents import Document
from langchain_core.retrievers import BaseRetriever


HIT = "hit"


class ThresholdDocRetriever(BaseRetriever):
    def _get_relevant_documents(self, query, *, run_manager):
        # Look the function up where the legacy path does, at call time, so both paths share it.
        from .. import personalized_generation
        return [Document(page_content=hit["text"], id=hit.get("id"),
                         metadata={HIT: hit, "doc_id": hit.get("doc_id"), "source_url": hit.get("source_url")})
                for hit in personalized_generation.retrieve_evidence(query)]


def hits_of(documents):
    """The original hit dictionaries, in retriever order, for the existing validators."""
    return [document.metadata[HIT] for document in documents]
