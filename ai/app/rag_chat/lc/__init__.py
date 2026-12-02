"""LangChain (langchain-core only) adapters for the v2 chat (S15P31E101-822).

Every adapter delegates to the existing function so both orchestrators share one
implementation of retrieval, prompting, generation and validation. Only the wiring
differs. Nothing here imports langchain, langchain-community, or a vector database.
"""
