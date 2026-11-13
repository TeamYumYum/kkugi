"""Bound local v2 inference across requests, including cancelled native calls."""
import asyncio
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager
from contextvars import ContextVar, copy_context
from threading import Event
from time import monotonic


# A running encode cannot be interrupted. Its executor thread stays occupied until
# it returns, even if the request has already timed out or disconnected.
_pool = ThreadPoolExecutor(max_workers=2, thread_name_prefix="chat-inference")
_deadline = ContextVar("chat_inference_deadline", default=None)
_cancelled = ContextVar("chat_inference_cancelled", default=None)


@contextmanager
def inference_budget(seconds):
    token = _deadline.set(monotonic() + seconds)
    try:
        yield
    finally:
        _deadline.reset(token)


def checkpoint():
    deadline = _deadline.get()
    cancelled = _cancelled.get()
    if ((deadline is not None and monotonic() >= deadline)
            or (cancelled is not None and cancelled.is_set())):
        raise TimeoutError("local inference expired")


async def run_inference(function, /, *args, **kwargs):
    cancelled = Event()
    context = copy_context()

    def invoke():
        _cancelled.set(cancelled)
        checkpoint()
        result = function(*args, **kwargs)
        checkpoint()
        return result

    checkpoint()
    future = _pool.submit(context.run, invoke)
    try:
        return await asyncio.wrap_future(future)
    finally:
        cancelled.set()
        future.cancel()  # Suppress queued work. Running work observes checkpoint().
