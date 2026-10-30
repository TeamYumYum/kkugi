"""Fail closed on definition/ground-truth errors; never edit model slots."""
from .numbers import box, number
from .records import Definition, Run, Photo, Truth, Request


def unique_strings(values):
    return (isinstance(values, tuple) and bool(values) and all(type(x) is str and x for x in values)
            and len(set(values)) == len(values))


def validate_definition(d):
    errors = []
    if not isinstance(d, Definition):
        return ("definition_type",)
    if d.synthetic is not True or d.approved is not True:
        errors.append("unapproved_or_non_synthetic_definition")
    if not all(unique_strings(x) for x in (d.dictionary, d.existing, d.new, d.versions)):
        return tuple(errors + ["definition_ids"])
    ids = set(d.dictionary)
    if (not d.existing or not d.new or set(d.existing) & set(d.new)
            or not set(d.existing + d.new) <= ids or "unknown" in ids):
        errors.append("support_partition")
    try:
        aliases = dict(d.aliases)
        if (len(aliases) != len(d.aliases) or any(type(k) is not str or not k or k in ids
                or v not in ids for k, v in d.aliases)):
            errors.append("alias_definition")
        if (len(set(d.substitutions)) != len(d.substitutions)
                or any(a not in ids or b not in ids for a, b in d.substitutions)):
            errors.append("substitution_definition")
    except (TypeError, ValueError):
        errors.append("definition_relations")
    return tuple(errors)


def validate_photo(p, d):
    errors = []
    if not isinstance(p, Photo):
        return ("photo_type",)
    if not all(type(x) is str and x for x in (p.id, p.cluster)):
        errors.append("photo_cluster_id")
    if p.upright is not True or p.complete is not True or p.boundaries_reviewed is not True:
        errors.append("incomplete_or_unreviewed_truth")
    try:
        if number(p.width) <= 0 or number(p.height) <= 0:
            errors.append("dimensions")
    except ValueError:
        errors.append("dimensions")
    seen, objects = set(), set()
    if not isinstance(p.objects, tuple):
        return tuple(errors + ["objects_type"])
    for t in p.objects:
        if not isinstance(t, Truth):
            errors.append("truth_type")
            continue
        if (type(t.id) is not str or not t.id or t.id in seen
                or type(t.object_id) is not str or not t.object_id or t.object_id in objects):
            errors.append("duplicate_or_missing_truth_id")
        if type(t.id) is str: seen.add(t.id)
        if type(t.object_id) is str: objects.add(t.object_id)
        if any(type(x) is not bool for x in (t.drink, t.sauce, t.uncertain)):
            errors.append("truth_flags")
        try:
            box(t.box, p.width, p.height)
        except ValueError:
            errors.append("truth_box")
        if t.name is not None and (type(t.name) is not str or t.name not in d.dictionary):
            errors.append("truth_dictionary")
        if not t.excluded and t.name is None:
            errors.append("missing_truth_name")
        if t.name is None and not t.uncertain and not t.ignored:
            errors.append("missing_uncertainty_flag")
    return tuple(errors)


def validate_run(run, d):
    errors = list(validate_definition(d))
    if errors:
        return tuple(errors)
    if not isinstance(run, Run) or run.synthetic is not True:
        return ("non_synthetic_run",)
    if not isinstance(run.photos,tuple) or not isinstance(run.requests,tuple) or not isinstance(run.manifest,tuple):
        return ('run_container_types',)
    if not all(type(x) is str and x for x in (run.model_hash, run.preprocess_hash)) or not unique_strings(run.shared):
        errors.append("unfrozen_versions")
    photo_ids = []
    for p in run.photos:
        errors.extend(validate_photo(p, d))
        if isinstance(p,Photo) and type(p.id) is str: photo_ids.append(p.id)
    if len(set(photo_ids)) != len(photo_ids):
        errors.append("duplicate_photo")
    try:
        manifest_ids = [x[0] for x in run.manifest]
        if (any(len(x) != 3 or any(type(v) is not str or not v for v in x) for x in run.manifest)
                or len(set(manifest_ids)) != len(manifest_ids)
                or len(run.manifest) != len(run.photos)
                or sorted(x[1] for x in run.manifest) != sorted(photo_ids)):
            errors.append("invalid_manifest")
        seen = set()
        for request in run.requests:
            if not isinstance(request,Request):
                errors.append('request_type')
                continue
            if (request.id in seen
                    or (request.id, request.photo_id, request.condition) not in run.manifest):
                errors.append("request_manifest_connection")
            seen.add(request.id)
    except (TypeError, IndexError, AttributeError):
        errors.append("invalid_manifest")
    return tuple(errors)


def comparable(a, b):
    # Model/preprocess hashes may deliberately differ. Actual GT connections may not.
    return (a.shared == b.shared and a.photos == b.photos and a.manifest == b.manifest)
