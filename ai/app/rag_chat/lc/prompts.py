"""The v2 prompts as ChatPromptTemplates. The system text is passed as a value, not as
template source, so the JSON braces inside SYSTEM are never parsed as variables and the
rendered messages equal the legacy call byte for byte (tested)."""
import json

from langchain_core.prompts import ChatPromptTemplate

PROMPT = ChatPromptTemplate.from_messages([("system", "{system}"), ("human", "{prompt}")])


def prompt_values(system, context):
    return dict(system=system, prompt=json.dumps(context, ensure_ascii=False))
