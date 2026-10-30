"""Deterministic shared cluster bootstrap with mandatory acknowledged full audit."""
from fractions import Fraction
from hashlib import sha256
import platform
from .records import Draw, AuditHeader, AuditBatch, Receipt, AuditFooter, BootstrapResult
from .aggregation import Statistics, summarize, combine

REPEATS = 10000
PREFIX = 'vision-w02-bootstrap-v1|20261028|'


def _hash(counter):
    return int.from_bytes(sha256((PREFIX+str(counter)).encode('utf-8')).digest(),'big')


def draws(clusters):
    """Infinite accepted draw stream; counter includes rejection attempts."""
    n=len(clusters)
    if not n:
        raise ValueError('empty clusters')
    threshold=2**256-(2**256 % n)
    counter=0
    repeat=order=0
    while True:
        value=_hash(counter); used_counter=counter; counter+=1
        if value>=threshold:
            continue
        index=value % n
        yield Draw(repeat,order,clusters[index],index,used_counter)
        order+=1
        if order==n:
            repeat+=1; order=0


def _encoded(draw):
    # Python repr is unambiguous for arbitrary Unicode IDs; version recorded in header.
    return (repr((draw.repeat,draw.order,draw.cluster_id,draw.cluster_index,draw.counter))+'\n').encode('utf-8')


def batch_receipt(batch):
    return Receipt(batch.number,len(batch.draws),batch.draws[0] if batch.draws else None,
                   batch.draws[-1] if batch.draws else None,batch.digest)


def quantile(values, probability):
    if not values or not 0<=probability<=1:
        raise ValueError('quantile arguments')
    values=sorted(values)
    h=(len(values)-1)*probability
    lower=h.numerator//h.denominator
    upper=min(lower+1,len(values)-1)
    return values[lower]+(values[upper]-values[lower])*(h-lower)


def bootstrap(cluster_models, definition, sink, models=(), versions=(), batch_size=256):
    """sink.header -> equal header; sink.batch -> Receipt; sink.footer -> equal footer.

    The sink must preserve every row, in order, before acknowledging. Digest-only
    collectors violate this internal contract. No filesystem sink is supplied.
    """
    generated=used=acknowledged=0; last=None; stream_digest=sha256()
    model_count=len(cluster_models)
    reasons=[set() for _ in cluster_models]
    empty_intervals=tuple({} for _ in cluster_models)
    footer=None
    try:
        if not cluster_models or sink is None or type(batch_size) is not int or batch_size<1:
            raise ValueError('audit_sink_or_configuration')
        clusters=tuple(sorted(cluster_models[0]))
        if not clusters or any(tuple(sorted(x))!=clusters for x in cluster_models):
            raise ValueError('different_or_empty_clusters')
        header=AuditHeader(clusters,tuple(versions)+(platform.python_version(),'exact-rational-v1'),tuple(models))
        if sink.header(header)!=header:
            raise ValueError('header_not_acknowledged')
        originals=[summarize(combine(x),definition) for x in cluster_models]
        values=[{key:[] for key in s.metrics} for s in originals]
        for r,s in zip(reasons,originals): r.update(s.reasons)
        accumulators=[Statistics() for _ in cluster_models]
        source=draws(clusters)
        expected=REPEATS*len(clusters)
        number=0
        while generated<expected:
            batch_draws=tuple(next(source) for _ in range(min(batch_size,expected-generated)))
            generated+=len(batch_draws)
            data=b''.join(_encoded(d) for d in batch_draws)
            batch=AuditBatch(number,batch_draws,sha256(data).hexdigest())
            # Same immutable actual-use batch feeds statistics and the external recorder.
            for d in batch.draws:
                for accumulator,model in zip(accumulators,cluster_models):
                    accumulator.add(model[d.cluster_id])
                used+=1; last=d
                if d.order==len(clusters)-1:
                    for k,accumulator in enumerate(accumulators):
                        summary=summarize(accumulator,definition)
                        reasons[k].update(summary.reasons)
                        for key in values[k]: values[k][key].append(summary.metrics.get(key))
                    accumulators=[Statistics() for _ in cluster_models]
            stream_digest.update(data)
            receipt=sink.batch(batch)
            if not isinstance(receipt,Receipt) or receipt!=batch_receipt(batch):
                raise ValueError('batch_receipt_mismatch')
            acknowledged+=len(batch.draws); number+=1
        if not (generated==used==acknowledged==expected):
            raise ValueError('incomplete_counts')
        counter=last.counter+1
        footer=AuditFooter(generated,used,acknowledged,last,counter,generated,counter-generated,stream_digest.hexdigest())
        if sink.footer(footer)!=footer:
            raise ValueError('footer_not_acknowledged')
        intervals=[]
        for k,metric_values in enumerate(values):
            out={}
            all_held='supported_class_missing_all_ci' in reasons[k]
            for key,items in metric_values.items():
                precision_held=key=='precision' and bool({'precision_unknown','precision_denominator_zero'} & reasons[k])
                if all_held or precision_held or any(x is None for x in items):
                    out[key]=None
                else:
                    out[key]=(quantile(items,Fraction(25,1000)),quantile(items,Fraction(975,1000)))
            intervals.append(out)
        return BootstrapResult(True,tuple(intervals),tuple(tuple(sorted(r)) for r in reasons),generated,used,acknowledged,footer=footer)
    except (Exception,KeyboardInterrupt) as error:
        return BootstrapResult(False,empty_intervals,tuple(tuple(sorted(r)) for r in reasons),generated,used,acknowledged,
                               type(error).__name__+':'+str(error),footer)
