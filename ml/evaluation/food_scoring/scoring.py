"""Score each synthetic photo once, retaining every truth and raw slot."""
from .records import Slot, FoodResult, PhotoResult
from .numbers import box
from .matching import match, ignore_remaining
from .candidates import normalize, success


def score(photo, response, definition):
    normal = {t.id: box(t.box,photo.width,photo.height) for t in photo.objects if not t.ignored}
    ignores = {t.id: box(t.box,photo.width,photo.height) for t in photo.objects if t.ignored}
    unknown_output = response.status == 'output_error'
    payload = response.payload if response.status == 'success' else ()
    if not isinstance(payload,(tuple,list)):
        payload=(); unknown_output=True
    predictions, names = {}, {}
    bad_boxes, bad_names = [], []
    for j, slot in enumerate(payload):
        if not isinstance(slot,Slot):
            bad_boxes.append(j)
            continue
        try:
            predictions[j]=box(slot.box,photo.width,photo.height)
        except ValueError:
            bad_boxes.append(j)
        names[j]=normalize(slot.candidates,definition)
        if names[j].state=='error':
            bad_names.append(j)
    matches=match(normal,predictions,len(payload))
    ignored=ignore_remaining(matches,normal,ignores,predictions)
    assigned=dict(matches)
    foods=[]; reasons=[]; unnamed_tp=0
    for truth in photo.objects:
        flags=tuple(reason for reason,flag in (('drink',truth.drink),('sauce',truth.sauce),('uncertain',truth.uncertain)) if flag)
        if flags:
            reasons.append((truth.id,flags,flags[0]))
        j=assigned.get(truth.id)
        if truth.excluded:
            if truth.uncertain and not truth.ignored and j is not None:
                unnamed_tp+=1
            continue
        exact,sim=success(truth.name,names[j],definition) if j is not None else (0,0)
        foods.append(FoodResult(truth.id,truth.name,exact,sim,j))
    tp=len(matches)
    return PhotoResult(photo.id,photo.cluster,tuple(foods),tp,
        len(payload)-tp-len(ignored),len(normal)-tp,ignored,matches,
        len(photo.objects),len(reasons),tuple(reasons),unnamed_tp,
        tuple(bad_names),tuple(bad_boxes),response,unknown_output)
