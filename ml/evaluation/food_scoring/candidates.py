"""Raw ranked candidates: validate before canonicalization; never refill."""
from dataclasses import dataclass


@dataclass(frozen=True)
class Names:
    state: str
    ids: tuple[str, ...] = ()


def normalize(raw, definition):
    if not isinstance(raw, (tuple, list)) or len(raw) > 5 or any(type(x) is not str for x in raw):
        return Names('error')
    if not raw or tuple(raw) == ('unknown',):
        return Names('abstention')
    aliases = dict(definition.aliases)
    result = []
    for value in raw:
        value = aliases.get(value, value)
        if value not in definition.dictionary:
            return Names('error')
        if value not in result:
            result.append(value)
    return Names('valid', tuple(result))


def success(truth, names, definition):
    if names.state != 'valid':
        return 0, 0
    exact = int(truth in names.ids)
    similar = int(bool(exact or any((truth, x) in definition.substitutions for x in names.ids)))
    return exact, similar
