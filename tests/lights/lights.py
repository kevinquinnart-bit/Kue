# v2026.12.31
"""A pretend house of Wi-Fi lights for KueHome's checks: each answers as its make does, and what it is told is written down."""
import json
import socket
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


def say(*words):
    print(time.strftime('%H:%M:%S'), *words, flush=True)


def mix(text):
    k, out = 171, bytearray()
    for c in text.encode():
        k ^= c
        out.append(k)
    return bytes(out)


def plain(data):
    k, out = 171, bytearray()
    for c in data:
        out.append(c ^ k)
        k = c
    return out.decode(errors='replace')


def mine(to):
    """The Mac's own address, as whoever asked sees it."""
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.connect((to, 9))
    return s.getsockname()[0]


def udp(port, answer):
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    s.bind(('', port))
    while True:
        data, who = s.recvfrom(4096)
        try:
            answer(s, data, who)
        except Exception as e:
            say(port, 'went wrong:', e)


def wiz(s, data, who):
    m = json.loads(data)
    if m['method'] == 'getSystemConfig':
        back = {'method': 'getSystemConfig', 'env': 'pro', 'result': {'mac': 'a8bb50112233', 'moduleName': 'ESP01_SHRGB1C_31'}}
    else:
        say('WiZ told', m)
        back = {'method': m['method'], 'env': 'pro', 'result': {'success': True}}
    s.sendto(json.dumps(back).encode(), who)


def yeelight(s, data, who):
    s.sendto((f'HTTP/1.1 200 OK\r\nLocation: yeelight://{mine(who[0])}:55443\r\nid: 0x000000000015243f\r\nname: Reading lamp\r\n'
              'power: off\r\nsupport: get_prop set_power set_bright set_rgb set_ct_abx\r\n').encode(), who)


def govee(s, data, who):
    s.sendto(json.dumps({'msg': {'cmd': 'scan', 'data': {'ip': mine(who[0]), 'device': '1F:80:C5:32:32:36:72:4E', 'sku': 'H6159'}}}).encode(), (who[0], 4002))


def kasa(s, data, who):
    if 'get_sysinfo' in plain(data):
        s.sendto(mix(json.dumps({'system': {'get_sysinfo': {'mac': '50:C7:BF:00:11:22', 'type': 'IOT.SMARTPLUGSWITCH', 'alias': 'Kettle', 'relay_state': 0}}})), who)


def line(name, port, read):
    s = socket.socket()
    s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    s.bind(('', port))
    s.listen(8)
    while True:
        c, _ = s.accept()
        try:
            c.settimeout(3)
            say(name, 'told', read(c.recv(4096)))
            c.sendall(b'{"id":1,"result":["ok"]}\r\n')
        except Exception as e:
            say(name, 'went wrong:', e)
        c.close()


class Wled(BaseHTTPRequestHandler):
    def do_GET(self):
        say('WLED asked', self.path)
        self.said({'mac': 'a1b2c3d4e5f6', 'name': 'Shelf', 'ver': '0.15'} if self.path == '/json/info' else None)

    def do_POST(self):
        say('WLED told', self.path, self.rfile.read(int(self.headers.get('Content-Length') or 0)).decode())
        self.said({'success': True})

    def said(self, what):
        body = json.dumps(what).encode() if what else b''
        self.send_response(200 if what else 404)
        self.send_header('Content-Type', 'application/json')
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *a):
        pass


for port, answer in ((38899, wiz), (1982, yeelight), (4001, govee), (9999, kasa)):
    threading.Thread(target=udp, args=(port, answer), daemon=True).start()
threading.Thread(target=line, args=('Yeelight', 55443, lambda d: d.decode().strip()), daemon=True).start()
threading.Thread(target=line, args=('Kasa', 9999, lambda d: plain(d[4:])), daemon=True).start()
threading.Thread(target=udp, args=(4003, lambda s, d, w: say('Govee told', d.decode())), daemon=True).start()
say('the lights are on the network')
ThreadingHTTPServer(('', 80), Wled).serve_forever()
