# A pretend provider as big as a real one: 8,427 channels, 21,971 films, 6,745 series, guides, logos, posters and a live picture.
import http.server, json, time, base64, urllib.parse, subprocess, os, random, sys
R = random.Random(7)
UK = '''BBC One|BBC Two|ITV1|Channel 4|5|ITV2|BBC Three|BBC Four|ITV3|ITV4|E4|More4|Film4|4seven|Sky One|Sky Atlantic|Sky Witness|Sky Comedy|Sky Max|Sky Showcase|Sky Crime|Sky Documentaries|Sky Nature|Sky Arts|Sky News|BBC News|GB News|Sky Sports Main Event|Sky Sports Premier League|Sky Sports Football|Sky Sports Cricket|Sky Sports Golf|Sky Sports F1|Sky Sports Racing|Sky Sports News|TNT Sports 1|TNT Sports 2|TNT Sports 3|TNT Sports 4|Premier Sports 1|Premier Sports 2|Eurosport 1|Eurosport 2|Dave|Gold|Alibi|W|Yesterday|Drama|Really|Quest|DMAX|Food Network|HGTV|Discovery|TLC|Animal Planet|History|Crime and Investigation|National Geographic|Comedy Central|MTV|Nickelodeon|Nick Jr|Cartoon Network|CBBC|CBeebies|Pop|Tiny Pop|Challenge|Pick|Great TV|Great Movies|Talking Pictures TV|Legend|Film4 Extra|Sky Cinema Premiere|Sky Cinema Hits|Sky Cinema Greats|Sky Cinema Drama|Sky Cinema Comedy|Sky Cinema Action|Sky Cinema Thriller|Sky Cinema Family|RTE One|RTE Two|RTE News|TG4|Virgin Media One|Virgin Media Two|Virgin Media Three|Virgin Media Four'''.split('|')
CAT = ['UK | Entertainment','UK | Sports','UK | News','UK | Films','UK | Kids','UK | Documentary','IRE | Ireland']
for c in 'US CA FR DE ES IT PT NL BE PL RO TR GR SE NO DK FI AL IN PK AR BR MX AU NZ ZA'.split(): CAT += [f'{c} | {k}' for k in ('General','Sports','News','Films','Kids')]
CH = []
def ch(name, cat, epg, days):
    CH.append(dict(num=len(CH)+1,name=name,stream_type='live',stream_id=len(CH)+1,stream_icon=f'http://10.0.2.2:8300/logo/{len(CH)+1}.png',epg_channel_id=epg,added='1600000000',category_id=str(cat+1),custom_sid='',tv_archive=1 if days else 0,direct_source='',tv_archive_duration=str(days)))
for i, n in enumerate(UK):
    ie = n.startswith(('RTE','TG4','Virgin'))
    for q in ('HD','FHD','SD','4K','HEVC'):
        ch(('IE: ' if ie else 'UK: ')+n+' '+q, 6 if ie else min(i//16,5), n.lower().replace(' ','')+('.ie' if ie else '.uk'), 7)
    if n.startswith(('Premier','Sky Sports','TNT','ITV')): ch('IE: '+n+' HD', 6, n.lower().replace(' ','')+'.ie', 3)
while len(CH) < 8427:
    c = 7 + (len(CH) // 62) % (len(CAT)-7); base = 'Canal %d' % (len(CH)//3)
    ch(CAT[c][:2]+': '+base+' '+['HD','FHD','SD'][len(CH)%3], c, '', 0)
W = 'Last First Dark Silent Broken Golden Hidden Lost Secret Final Long Red Blue Winter Summer Midnight Little Big Good Bad Wild Quiet Iron Glass Paper Stone River Harbour Island Garden House Road Bridge Night Day Storm Fire Water Mountain City Train Letter King Queen Boy Girl Man Woman Doctor Captain Stranger Brother Sister Ghost Shadow Heart Song Dance Game Trial Verdict Escape Return Journey Promise'.split()
def title(): return ' '.join(R.sample(W, R.choice((1,2,2,3)))) if R.random() < .5 else 'The '+' '.join(R.sample(W, R.choice((1,2,2))))
VC = [dict(category_id=str(500+i),category_name=n,parent_id=0) for i, n in enumerate(['New this month','4K films','Action','Comedy','Drama','Thriller','Horror','Family','Science fiction','Romance','Crime','War','Western','Documentary','Christmas','Netflix','Prime Video','Disney Plus','Apple TV']+['Films of %d'%y for y in range(1980,2027)])]
VOD = [dict(num=i,name=title()+' (%d)'%R.randint(1960,2026),stream_type='movie',stream_id=100000+i,stream_icon=f'http://10.0.2.2:8300/poster/{i%400}.jpg',rating=str(round(R.uniform(3,9),1)),rating_5based=0,added=str(1600000000+i*7000),category_id=R.choice(VC)['category_id'],container_extension='mkv',custom_sid='',direct_source='') for i in range(21971)]
SC = [dict(category_id=str(700+i),category_name=n,parent_id=0) for i, n in enumerate(['New series','Drama','Comedy','Crime','Reality','Kids','Documentary','Netflix','Prime Video','Disney Plus','Apple TV','Paramount Plus','BBC','ITV','Channel 4','RTE'])]
P = 'A detective with a past comes home to a small town and finds that nobody is quite who they seem, least of all the people she grew up with. '
SER = [dict(num=i,name=title(),series_id=200000+i,cover=f'http://10.0.2.2:8300/poster/{i%400}.jpg',plot=P+P[:R.randint(20,120)],cast='',director='',genre='Drama',releaseDate='%d-01-01'%R.randint(1980,2026),last_modified=str(1600000000+i*9000),rating=str(round(R.uniform(4,9),1)),rating_5based=0,backdrop_path=[],youtube_trailer='',episode_run_time='45',category_id=R.choice(SC)['category_id']) for i in range(6745)]
LC = [dict(category_id=str(i+1),category_name=n,parent_id=0) for i, n in enumerate(CAT)]
SHOWS = 'EastEnders|Coronation Street|A Place in the Sun|Would I Lie to You?|Countdown|The Chase|Pointless|Homes Under the Hammer|Bargain Hunt|Emmerdale|Question Time|Newsnight|Match of the Day|Gogglebox|Grand Designs|Come Dine with Me|Four in a Bed|Judge Judy|Top Gear|QI|Have I Got News for You|Antiques Roadshow|Casualty|Holby City|Escape to the Country|Location, Location, Location|The Simpsons|Hollyoaks|Judge Rinder|Tipping Point'.split('|')
b = lambda s: base64.b64encode(s.encode()).decode()
def epg(i):
    r = random.Random(i); now = int(time.time()); t = now - 5*86400 - now % 1800; out = []
    while t < now + 2*86400:
        d = r.choice((30,30,60,60,90,120))*60; s = time.strftime('%Y-%m-%d %H:%M:%S', time.gmtime(t)); e = time.strftime('%Y-%m-%d %H:%M:%S', time.gmtime(t+d))
        out.append(dict(id=str(t),epg_id='1',title=b(r.choice(SHOWS)),lang='en',start=s,end=e,description=b(P+'S%d Ep%d'%(r.randint(1,9),r.randint(1,20))),channel_id='x',start_timestamp=str(t),stop_timestamp=str(t+d),now_playing=0,has_archive=1)); t += d
    return dict(epg_listings=out)
J = {a: json.dumps(v).encode() for a, v in dict(get_live_categories=LC,get_live_streams=CH,get_vod_categories=VC,get_vod_streams=VOD,get_series_categories=SC,get_series=SER).items()}
M3U = '#EXTM3U\n' + ''.join(f'#EXTINF:-1 tvg-id="{n}" tvg-logo="http://10.0.2.2:8300/logo/{i}.png" group-title="Free",{n}\nhttp://10.0.2.2:8300/free/{i}.m3u8\n' for i, n in enumerate(UK+['Free %d'%k for k in range(700)]))
if __name__ == '__main__':
    os.makedirs('/tmp/pics', exist_ok=True)
    subprocess.run(['ffmpeg','-y','-loglevel','error','-f','lavfi','-i','color=c=white@0.0:s=300x160,format=rgba,drawtext=text=TV:fontsize=70:fontcolor=white:x=(w-tw)/2:y=(h-th)/2','-frames:v','1','/tmp/pics/logo.png'])
    for k in range(8): subprocess.run(['ffmpeg','-y','-loglevel','error','-f','lavfi','-i',f'testsrc2=s=600x900:d=1,hue=h={k*45}','-frames:v','1',f'/tmp/pics/p{k}.jpg'])
    subprocess.run(['ffmpeg','-y','-loglevel','error','-f','lavfi','-i','testsrc2=s=1280x720:r=25','-f','lavfi','-i','sine=f=440:r=48000','-t','60','-c:v','libx264','-preset','ultrafast','-profile:v','main','-b:v','2500k','-g','50','-pix_fmt','yuv420p','-c:a','mp2','-f','mpegts','/tmp/pics/live.ts'])
    LOGO = open('/tmp/pics/logo.png','rb').read(); POST = [open(f'/tmp/pics/p{k}.jpg','rb').read() for k in range(8)]
    class H(http.server.BaseHTTPRequestHandler):
        protocol_version = 'HTTP/1.1'
        def log_message(s, *a): pass
        def give(s, d, t='application/json'):
            s.send_response(200); s.send_header('Content-Type', t); s.send_header('Content-Length', str(len(d))); s.end_headers(); s.wfile.write(d)
        def do_GET(s):
            u = urllib.parse.urlparse(s.path); q = dict(urllib.parse.parse_qsl(u.query)); a = q.get('action'); now = int(time.time())
            if u.path.startswith('/logo/'): return s.give(LOGO, 'image/png')
            if u.path.startswith('/poster/'): return s.give(POST[int(u.path.split('/')[-1].split('.')[0]) % 8], 'image/jpeg')
            if u.path == '/free.m3u': return s.give(M3U.encode(), 'audio/x-mpegurl')
            if u.path.startswith(('/live/','/timeshift/')):
                s.send_response(200); s.send_header('Content-Type','video/mp2t'); s.send_header('Connection','close'); s.end_headers()
                d = open('/tmp/pics/live.ts','rb').read(); rate = len(d)/60; t0 = time.time(); sent = 0
                try:
                    while sent < len(d):
                        n = min(len(d), int((time.time()-t0+4)*rate)); s.wfile.write(d[sent:n]); sent = n; time.sleep(.2)
                except Exception: pass
                s.close_connection = True; return
            if u.path != '/player_api.php': s.send_response(404); s.send_header('Content-Length','0'); s.end_headers(); return
            if a is None: return s.give(json.dumps(dict(user_info=dict(auth=1,status='Active',username='u',password='p',max_connections='1',active_cons='0',exp_date=str(now+9999999)),server_info=dict(url='10.0.2.2',port='8300',timestamp_now=now,time_now=time.strftime('%Y-%m-%d %H:%M:%S', time.gmtime()),timezone='UTC'))).encode())
            if a in J: return s.give(J[a])
            if a in ('get_simple_data_table','get_short_epg'): return s.give(json.dumps(epg(int(q.get('stream_id','1')))).encode())
            s.give(b'[]')
    print(len(CH), len(VOD), len(SER), 'ready', flush=True)
    http.server.ThreadingHTTPServer(('0.0.0.0', 8300), H).serve_forever()
