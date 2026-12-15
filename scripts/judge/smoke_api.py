"""Exercise the actual backend + Redis + PostgreSQL + judge with a temporary user."""
import http.cookiejar
import json
from pathlib import Path
import secrets
import subprocess
import time
import urllib.request
import uuid

root=Path(__file__).resolve().parents[2]
opener=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
csrf=''
user_id=None
username='judge_verify_'+uuid.uuid4().hex[:12]
password=secrets.token_urlsafe(24)
report=[]


def call(path,body=None,method=None):
    request=urllib.request.Request('http://127.0.0.1:8080/api/'+path,
        data=None if body is None else json.dumps(body).encode(),method=method,
        headers={'Content-Type':'application/json','X-CSRF-Token':csrf})
    data=json.load(opener.open(request,timeout=30))
    if data['code']!=200:
        raise AssertionError(data['message'])
    return data['data']


try:
    user_id=call('auth/register',dict(username=username,password=password))['id']
    session=call('auth/login',dict(username=username,password=password))
    csrf=session['csrfToken']
    capabilities=call('algorithms/capabilities')
    assert capabilities['ready'],capabilities
    assert call('algorithms?scope=HOT100')['total']==100
    assert call('algorithms')['total']>=103
    assert call('algorithms?scope=HOT100&category='+urllib.parse.quote('哈希'))['total']==3
    catalog={p['id']:p for p in json.loads((root/'app/src/main/resources/algorithms/hot100-v1.json').read_text(encoding='utf-8'))}
    scenarios=[('lc-1',None,'ACCEPTED'),('lc-283',None,'ACCEPTED'),('lc-138',None,'ACCEPTED'),
        ('lc-108',None,'ACCEPTED'),('lc-146',None,'ACCEPTED'),
        ('lc-5','class Solution {public String longestPalindrome(String s){return "";}}','WRONG_ANSWER')]
    for key,code,expected in scenarios:
        result=call('algorithms/'+key+'/submissions',dict(requestId=uuid.uuid4().hex,
            code=code or catalog[key]['referenceCode'],mode='SUBMIT',input=None))
        deadline=time.monotonic()+90
        while result['status'] in ('QUEUED','COMPILING','RUNNING') and time.monotonic()<deadline:
            time.sleep(1)
            result=call('algorithms/submissions/'+result['id'])
        assert result['status']==expected,(key,result['status'],result.get('diagnostic'))
        assert result['output'] is None
        report.append(dict(id=key,status=result['status'],passed=result['passed'],total=result['total']))
        print(key,result['status'],flush=True)
    progress=call('algorithms/catalog-progress')
    assert progress['solved']==5,progress
    print('Live API smoke passed; Hot100=100; solved=5',flush=True)
finally:
    # Only fixtures owned by the fresh UUID from this invocation are removed.
    if user_id:
        try:
            for key in ['lc-1','lc-283','lc-138','lc-108','lc-146','lc-5']:
                call('algorithms/'+key+'/submissions',method='DELETE')
            call('auth/logout',{})
        finally:
            assert len(user_id)==36 and all(c in '0123456789abcdef-' for c in user_id)
            sql=f"BEGIN; DELETE FROM algorithm_progress WHERE owner_id='{user_id}'; DELETE FROM algorithm_submissions WHERE owner_id='{user_id}'; DELETE FROM app_users WHERE id='{user_id}' AND username='{username}'; COMMIT;"
            values={}
            for line in (root/'.env').read_text(encoding='utf-8').splitlines():
                if line.startswith(('POSTGRES_USER=','POSTGRES_DB=')):
                    key,value=line.split('=',1);values[key]=value.strip().strip('\"\'')
            result=subprocess.run(['docker','exec','interview-postgres','psql','-U',values.get('POSTGRES_USER','postgres'),'-d',values.get('POSTGRES_DB','interview_guide'),'-v','ON_ERROR_STOP=1','-c',sql],capture_output=True,text=True)
            if result.returncode:
                raise AssertionError('Temporary smoke-test fixture cleanup failed')
    (root/'data/algorithm-judge/api-smoke.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
