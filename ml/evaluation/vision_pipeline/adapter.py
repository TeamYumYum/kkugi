"""Explicit CPU crop inference and exact-only development scoring.

No synthetic flag is changed and the synthetic evaluation engine is never called.
Callers own labels, independence review, IO, deadlines and experiment manifests.
"""
from dataclasses import dataclass
from fractions import Fraction
import hashlib
from pathlib import Path

import numpy as np

from ml.evaluation.classifier_runtime import Classifier
from ml.evaluation.food_scoring.records import Definition, RequestResult, Slot
from ml.evaluation.food_scoring.scoring import score
from ml.evaluation.food_scoring.validation import validate_photo
from ml.evaluation.food_scoring.numbers import box as validate_box


def sha256(path):
    digest = hashlib.sha256()
    with Path(path).open('rb') as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b''):
            digest.update(chunk)
    return digest.hexdigest()


def open_cpu(folder):
    return Classifier(Path(folder), providers=['CPUExecutionProvider'])


def classify_regions(classifier, upright_rgb, boxes):
    """Return raw boxes and full-class Top5 codes; never use truth names.

    Caller must EXIF-transpose first. Reject residual orientation metadata to
    prevent Classifier's own transpose from moving the coordinate frame again.
    """
    if upright_rgb.mode != 'RGB' or upright_rgb.getexif().get(274, 1) != 1:
        raise ValueError('upright_rgb_required')
    codes = [c.code for c in classifier.classes]
    if not codes or len(set(codes)) != len(codes) or any(type(c) is not str or not c for c in codes):
        raise ValueError('unique_class_codes_required')
    slots = []
    for raw in boxes:
        coords = validate_box(raw, *upright_rgb.size)
        # Crop a single region per call to bound batch memory. Preserve the
        # original fractional box for scoring; only runtime crops are rounded.
        crop = tuple(int(round(x)) for x in coords)
        probabilities = np.asarray(classifier.predict_proba([upright_rgb], [crop]))
        if (probabilities.shape != (1, len(codes)) or not np.isfinite(probabilities).all()
                or (probabilities < 0).any() or not np.isclose(probabilities.sum(), 1)):
            raise ValueError('invalid_classifier_probabilities')
        indices = sorted(range(len(codes)), key=lambda i: (-float(probabilities[0, i]), i))[:5]
        slots.append(Slot(tuple(raw), tuple(codes[i] for i in indices)))
    return tuple(slots)


def bind_owl_cache(record, *, image_sha256, expected_image_sha256,
                   actual_size, detection_sha256, expected_detection_sha256,
                   provenance_reviewed):
    """Bind one existing OWL record to independently recorded image identity.

    Hash equality alone cannot establish the historical detector revision or
    independence. Explicit caller review remains required, and is not inferred.
    """
    hashes = (image_sha256, expected_image_sha256, detection_sha256, expected_detection_sha256)
    if any(type(h) is not str or len(h) != 64 or any(c not in '0123456789abcdef' for c in h) for h in hashes):
        raise ValueError('sha256_required')
    if (provenance_reviewed is not True or image_sha256 != expected_image_sha256
            or detection_sha256 != expected_detection_sha256):
        raise ValueError('unbound_detection_cache')
    if list(actual_size) != record['size']:
        raise ValueError('detection_coordinate_size_mismatch')
    boxes = tuple(tuple(item['box']) for item in record['dets'])
    for raw in boxes:
        validate_box(raw, *actual_size)
    return boxes


@dataclass(frozen=True)
class PhotoDiagnostic:
    id: str
    foods: int
    exact_successes: int
    tp: int
    fp: int
    fn: int
    box_errors: tuple
    name_errors: tuple


@dataclass(frozen=True)
class Diagnostic:
    foods: int
    exact_successes: int
    tp: int
    fp: int
    fn: int
    photos: tuple
    scope: str = 'development-exact-only; no independence, sim, CI or quality decision'


def exact_diagnostic(photos, predictions, dictionary):
    """Score verified development truth without entering synthetic engine.

    Missing prediction IDs are failures. Unknown prediction IDs are rejected;
    invalid slots remain present and are counted by the existing scorer.
    """
    photos = tuple(photos)
    ids = tuple(p.id for p in photos)
    if len(set(ids)) != len(ids) or set(predictions) - set(ids):
        raise ValueError('photo_prediction_identity')
    if (not isinstance(dictionary, tuple) or not dictionary or len(set(dictionary)) != len(dictionary)
            or any(type(x) is not str or not x or x == 'unknown' for x in dictionary)):
        raise ValueError('dictionary_codes_required')
    # Definition is a low-level lookup container only, explicitly non-synthetic
    # and unapproved. It cannot pass the W02 engine validation.
    definition = Definition(dictionary, (), (), approved=False, synthetic=False)
    results = []
    for photo in photos:
        errors = validate_photo(photo, definition)
        if errors:
            raise ValueError(','.join(errors))
        payload = predictions.get(photo.id)
        response = RequestResult('success' if payload is not None else 'failure',
                                 payload, Fraction(0), ())
        results.append(score(photo, response, definition))
    return Diagnostic(sum(len(r.foods) for r in results),
                      sum(f.exact for r in results for f in r.foods),
                      sum(r.tp for r in results), sum(r.fp for r in results),
                      sum(r.fn for r in results),
                      tuple(PhotoDiagnostic(r.photo_id, len(r.foods), sum(f.exact for f in r.foods),
                                            r.tp, r.fp, r.fn, r.box_errors, r.name_errors) for r in results))
