"""Refresh only official problem identifiers; statements/solutions are authored locally."""
import json
from pathlib import Path
import urllib.request

query = '''query { studyPlanV2Detail(planSlug: "top-100-liked") {
 name planSubGroups { name questions { titleSlug questionFrontendId translatedTitle difficulty } }
} }'''
request = urllib.request.Request('https://leetcode.cn/graphql/',
    data=json.dumps({'query': query}).encode(),
    headers={'Content-Type': 'application/json', 'User-Agent': 'Mozilla/5.0'})
data = json.load(urllib.request.urlopen(request, timeout=30))
if data.get('errors'):
    raise SystemExit(data['errors'])
plan = data['data']['studyPlanV2Detail']
questions = [dict(q, category=g['name']) for g in plan['planSubGroups'] for q in g['questions']]
assert len(questions) == 100 and len({q['questionFrontendId'] for q in questions}) == 100
target = Path(__file__).resolve().parents[2] / 'app/src/main/resources/algorithms'
target.mkdir(exist_ok=True)
(target / 'hot100-manifest.json').write_text(json.dumps({
    'source': 'https://leetcode.cn/studyplan/top-100-liked/',
    'snapshotDate': '2026-12-14', 'questions': questions}, ensure_ascii=False, indent=2), encoding='utf-8')
print('Saved 100 official identifiers')
