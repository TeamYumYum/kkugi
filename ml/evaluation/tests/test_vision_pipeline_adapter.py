from dataclasses import replace
from types import SimpleNamespace

import numpy as np
import pytest
from PIL import Image

from ml.evaluation.food_scoring.records import Photo, Truth, Slot
from ml.evaluation.vision_pipeline.adapter import exact_diagnostic, classify_regions, bind_owl_cache


def photo():
    return Photo('p', 'session', 100, 100, (Truth('t', 'o', (0, 0, 40, 40), 'a'),
                                          Truth('u', 'q', (50, 50, 90, 90), 'b')))


def test_exact_diagnostic():
    result = exact_diagnostic((photo(),), {'p': (Slot((0, 0, 40, 40), ('a',)),
                                                 Slot((40, 0, 80, 40), ('b',)))}, ('a', 'b'))
    assert (result.foods, result.exact_successes, result.tp, result.fp, result.fn) == (2, 1, 1, 1, 1)
    assert not hasattr(result, 'sim') and not hasattr(result, 'decisions')
    assert not hasattr(result.photos[0], 'sim')


def test_truth_validation():
    with pytest.raises(ValueError, match='unreviewed'):
        exact_diagnostic((replace(photo(), boundaries_reviewed=False),), {}, ('a', 'b'))
    with pytest.raises(ValueError, match='identity'):
        exact_diagnostic((photo(), photo()), {}, ('a', 'b'))


class FakeClassifier:
    classes = [SimpleNamespace(code=str(i)) for i in range(6)]

    def predict_proba(self, images, boxes):
        assert images[0].size == (100, 100)
        assert boxes == [(0, 0, 40, 40)]
        return np.array([[.1, .1, .1, .1, .1, .5]])


def test_cpu_candidates():
    slots = classify_regions(FakeClassifier(), Image.new('RGB', (100, 100)), [(0, 0, 40, 40)])
    assert slots == (Slot((0, 0, 40, 40), ('5', '0', '1', '2', '3')),)
    assert classify_regions(FakeClassifier(), Image.new('RGB', (100, 100)), []) == ()


@pytest.mark.parametrize('values', [np.zeros((0, 6)), np.array([[float('nan')]*6]), np.ones((1, 6)), np.array([[-1, 0, 0, 0, 0, 2]])])
def test_bad_classifier(values):
    fake = FakeClassifier()
    fake.predict_proba = lambda *args: values
    with pytest.raises(ValueError, match='probabilities'):
        classify_regions(fake, Image.new('RGB', (100, 100)), [(0, 0, 40, 40)])


def test_cache_binding():
    kwargs = dict(image_sha256='a'*64, expected_image_sha256='a'*64,
                  actual_size=(100, 100), detection_sha256='b'*64,
                  expected_detection_sha256='b'*64, provenance_reviewed=True)
    record = {'size': [100, 100], 'dets': [{'box': [0, 0, 40, 40]}]}
    assert bind_owl_cache(record, **kwargs) == ((0, 0, 40, 40),)
    for changes in ({'provenance_reviewed': 1}, {'expected_image_sha256': 'c'*64},
                    {'expected_detection_sha256': 'c'*64}, {'actual_size': (20, 20)}):
        with pytest.raises(ValueError):
            bind_owl_cache(record, **(kwargs | changes))


def test_missing_prediction():
    result = exact_diagnostic((photo(),), {}, ('a', 'b'))
    assert (result.foods, result.exact_successes, result.tp, result.fp, result.fn) == (2, 0, 0, 0, 2)
    result = exact_diagnostic((photo(),), {'p': (Slot((0, 0, 40, 40), ('outside',)),)}, ('a', 'b'))
    assert result.exact_successes == 0 and result.photos[0].name_errors == (0,)


def test_generator_truth_keeps_denominator():
    result = exact_diagnostic((p for p in (photo(),)), {}, ('a', 'b'))
    assert (result.foods, result.fn) == (2, 2)
