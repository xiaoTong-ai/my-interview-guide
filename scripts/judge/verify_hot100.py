"""Real Docker verification of every authored reference and sample/hidden case."""
import json
from pathlib import Path
import time
import sys
import server

root=Path(__file__).resolve().parents[2]
data=json.loads((root/'app/src/main/resources/algorithms/hot100-v1.json').read_text(encoding='utf-8'))
harness=(root/'app/src/main/resources/algorithms/Harness.java.txt').read_text(encoding='utf-8')
imports='\n'.join('import java.util.'+name+';' for name in ['ArrayList','ArrayDeque','Arrays','Collections','Comparator','Deque','HashMap','HashSet','LinkedHashMap','List','Map','PriorityQueue','Queue','Set'])
report=[]
target=root/'data/algorithm-judge/hot100-verification.json'
previous={}
if '--retry-failed' in sys.argv and target.exists():
    previous={p['id']:p for p in json.loads(target.read_text(encoding='utf-8')) if not p['errors']}


def canonical(value):
    return json.dumps(value,ensure_ascii=False,sort_keys=True,separators=(',',':'))


def same(actual,expected,checker):
    if checker in ('GROUPS','UNORDERED'):
        if checker=='GROUPS':
            actual=[sorted(v,key=canonical) for v in actual]
            expected=[sorted(v,key=canonical) for v in expected]
        return sorted(actual,key=canonical)==sorted(expected,key=canonical)
    return actual==expected


try:
    for p in data:
        if p['id'] in previous:
            report.append(previous[p['id']])
            continue
        started=time.monotonic()
        compiled=server.compile_code(imports+'\n'+p['referenceCode']+'\n'+harness.replace('/* DRIVER */',p['driver']))
        errors=[]
        if compiled['status']!='READY':
            errors.append(compiled)
        else:
            try:
                for case in p['samples']+p['tests']:
                    r=server.run(compiled['id'],case['input'])
                    if r['status']!='OK':
                        errors.append(dict(input=case['input'],result=r))
                        continue
                    try:
                        if not same(json.loads(r['output']),json.loads(case['output']),p['checker']):
                            errors.append(dict(input=case['input'],expected=case['output'],actual=r['output']))
                    except (ValueError,TypeError) as e:
                        errors.append(dict(error=str(e),result=r))
            finally:
                server.remove(compiled['id'])
        report.append(dict(id=p['id'],cases=len(p['samples'])+len(p['tests']),errors=errors,seconds=round(time.monotonic()-started,2)))
        print(p['id'], 'PASS' if not errors else json.dumps(errors,ensure_ascii=True),flush=True)
finally:
    target.parent.mkdir(exist_ok=True,parents=True)
    target.write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
    print('Verified',len(report),'problems;',sum(not r['errors'] for r in report),'passed',flush=True)
if len(report)!=100 or any(r['errors'] for r in report):
    raise SystemExit(1)
