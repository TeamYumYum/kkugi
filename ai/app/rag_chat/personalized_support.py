"""Reject explicit polarity reversals of a cited Korean proposition.

This is a conservative contradiction check, not a semantic support classifier:
different wording, missing claims, populations and record fields need other checks.
"""
import re


_END = re.compile(r"(?<!\d)[.!?。]+|[.!?。]+(?!\d)|[\n;]+")
# Ordered from negative to positive so a negative suffix cannot be read as an
# affirmative ending. Keep the rest of the clause intact, including conditions.
_FORMS = (
    (r"(.+)하지\s*않(?:는다|아요|습니다|다)", "하", False),
    (r"(.+)되지\s*않(?:는다|아요|습니다|다)", "되", False),
    (r"(.+)필요(?:가)?\s*없(?:다|어요|습니다)", "필요하", False),
    (r"(.+)수\s*없(?:다|어요|습니다)", "수", False),
    (r"(.+?)(?:이|가|은|는)\s*(?:아니다|아니에요|아니어요|아닙니다)", "", False),
    (r"(.+)(?:한다|해요|합니다|하다)", "하", True),
    (r"(.+)(?:된다|돼요|됩니다|되다)", "되", True),
    (r"(.+)수\s*있(?:다|어요|습니다)", "수", True),
    (r"(.+?)(?:이다|이에요|예요|입니다)", "", True),
)
_FORMS = tuple((re.compile(pattern), suffix, polarity)
               for pattern, suffix, polarity in _FORMS)


def _propositions(text):
    for sentence in _END.split(text):
        sentence = sentence.strip()
        if not sentence:
            continue
        for pattern, suffix, polarity in _FORMS:
            match = pattern.fullmatch(sentence)
            if match:
                key = re.sub(r"\s+", "", match[1] + suffix)
                # A lone predicate is too short to establish a shared subject.
                if len(key) >= 6:
                    yield key, polarity
                break


def validate_support(text, citations):
    """Raise ValueError only for a directly matching opposite-polarity clause."""
    supported = {}
    for citation in citations:
        for key, polarity in _propositions(citation["quote"]):
            supported.setdefault(key, set()).add(polarity)
    for key, polarity in _propositions(text):
        source_polarities = supported.get(key, set())
        if source_polarities and polarity not in source_polarities:
            raise ValueError("answer contradicts cited proposition")
