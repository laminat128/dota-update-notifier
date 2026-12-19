#!/usr/bin/env python3
"""Build a private offline preview's assets from Valve's public Dota 2 catalog."""
import concurrent.futures as cf
import json
import pathlib
import re
import subprocess as sp
import sys
import tempfile
import threading
import time
import urllib.request

dest = pathlib.Path(sys.argv[1])
meta = dest / 'offline_heroes'
videos = dest / 'ability_videos'
keys = re.compile('[a-z0-9_]{1,90}')
api = 'https://www.dota2.com/datafeed/'
cdn = 'https://cdn.fastly.steamstatic.com/apps/dota2/videos/dota_react/abilities'
languages = ('english', 'russian', 'ukrainian')
expected = {tuple(p) for p in json.loads(pathlib.Path(sys.argv[2]).read_bytes())} if len(sys.argv) > 2 else None
encoders = threading.BoundedSemaphore(5)

def capture(url):
    for attempt in range(3):
        try:
            with urllib.request.urlopen(url, timeout=12) as res:
                return json.load(res)
        except Exception:
            if attempt == 2: raise
            time.sleep(0.5 * (2**attempt))

def write_json(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix('.tmp')
    tmp.write_text(json.dumps(obj, ensure_ascii=False, separators=(',',':')), encoding='utf-8')
    tmp.replace(path)

def heroes(body):
    return body['result']['data']['heroes']

def roster(lang):
    data = capture(api+f'herolist?language={lang}')
    assert len(heroes(data)) > 100
    write_json(meta/lang/'roster.json', data)
    return data

def fetch(task):
    lang, id = task
    out = meta/lang/f'{id}.json'
    if out.exists():
        return json.loads(out.read_bytes()) if lang == 'english' else None
    data = next(h for h in heroes(capture(api+f'herodata?hero_id={id}&language={lang}')) if h['id'] == id)
    # Record the full hero response to safely support current and future stat presentation.
    write_json(out, data)
    return data if lang == 'english' else None

def media(pair):
    hero, ability = pair
    folder = videos/hero
    folder.mkdir(parents=True,exist_ok=True)
    target = folder/(ability+'.mp4')
    if target.exists(): return 'EXISTING', pair, target.stat().st_size
    with tempfile.TemporaryDirectory(prefix='dota_clip_') as temp:
        raw = pathlib.Path(temp)/'source'
        codes = []
        for ext in ('mp4','webm'):
            url = f'{cdn}/{hero}/{ability}.{ext}'
            result = sp.run(['curl','-sS','--connect-timeout','7','--max-time','55','--max-filesize','100000000','--retry','2','--retry-delay','1','-w','%{http_code}','-o',str(raw),url],capture_output=True,text=True)
            codes.append(str(result.returncode)+':'+result.stdout)
            if result.returncode==0 and result.stdout.endswith('200'): break
        else:
            return ('MISSING' if all(c.endswith(('404','410')) for c in codes) else 'ERROR '+','.join(codes)), pair, 0
        portable=pathlib.Path(temp)/'clip.mp4'
        with encoders:
            p=sp.run(['nice','-n','10','ffmpeg','-nostdin','-v','error','-y','-threads','1','-i',str(raw),'-map','0:v:0','-map','0:a:0?','-filter_threads','1','-vf',r'fps=20,scale=min(512\,iw):-2','-threads','1','-c:v','libx264','-preset','veryfast','-crf','27','-maxrate','550k','-bufsize','850k','-pix_fmt','yuv420p','-c:a','aac','-b:a','36k','-ac','1','-movflags','+faststart',str(portable)],capture_output=True,text=True)
        if p.returncode!=0: return f'ERROR {p.stderr}',pair,0
        size=portable.stat().st_size
        assert size>4096
        stage=target.with_suffix('.tmp')
        stage.write_bytes(portable.read_bytes())
        stage.replace(target)
        return 'OK',pair,size

def main():
    directory = {l:roster(l) for l in languages}
    ids = sorted(h['id'] for h in heroes(directory['english']))
    print('ROSTER',len(ids),flush=True)
    results = []
    with cf.ThreadPoolExecutor(12) as download, cf.ThreadPoolExecutor(6) as feed:
        tasks = {feed.submit(fetch,(l,i)):(l,i) for l in languages for i in ids}
        media_tasks = {}
        for task in cf.as_completed(tasks):
            lang,id=tasks[task]
            try: hero=task.result()
            except Exception as e:
                print('METADATA_ERROR',lang,id,repr(e),flush=True)
                continue
            if hero is None: continue
            slug=hero['name'].removeprefix('npc_dota_hero_')
            for ab in hero['abilities']:
                ability=ab['name']
                pair=(slug,ability)
                if not all(keys.fullmatch(s) for s in pair) or pair in media_tasks: continue
                if expected is not None and pair not in expected: continue
                media_tasks[pair]=download.submit(media,pair)
        print('MEDIA_TRIES',len(media_tasks),flush=True)
        for f in cf.as_completed(media_tasks.values()):
            status,(hero,ability),size=f.result()
            print(status,hero,ability,size,flush=True)
            results.append((hero,ability,status,size))
    manifest={'heroes':len(ids),'abilities':len(results),'packaged':sum(r[3]>0 for r in results),'missing':sum(r[2]=='MISSING' for r in results),'errors':sum(r[2].startswith('ERROR') for r in results),'clips':sorted(results)}
    dest.joinpath('offline_ability_manifest.json').write_text(json.dumps(manifest,separators=(',',':')),encoding='utf-8')
    print('TOTAL', {k:v for k,v in manifest.items() if k!='clips'}, flush=True)
    if expected is not None:
        packaged = {(h,a) for h,a,_,size in results if size > 0}
        if packaged != expected:
            raise SystemExit(f'Expected clips not packaged: {sorted(expected - packaged)}')
        for lang in languages:
            ids_for_language = {int(p.stem) for p in (meta/lang).glob('[0-9]*.json')}
            if ids_for_language != set(ids):
                raise SystemExit(f'Missing {lang} hero snapshots: {sorted(set(ids) - ids_for_language)}')

if __name__=='__main__':main()
