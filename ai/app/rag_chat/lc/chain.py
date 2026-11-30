"""The v2 chat as an LCEL chain (RAG_ORCHESTRATOR=lcel).

plan → RunnableBranch(skip | retrieve) → context → generate → validate → repair once.
Each step calls the same function as the legacy path in personalized_generation, looked up
at call time, so the two orchestrators cannot drift apart. The 120 s budget and
cancellation still come from run_inference/checkpoint, which LCEL does not know about.
"""
import httpx
from langchain_core.output_parsers import StrOutputParser
from langchain_core.runnables import RunnableBranch, RunnableLambda, RunnablePassthrough

from .. import personalized_generation as pg
from ..errors import ChatFailure
from .callbacks import StageTimingHandler
from .chat_model import GatewayChatModel
from .prompts import PROMPT, prompt_values
from .retriever import ThresholdDocRetriever, hits_of

RETRIEVER = ThresholdDocRetriever()
MODEL = GatewayChatModel(max_tokens=850)
_COMPLETE = {"stop", "end_turn"}


def _plan(x):
    skip, query = pg._retrieval_plan(x["request"])
    return dict(skip=skip, query=query)


async def _retrieve(x, config):
    # Same thread pool, deadline and cancellation as the legacy run_inference(retrieve_evidence, query).
    documents = await pg.run_inference(RETRIEVER.invoke, x["query"], config)
    return hits_of(documents)


async def _call_gateway(values, config):
    """Same error mapping and completion check as personalized_generation._generate."""
    try:
        message = await (PROMPT | MODEL).ainvoke(values, config)
    except httpx.TimeoutException:
        raise ChatFailure("CHAT_TIMEOUT") from None
    except (httpx.HTTPError, RuntimeError, ValueError, KeyError, TypeError, IndexError, AttributeError):
        raise ChatFailure("GENERATION_FAILED") from None
    calls = message.response_metadata.get("calls", [])
    if len(calls) != 1 or calls[0].get("stop_reason") not in _COMPLETE:
        raise ChatFailure("GENERATION_FAILED")
    return StrOutputParser().invoke(message)


GENERATE = RunnableLambda(_call_gateway).with_config(run_name="generate")
REPAIR = RunnableLambda(_call_gateway).with_config(run_name="repair")
VALIDATE = RunnableLambda(lambda x: pg._checked(x["raw"], x["request"], x["summary"], x["hits"],
                                                attempt=x["attempt"])).with_config(run_name="validate")


async def _validate_or_repair(x, config):
    try:
        return await VALIDATE.ainvoke(dict(x, attempt=1), config)
    except pg.Mismatch as mismatch:
        repair = pg._repair_context(x["context"], x["raw"], mismatch)
        raw = await REPAIR.ainvoke(prompt_values(pg.REPAIR_SYSTEM, repair), config)
        try:
            return await VALIDATE.ainvoke(dict(x, raw=raw, attempt=2), config)
        except pg.Mismatch:
            raise ChatFailure("ANSWER_VALIDATION_FAILED") from None


EVIDENCE = RunnableBranch(
    (lambda x: x["skip"], RunnableLambda(lambda x: []).with_config(run_name="skip_retrieval")),
    RunnableLambda(_retrieve).with_config(run_name="retrieve"),
)

CHAIN = (
    RunnablePassthrough.assign(plan=RunnableLambda(_plan).with_config(run_name="plan"))
    | RunnablePassthrough.assign(hits=(lambda x: x["plan"]) | EVIDENCE)
    | RunnablePassthrough.assign(context=RunnableLambda(
        lambda x: pg._context(x["request"], x["summary"], x["hits"])).with_config(run_name="context"))
    | RunnablePassthrough.assign(raw=(lambda x: prompt_values(pg.SYSTEM, x["context"])) | GENERATE)
    | RunnableLambda(_validate_or_repair)
).with_config(run_name="personal_chat_v2")


async def run_personal_chain(request, summary, *, handler=None):
    handler = handler or StageTimingHandler()
    try:
        return await CHAIN.ainvoke(dict(request=request, summary=summary), config=dict(callbacks=[handler]))
    finally:
        handler.log()
