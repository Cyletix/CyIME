# data.py WORKER WORKERS ROUND CHARS OUT.json NOVA_TSV
# Build one worker's share of public Chinese text for continued pretraining of the sentence reranker.
# Sources: sources.json (Hugging Face parquet). Never used: the sources of the Nova evaluation (see README) and any
# document sharing an 8-character run with a Nova sentence or its context. Each (round, worker) reads other files.
import csv, json, os, random, re, sys, time, urllib.request, hashlib
import pyarrow.parquet as pq
worker, workers, rnd, chars, out, nova = int(sys.argv[1]), int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4]), sys.argv[5], sys.argv[6]
HERE = os.path.dirname(os.path.abspath(__file__))
HAN = re.compile(r'[\u4e00-\u9fff]+')
t2s = lambda s: s
try:
    import opencc
    for name in ('t2s', 't2s.json'):
        try: t2s = opencc.OpenCC(name).convert; break
        except Exception: pass
except Exception:
    print('opencc unavailable: traditional text kept as is', flush=True)
W = 8
grams = set()
for r in csv.DictReader(open(nova, encoding='utf-8'), delimiter='\t'):
    for t in (r.get('sentence', ''), r.get('context', '')):
        for h in HAN.findall(t or ''):
            for i in range(len(h) - W + 1): grams.add(h[i:i + W])
print('nova 8-grams', len(grams), flush=True)
def get(url, tries=3):
    for k in range(tries):
        try:
            req = urllib.request.Request(url, headers={'User-Agent': 'rerank-pretrain'})
            with urllib.request.urlopen(req, timeout=120) as f: return f.read()
        except Exception as e:
            print('  get failed', url[:120], e, flush=True); time.sleep(3 * (k + 1))
    return None
def tree_files(src):
    # Datasets without the parquet conversion (loading scripts): read the data files of the repository itself.
    out = []
    for prefix in src['tree']:
        j = get(f"https://huggingface.co/api/datasets/{src['repo']}/tree/main/{prefix}?recursive=true&expand=false")
        if not j: continue
        for e in json.loads(j):
            p = e.get('path', '')
            if e.get('type') == 'file' and p.endswith(('.jsonl', '.jsonl.gz', '.json.gz', '.parquet', '.json')):
                out.append(f"https://huggingface.co/datasets/{src['repo']}/resolve/main/{p}")
    print('  tree files', len(out), flush=True)
    return sorted(out)
def files_of(src):
    if src.get('tree'): return tree_files(src)
    base = f"https://huggingface.co/api/datasets/{src['repo']}/parquet"
    j = get(base + (f"/{src['config']}/{src['split']}" if src.get('config') else ''))
    if not j: return []
    j = json.loads(j)
    if isinstance(j, dict):
        urls = []
        for cfg, splits in j.items():
            if src.get('config') and cfg != src['config']: continue
            for sp, lst in splits.items():
                if sp == src['split']: urls += lst
        return sorted(urls)
    return sorted(j)
def strings(v):
    if isinstance(v, str): yield v
    elif isinstance(v, list):
        for x in v: yield from strings(x)
    elif isinstance(v, dict):
        for x in v.values(): yield from strings(x)
def json_docs(url):
    # Read JSON lines as they download (some files are several GB): one document a line.
    import gzip, io
    req = urllib.request.Request(url, headers={'User-Agent': 'rerank-pretrain'})
    f = urllib.request.urlopen(req, timeout=120)
    stream = gzip.GzipFile(fileobj=f) if url.split('?')[0].endswith('.gz') else f
    for raw in io.TextIOWrapper(stream, encoding='utf-8', errors='replace'):
        raw = raw.strip()
        if not raw or raw[0] not in '{[': continue
        try: it = json.loads(raw)
        except Exception: continue
        t = '\n'.join(x for x in strings(it) if HAN.search(x[:2000]))
        if t: yield t
def texts(table):
    cols = table.column_names
    for row in table.to_pylist():
        parts = []
        for c in cols:
            v = row[c]
            if isinstance(v, str): parts.append(v)
            elif isinstance(v, list):
                for x in v:
                    if isinstance(x, str): parts.append(x)
                    elif isinstance(x, dict): parts += [y for y in x.values() if isinstance(y, str)]
        t = '\n'.join(p for p in parts if len(HAN.findall(p[:2000])) > 0)
        if t: yield t
def clean_ok(doc):
    for h in HAN.findall(doc):
        for i in range(len(h) - W + 1):
            if h[i:i + W] in grams: return False
    return True
seqs, val, stats = [], [], {}
for src in json.load(open(os.path.join(HERE, 'sources.json'))):
    budget = int(chars * src['share']); got = 0; dropped = 0; t0 = time.time()
    urls = files_of(src)
    if not urls: print('SOURCE', src['name'], 'unavailable', flush=True); stats[src['name']] = 0; continue
    # Enough files: each worker its own files. Fewer files than workers: all read them, each keeps its own documents.
    by_doc = len(urls) < workers
    mine = urls if by_doc else urls[worker::workers]
    start = (rnd - 1) % len(mine)
    order = mine[start:] + mine[:start]
    for u in order:
        if got >= budget or time.time() - t0 > 300: break
        if '.parquet' in u.split('?')[0] or '/parquet/' in u:
            b = get(u)
            if not b: continue
            path = f'/tmp/pp-{worker}.parquet'; open(path, 'wb').write(b)
            try: pf = pq.ParquetFile(path)
            except Exception as e: print('  bad parquet', e); continue
            groups = (texts(pf.read_row_group(rg)) for rg in range(pf.num_row_groups))
        else:
            groups = [json_docs(u)]
        def guarded(g):
            try:
                yield from g
            except Exception as e:
                print('  read stopped', u[-80:], e, flush=True)
        for g in groups:
            if got >= budget: break
            for doc in guarded(g):
                if got >= budget: break
                if by_doc and int(hashlib.md5(doc[:200].encode()).hexdigest()[:8], 16) % workers != worker: continue
                doc = t2s(doc)
                if not clean_ok(doc): dropped += 1; continue
                hold = int(hashlib.md5(doc[:200].encode()).hexdigest(), 16) % 200 == 0
                for line in doc.split('\n'):
                    for m in HAN.finditer(line):
                        run = m.group(0)
                        if not 2 <= len(run) <= 40: continue
                        item = (src['name'], line[:m.start()][-20:], run)
                        (val if hold else seqs).append(item); got += len(run)
    stats[src['name']] = got
    print('SOURCE', src['name'], 'chars', got, 'dropped docs', dropped, 'files', len(urls), round(time.time() - t0), 's', flush=True)
random.Random(worker * 1000 + rnd).shuffle(seqs)
json.dump({'train': seqs, 'val': val[:3000], 'stats': stats}, open(out, 'w'), ensure_ascii=False)
print('TOTAL', sum(stats.values()), 'seqs', len(seqs), 'val', len(val), flush=True)
