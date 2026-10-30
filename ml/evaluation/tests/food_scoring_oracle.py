"""Independent tiny exhaustive matching and object-copy oracle; tests only."""
from fractions import Fraction as F
from itertools import product
from ml.evaluation.food_scoring.records import Definition, Truth, Photo, Slot, Event, Request, Run


def definition(**kw):
    values = dict(dictionary=('A','B','C','D','E','O'),existing=('A',),new=('B',),aliases=(("A'",'A'),))
    values.update(kw)
    return Definition(**values)


def truth(id='G1',name='A',box=(0,0,1,1),**kw):
    return Truth(id,id,box,name,**kw)


def photo(objects=None,id='P1',cluster='c1',**kw):
    return Photo(id,cluster,100,100,tuple(objects if objects is not None else [truth()]),**kw)


def request(p,slots=(),events=None):
    return Request('r'+p.id,p.id,events=tuple(events if events is not None else [Event(1,1,'success',tuple(slots))]))


def run(photos,requests=None,**kw):
    photos=tuple(photos)
    requests=tuple(requests if requests is not None else [request(p,[Slot(t.box,(t.name,)) for t in p.objects if not t.excluded]) for p in photos])
    values=dict(model_hash='m1',preprocess_hash='pre1',shared=('data1','truth1','cluster1','detector1','conditions1'),photos=photos,requests=requests,manifest=tuple(('r'+p.id,p.id,'synthetic-c1') for p in photos))
    values.update(kw)
    return Run(**values)


def exhaustive(ids,m,weights):
    ids=sorted(ids)
    best=None; answer=None
    for vector in product(range(m+1),repeat=len(ids)):
        used=[j for j in vector if j<m]
        if len(set(used)) != len(used): continue
        if any(j<m and (g,j) not in weights for g,j in zip(ids,vector)): continue
        total=sum((weights[g,j] for g,j in zip(ids,vector) if j<m),F())
        objective=(-len(used),-total,vector)
        if best is None or objective<best:
            best=objective; answer=tuple((g,j) for g,j in zip(ids,vector) if j<m)
    return answer


class MemoryAudit:
    """Caller retains the entire actual stream, not just a digest or replay seed."""
    def __init__(self):
        self.rows=[]; self.batches=[]; self.final=None; self.start=None

    def header(self,header):
        self.start=header
        return header

    def batch(self,batch):
        from ml.evaluation.food_scoring.records import Receipt
        self.rows.extend(batch.draws); self.batches.append(batch)
        return Receipt(batch.number,len(batch.draws),batch.draws[0],batch.draws[-1],batch.digest)

    def footer(self,footer):
        self.final=footer
        return footer


def naive_statistics(copied_objects):
    """Each tuple is (name, exact, sim, tp, fp); copies supplied explicitly."""
    classes={}; tp=fp=0
    for replica in copied_objects:
        seen=set()
        for name,exact,sim,t,f in replica:
            v=classes.setdefault(name,[0,0,0,0])
            v[0]+=1;v[1]+=exact;v[2]+=sim;seen.add(name)
            tp+=t;fp+=f
        for name in seen: classes[name][3]+=1
    return classes,tp,fp


def naive_photo_statistics(replicas,existing,new):
    """Independent object-copy oracle over hand-specified primitive photo facts.

    Does not call product scoring, counting, ratios, aggregation or CI helpers.
    """
    from collections import Counter
    counts=Counter(); classes={}
    for replica in replicas:
        counts['clusters']+=1; seen=set()
        for p in replica:
            counts['photos']+=1
            for key in ('base','tp','fp','fn','ignored','ignored_normal_overlap','unnamed_tp',
                        'name_errors','box_errors','precision_unknown','request_failure',
                        'attempt_records','attempt_failures','attempts','duplicate_event_records'):
                counts[key]+=p.get(key,0)
            exclusions=p.get('exclusions',())
            counts['excluded']+=len(exclusions); counts['photos_excluded']+=bool(exclusions)
            for flags in exclusions:
                for flag in flags: counts['excluded_'+flag]+=1
                counts['primary_'+flags[0]]+=1
            for flag in ('drink','sauce','uncertain'):
                counts['photos_excluded_'+flag]+=any(flag in x for x in exclusions)
            foods=p.get('foods',())
            counts['foods']+=len(foods)
            if foods:
                counts['name_photos']+=1
                for kind,index in (('exact',1),('sim',2)):
                    ok=all(f[index] for f in foods)
                    counts['photo_'+kind]+=ok
                    counts['strict_photo_'+kind]+=ok and p.get('fp',0)==0 and not p.get('precision_unknown',0)
            for name,exact,sim in foods:
                v=classes.setdefault(name,[0,0,0,0]);v[0]+=1;v[1]+=exact;v[2]+=sim;seen.add(name)
        for name in seen: classes[name][3]+=1
        counts['group_existing_clusters']+=bool(seen & set(existing))
        counts['group_new_clusters']+=bool(seen & set(new))
    def divide(a,b): return F(a,b) if b else None
    metrics={}; reasons=[]
    if any(name not in classes for name in existing+new): reasons.append('supported_class_missing_all_ci')
    for kind,index in (('exact',1),('sim',2)):
        for group,ids in (('existing',existing),('new',new)):
            metrics[group+'_'+kind]=(sum((F(classes[x][index],classes[x][0]) for x in ids),F())/len(ids)
                                     if all(x in classes for x in ids) else None)
        a,b=metrics['existing_'+kind],metrics['new_'+kind]
        metrics['balanced_'+kind]=(a+b)/2 if a is not None and b is not None else None
        metrics['all_'+kind]=divide(sum(v[index] for v in classes.values()),counts['foods'])
        for prefix in ('photo_','strict_photo_'):
            metrics[prefix+kind]=divide(counts[prefix+kind],counts['name_photos'])
        for name,v in classes.items(): metrics['class:'+name+':'+kind]=F(v[index],v[0])
    metrics['excluded_rate']=divide(counts['excluded'],counts['base'])
    metrics['precision']=None if counts['precision_unknown'] else divide(counts['tp'],counts['tp']+counts['fp'])
    if counts['precision_unknown']: reasons.append('precision_unknown')
    elif metrics['precision'] is None: reasons.append('precision_denominator_zero')
    return classes,counts,metrics,tuple(reasons)
