"""call_claude as a LangChain chat model.

ADR-0011 and ai/AGENTS.md: every LLM call goes through claude_service.call_claude. Using
ChatOpenAI or ChatXAI directly would bypass the provider switch, mock mode, cost logs and
error hiding, so this model forwards one system and one user message to that gateway.
"""
from dataclasses import asdict, is_dataclass

from langchain_core.language_models.chat_models import BaseChatModel
from langchain_core.messages import AIMessage
from langchain_core.outputs import ChatGeneration, ChatResult

from app.services import claude_service
from ..request_metrics import note_llm as _note_llm


class GatewayChatModel(BaseChatModel):
    max_tokens: int = 850

    @property
    def _llm_type(self):
        return "kkugi-call-claude"

    @staticmethod
    def _split(messages):
        system = [m.content for m in messages if m.type == "system"]
        human = [m.content for m in messages if m.type == "human"]
        if len(system) > 1 or len(human) != 1 or len(system) + len(human) != len(messages):
            raise ValueError("gateway accepts one optional system and one user message")
        return (system[0] if system else None), human[0]

    def _generate(self, messages, stop=None, run_manager=None, **kwargs):
        raise NotImplementedError("use ainvoke; the gateway is asynchronous")

    async def _agenerate(self, messages, stop=None, run_manager=None, **kwargs):
        if stop:
            raise ValueError("stop sequences are not sent (Grok reasoning models reject them)")
        system, prompt = self._split(messages)
        metadata = []
        try:
            raw = await claude_service.call_claude(prompt, system=system, max_tokens=self.max_tokens,
                                                   on_metadata=metadata.append)
        finally:
            # The same per-request tokens and model as the legacy _generate (S15P31E101-823).
            _note_llm(metadata)
        info = dict(calls=[_as_dict(item) for item in metadata])
        usage = {}
        tokens = [getattr(metadata[0], name, None) for name in ("input_tokens", "output_tokens")] if len(metadata) == 1 else []
        if tokens and None not in tokens:
            usage = dict(input_tokens=tokens[0], output_tokens=tokens[1], total_tokens=tokens[0] + tokens[1])
        message = AIMessage(content=raw, usage_metadata=usage or None, response_metadata=info)
        return ChatResult(generations=[ChatGeneration(message=message, generation_info=info)],
                          llm_output=dict(token_usage=usage))


def _as_dict(item):
    """Gateway metadata is a dataclass; tests may hand in any object with the same attributes."""
    if is_dataclass(item):
        return asdict(item)
    if hasattr(item, "_asdict"):
        return dict(item._asdict())
    return dict(vars(item))
