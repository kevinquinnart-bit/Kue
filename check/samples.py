# v2026.12.30
"""samples.py: fetches the public sample statements into samples/, with what each should come to."""
import glob, json, os, subprocess
def get(r): subprocess.run(['git', 'clone', '-q', '--depth', '1', 'https://github.com/' + r, 'src/' + r], check=True)
for r in ('stoic-budget/stoic-budget', 'Supaisu/bank2xero'): get(r)
os.makedirs('samples/all', exist_ok=True); out = {}
def cents(v): return round((v or 0) * 100)
for j in sorted(glob.glob('src/stoic-budget/stoic-budget/backend/golden/*/*.expected.json')):
    o = json.load(open(j)); p = j[:-len('.expected.json')]
    if not isinstance(o, dict) or 'transactions' not in o or not p.endswith('.pdf') or not os.path.exists(p): continue
    n = f"{j.split('/')[-2]}-{(o.get('metadata') or {}).get('currency') or 'XXX'}-{os.path.basename(p)}"; os.link(p, 'samples/all/' + n)
    out[n] = [t['transactionDate'][:10] + '|' + str(cents(t.get('credit')) - cents(t.get('debit'))) for t in o['transactions']]
for b in ('monzo', 'barclays', 'hsbc', 'starling'): os.link(f'src/Supaisu/bank2xero/samples/pdf/{b}.pdf', f'samples/{b}.pdf')
import pikepdf
with pikepdf.open('samples/barclays.pdf') as d: d.save('samples/locked.pdf', encryption=pikepdf.Encryption(owner='York2', user='York1', R=6))
json.dump(out, open('samples/list.json', 'w')); print(len(out), 'statements')
