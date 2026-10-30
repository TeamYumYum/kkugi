"""Evaluate recorded histories only; never performs a request or retry."""
from fractions import Fraction
from .numbers import number
from .records import RequestResult, Event


def evaluate(request):
    events = request.events
    observations = []
    terminals = {}
    selected = None
    elapsed = Fraction()
    previous = Fraction()

    def result(status, reason=None):
        payload = selected.payload if selected is not None and status == 'success' else None
        return RequestResult(status, payload, elapsed, events, tuple(observations), reason)

    if not isinstance(events,tuple):
        return result('output_error','events_type')
    for event in events:
        if not isinstance(event, Event):
            return result('output_error', 'event_type')
        if type(event.attempt) is not int or event.attempt not in (1,2):
            return result('output_error','event_attempt')
        try:
            time = number(event.time)
        except ValueError:
            return result('output_error', 'event_time')
        if event.attempt in terminals and event == terminals[event.attempt]:
            continue
        if type(event.attempt) is not int or event.attempt not in (1, 2) or time < 0 or time < previous:
            return result('output_error', 'event_order_or_attempt')
        previous = time
        elapsed = min(Fraction(10), time)
        if event.attempt == 2 and (1 not in terminals or terminals[1].status != 'transport_failure'):
            return result('output_error', 'retry_not_allowed')
        if event.status == 'late':
            if event.attempt not in terminals:
                return result('output_error', 'late_without_closed_attempt')
            observations.append(event)
            continue
        if event.status == 'partial':
            observations.append(event)
            continue
        if event.status not in ('success','transport_failure','error','timeout'):
            return result('output_error', 'event_status')
        if event.attempt in terminals:
            if event == terminals[event.attempt]:
                continue
            return result('output_error', 'conflicting_terminal')
        terminals[event.attempt] = event
        if event.status != 'success' or time > 10:
            observations.append(event)
        if event.status == 'success' and time <= 10 and selected is None:
            selected = event
    if selected is not None:
        elapsed = number(selected.time)
        return result('success')
    if not events or previous >= 10 or any(e.status == 'timeout' for e in terminals.values()):
        elapsed = Fraction(10)
        return result('timeout', 'no_valid_completion')
    return result('failure', 'no_valid_completion')
