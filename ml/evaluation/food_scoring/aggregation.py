"""Sparse cluster sufficient statistics, independent of geometry and requests."""
from dataclasses import dataclass, field
from collections import Counter
from fractions import Fraction
from .records import Summary
from .numbers import ratio


@dataclass
class Statistics:
    classes: dict = field(default_factory=dict)  # name -> [foods, exact, sim, cluster copies]
    counts: Counter = field(default_factory=Counter)

    def add(self, other, weight=1):
        for name, values in other.classes.items():
            target=self.classes.setdefault(name,[0,0,0,0])
            for i,v in enumerate(values): target[i]+=weight*v
        for k,v in other.counts.items(): self.counts[k]+=weight*v
        return self


def precompute(results, cluster_ids=None):
    clusters={c:Statistics() for c in (cluster_ids or ())}
    for result in results:
        s=clusters.setdefault(result.cluster,Statistics()); c=s.counts
        c['photos']+=1; c['base']+=result.base; c['excluded']+=result.excluded
        c['foods']+=len(result.foods); c['tp']+=result.tp; c['fp']+=result.fp; c['fn']+=result.fn
        c['ignored']+=len(result.ignored); c['ignored_normal_overlap']+=sum(x[2] for x in result.ignored)
        c['unnamed_tp']+=result.unnamed_tp
        c['name_errors']+=len(result.name_errors); c['box_errors']+=len(result.box_errors)
        c['precision_unknown']+=result.precision_unknown
        c['request_failure']+=result.request.status!='success' or result.precision_unknown
        raw_events=result.request.attempts
        if not isinstance(raw_events,(tuple,list)):
            c['attempt_count_unknown']+=1
            raw_events=()
        c['attempt_records']+=len(raw_events)
        unique_events=[]
        for event in raw_events:
            if event not in unique_events: unique_events.append(event)
        c['attempt_failures']+=sum(e.status in ('error','timeout','transport_failure') for e in unique_events if hasattr(e,'status'))
        c['attempts']+=len({e.attempt for e in unique_events if hasattr(e,'attempt') and type(e.attempt) is int})
        c['duplicate_event_records']+=len(raw_events)-len(unique_events)
        for _, flags, primary in result.reasons:
            for reason in flags: c['excluded_'+reason]+=1
            c['primary_'+primary]+=1
        for reason in ('drink','sauce','uncertain'):
            c['photos_excluded_'+reason]+=any(reason in flags for _,flags,_ in result.reasons)
        c['photos_excluded']+=bool(result.excluded)
        if result.foods:
            c['name_photos']+=1
            for kind in ('exact','sim'):
                all_success=all(getattr(f,kind) for f in result.foods)
                c['photo_'+kind]+=all_success
                c['strict_photo_'+kind]+=all_success and result.fp==0 and not result.precision_unknown
        for f in result.foods:
            target=s.classes.setdefault(f.name,[0,0,0,0])
            target[0]+=1; target[1]+=f.exact; target[2]+=f.sim
    for s in clusters.values():
        s.counts['clusters']=1
        for values in s.classes.values(): values[3]=1
    return clusters


def combine(clusters, indices=None):
    s=Statistics()
    for id in (clusters if indices is None else indices): s.add(clusters[id])
    return s


def summarize(s, definition):
    metrics={}; reasons=[]; c=s.counts
    missing=any(not s.classes.get(name,[0])[0] for name in definition.existing+definition.new)
    if missing: reasons.append('supported_class_missing_all_ci')
    for kind,index in (('exact',1),('sim',2)):
        for group,ids in (('existing',definition.existing),('new',definition.new)):
            values=[ratio(s.classes.get(name,[0,0,0,0])[index],s.classes.get(name,[0,0,0,0])[0]) for name in ids]
            metrics[group+'_'+kind]=None if any(x is None for x in values) else sum(values,Fraction())/len(values)
        a,b=metrics['existing_'+kind],metrics['new_'+kind]
        metrics['balanced_'+kind]=None if a is None or b is None else (a+b)/2
        metrics['all_'+kind]=ratio(sum(v[index] for v in s.classes.values()),c['foods'])
        metrics['photo_'+kind]=ratio(c['photo_'+kind],c['name_photos'])
        metrics['strict_photo_'+kind]=ratio(c['strict_photo_'+kind],c['name_photos'])
        for name,values in s.classes.items(): metrics['class:'+name+':'+kind]=ratio(values[index],values[0])
    metrics['precision']=None if c['precision_unknown'] else ratio(c['tp'],c['tp']+c['fp'])
    if c['precision_unknown']: reasons.append('precision_unknown')
    elif metrics['precision'] is None: reasons.append('precision_denominator_zero')
    metrics['excluded_rate']=ratio(c['excluded'],c['base'])
    group_clusters=[]
    for ids in (definition.existing,definition.new):
        # Set membership by group is supplied by cluster precomputation counters below.
        group_clusters.append(c['group_'+('existing' if ids==definition.existing else 'new')+'_clusters'])
    minimum_ok=all(x>=30 for x in group_clusters) and all(
        s.classes.get(name,[0,0,0,0])[0]>=10 and s.classes.get(name,[0,0,0,0])[3]>=5
        for name in definition.existing+definition.new)
    return Summary(metrics,dict(c),{k:tuple(v) for k,v in s.classes.items()},tuple(reasons),minimum_ok)


def mark_groups(clusters, definition):
    for s in clusters.values():
        s.counts['group_existing_clusters']=int(bool(set(s.classes)&set(definition.existing)))
        s.counts['group_new_clusters']=int(bool(set(s.classes)&set(definition.new)))
    return clusters
