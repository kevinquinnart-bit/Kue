# A pretend provider as big as a real one (prov.py), with films and series of known names, episodes, and pictures that move.
import prov, http.server, json, time, urllib.parse, subprocess, os
for i,n in enumerate(['The Amazing Spider-Man (2012)','Spider-Man (2002)','EN - Spider-Man: No Way Home (2021)','Amélie (2001)','The Shawshank Redemption (1994)','Heat (1995)']):
    prov.VOD.append(dict(num=90000+i,name=n,stream_type='movie',stream_id=900000+i,stream_icon='',rating='8',rating_5based=0,added='1500000000',category_id='502',container_extension='mp4',custom_sid='',direct_source=''))
prov.SER.append(dict(num=9999,name='Peaky Blinders',series_id=299999,cover='',plot='A gang.',cast='',director='',genre='Drama',releaseDate='2013-01-01',last_modified='1500000000',rating='8',rating_5based=0,backdrop_path=[],youtube_trailer='',episode_run_time='45',category_id='701'))
J={a:json.dumps(v).encode() for a,v in dict(get_live_categories=prov.LC,get_live_streams=prov.CH,get_vod_categories=prov.VC,get_vod_streams=prov.VOD,get_series_categories=prov.SC,get_series=prov.SER).items()}
os.makedirs('/tmp/pics',exist_ok=True)
subprocess.run('ffmpeg -y -loglevel error -f lavfi -i testsrc2=s=640x360:r=25 -f lavfi -i sine=f=440:r=48000 -t 60 -c:v libx264 -preset ultrafast -profile:v baseline -b:v 800k -g 50 -pix_fmt yuv420p -c:a aac -f mpegts /tmp/pics/live.ts',shell=True)
subprocess.run('ffmpeg -y -loglevel error -f lavfi -i testsrc2=s=640x360:r=25 -f lavfi -i sine=f=330:r=48000 -t 300 -c:v libx264 -preset ultrafast -profile:v baseline -b:v 500k -g 50 -pix_fmt yuv420p -c:a aac -movflags +faststart /tmp/pics/film.mp4',shell=True)
LIVE=open('/tmp/pics/live.ts','rb').read(); FILM=open('/tmp/pics/film.mp4','rb').read(); ASKED=open('/tmp/asked.txt','a')
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(s,*a): pass
    def give(s,d,t='application/json'):
        s.send_response(200); s.send_header('Content-Type',t); s.send_header('Content-Length',str(len(d))); s.end_headers(); s.wfile.write(d)
    def do_GET(s):
        u=urllib.parse.urlparse(s.path); q=dict(urllib.parse.parse_qsl(u.query)); a=q.get('action'); now=int(time.time())
        if not u.path.startswith(('/logo','/poster')): ASKED.write(f'{time.time():.1f} {s.path[:200]}\n'); ASKED.flush()
        if u.path.startswith('/live/'):
            s.send_response(200); s.send_header('Content-Type','video/mp2t'); s.send_header('Connection','close'); s.end_headers(); rate=len(LIVE)/60; t0=time.time(); sent=0
            try:
                while sent<len(LIVE):
                    n=min(len(LIVE),int((time.time()-t0+4)*rate)); s.wfile.write(LIVE[sent:n]); sent=n; time.sleep(.2)
            except Exception: pass
            s.close_connection=True; return
        if u.path.startswith(('/movie/','/series/')):
            r=s.headers.get('Range'); start=int(r.split('=')[1].split('-')[0]) if r else 0; d=FILM[start:]
            s.send_response(206 if r else 200); s.send_header('Content-Type','video/mp4'); s.send_header('Accept-Ranges','bytes')
            if r: s.send_header('Content-Range',f'bytes {start}-{len(FILM)-1}/{len(FILM)}')
            s.send_header('Content-Length',str(len(d))); s.end_headers()
            try: s.wfile.write(d)
            except Exception: pass
            return
        if u.path!='/player_api.php': s.send_response(404); s.send_header('Content-Length','0'); s.end_headers(); return
        if q.get('username')!='anna7' or q.get('password')!='s3cretPass9': return s.give(b'{"user_info":{"auth":0}}')
        if a is None: return s.give(json.dumps(dict(user_info=dict(auth=1,status='Active',username='anna7',password='s3cretPass9',max_connections='3',active_cons='0',exp_date=str(now+9999999)),server_info=dict(url='10.0.2.2',port='8300',timestamp_now=now,time_now=time.strftime('%Y-%m-%d %H:%M:%S',time.gmtime()),timezone='UTC'))).encode())
        if a in J: return s.give(J[a])
        if a=='get_series_info': return s.give(json.dumps(dict(info={},episodes={str(z):[dict(id=str(700000+z*100+e),episode_num=e,title=f'Part {e}',container_extension='mp4',season=z,info={}) for e in range(1,7)] for z in (1,2)})).encode())
        if a in('get_simple_data_table','get_short_epg'): return s.give(json.dumps(prov.epg(int(q.get('stream_id','1')))).encode())
        s.give(b'[]')
print('ready',flush=True); http.server.ThreadingHTTPServer(('0.0.0.0',8300),H).serve_forever()
