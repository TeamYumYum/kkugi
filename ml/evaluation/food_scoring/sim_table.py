"""Approved W03 sim table: verify supplied bytes, then attach directed pairs.

The caller reads the committed file and supplies its bytes and expected SHA256.
This module opens no files. Pairs run from an evaluation-only truth ID to a
dictionary candidate. They are never reversed or chained (`candidates.success`).
"""
from dataclasses import dataclass, replace
import hashlib
import json

from .records import Definition

PREFIX = 'local-name:v1:'
BASES = ('포괄명', '비슷한 다른 음식')
TOP_KEYS = {'version', 'canonical_id_version', 'eval_only_ids', 'pairs'}


class SimTableError(ValueError):
    pass


@dataclass(frozen=True)
class SimTable:
    version: str
    canonical_id_version: str
    sha256: str
    eval_only_ids: tuple[str, ...]
    pairs: tuple[tuple[str, str], ...]


def parse(data, expected_sha256):
    if not isinstance(data, bytes):
        raise SimTableError('sim_table_bytes')
    sha = hashlib.sha256(data).hexdigest()
    if sha != expected_sha256:
        raise SimTableError('sim_table_sha')
    try:
        doc = json.loads(data.decode('utf-8'))
    except (UnicodeDecodeError, ValueError):
        raise SimTableError('sim_table_json') from None
    if not isinstance(doc, dict) or set(doc) != TOP_KEYS:
        raise SimTableError('sim_table_keys')
    if not all(_text(doc[k]) for k in ('version', 'canonical_id_version')):
        raise SimTableError('sim_table_versions')
    ids = []
    if not isinstance(doc['eval_only_ids'], list) or not doc['eval_only_ids']:
        raise SimTableError('eval_only_ids')
    for item in doc['eval_only_ids']:
        if (not isinstance(item, dict) or set(item) != {'id', 'name'} or not _text(item['name'])
                or item['id'] != PREFIX + item['name'] or item['id'] in ids):
            raise SimTableError('eval_only_ids')
        ids.append(item['id'])
    pairs = []
    if not isinstance(doc['pairs'], list):
        raise SimTableError('pairs')
    for item in doc['pairs']:
        if not isinstance(item, dict) or set(item) != {'truth', 'candidate', 'basis'} or item['basis'] not in BASES:
            raise SimTableError('pairs')
        pair = (item['truth'], item['candidate'])
        # Models never emit evaluation-only IDs, so a candidate must be a model ID.
        if pair[0] not in ids or not _text(pair[1]) or pair[1].startswith(PREFIX) or pair in pairs:
            raise SimTableError('pairs')
        pairs.append(pair)
    return SimTable(doc['version'], doc['canonical_id_version'], sha, tuple(ids), tuple(pairs))


def apply(definition, table, *, canonical_id_version):
    """Return a definition whose substitutions are exactly the table's pairs."""
    if not isinstance(definition, Definition) or not isinstance(table, SimTable):
        raise SimTableError('sim_table_types')
    if table.canonical_id_version != canonical_id_version:
        raise SimTableError('canonical_id_version')
    if definition.substitutions:
        raise SimTableError('substitutions_already_set')
    if set(table.eval_only_ids) & set(definition.existing + definition.new):
        raise SimTableError('eval_only_id_supported')
    if any(candidate not in definition.dictionary for _, candidate in table.pairs):
        raise SimTableError('sim_candidate_outside_dictionary')
    added = tuple(x for x in table.eval_only_ids if x not in definition.dictionary)
    return replace(definition, dictionary=definition.dictionary + added, substitutions=table.pairs,
                   versions=definition.versions + (f'sim-table:{table.version}:{table.sha256}',))


def _text(value):
    return type(value) is str and bool(value.strip())
