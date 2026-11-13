import asyncio
from concurrent.futures import ThreadPoolExecutor
from threading import Event
from uuid import uuid4

import pytest

from app.rag_chat import inference, personalized_routing
from app.routers.chat import ChatStream


def test_route_stalled_json_body_never_restarts_response(monkeypatch):
    monkeypatch.setattr(personalized_routing, "classify_route", lambda *a, **kw: {
        "diet": False, "workout": False, "period": "today", "clarify": False,
    })

    async def request():
        scope = dict(type="http", headers=[
            (b"content-type", b"application/json"),
            (b"x-request-id", str(uuid4()).encode()),
            (b"x-request-timeout-ms", b"300"),
        ])
        incoming = asyncio.Queue()
        incoming.put_nowait(dict(type="http.request", body=b'{"question":"test"}'))
        messages = []

        async def send(message):
            messages.append(message)
            if message["type"] == "http.response.body":
                await asyncio.Event().wait()

        await ChatStream("route")(scope, incoming.get, send)
        assert [message["type"] for message in messages] == ["http.response.start", "http.response.body"]
        assert messages[0]["status"] == 200

    asyncio.run(request())


@pytest.mark.parametrize("expire", [False, True])
def test_slot_is_held_until_native_call_returns_and_queue_skips_cancelled_work(monkeypatch, expire):
    started, release, after_checkpoint = Event(), Event(), Event()
    skipped, next_request = Event(), Event()

    def encode():
        started.set()
        assert release.wait(5)
        inference.checkpoint()
        after_checkpoint.set()

    async def exercise():
        with inference.inference_budget(0.3 if expire else 10):
            running = asyncio.create_task(inference.run_inference(encode))
        try:
            assert await asyncio.to_thread(started.wait, 2)
            if expire:
                await asyncio.sleep(0.32)
            else:
                running.cancel()
                with pytest.raises(asyncio.CancelledError):
                    await running
            queued = asyncio.create_task(inference.run_inference(skipped.set))
            await asyncio.sleep(0)
            queued.cancel()
            with pytest.raises(asyncio.CancelledError):
                await queued
            waiting = asyncio.create_task(inference.run_inference(next_request.set))
            await asyncio.sleep(0.03)
            assert not next_request.is_set()
        finally:
            release.set()
        if expire:
            with pytest.raises(TimeoutError):
                await running
        await asyncio.wait_for(waiting, 2)
        assert not after_checkpoint.is_set() and not skipped.is_set()
        assert next_request.is_set()

    with ThreadPoolExecutor(max_workers=1) as pool:
        monkeypatch.setattr(inference, "_pool", pool)
        asyncio.run(exercise())
