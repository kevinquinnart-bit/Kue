# Listens in between the two devices, as anybody on the Wi-Fi can: port in, port on, file.
import socket,threading,sys
I,O,F=int(sys.argv[1]),int(sys.argv[2]),open(sys.argv[3],'ab',0)
def copy(a,b,w):
    try:
        while True:
            d=a.recv(65536)
            if not d: break
            F.write(w+d+b'\n'); b.sendall(d)
    except Exception: pass
    for x in (a,b):
        try: x.shutdown(socket.SHUT_RDWR)
        except Exception: pass
def one(c):
    try: f=socket.create_connection(('127.0.0.1',O),5)
    except Exception: c.close(); return
    t=threading.Thread(target=copy,args=(c,f,b'> ')); t.start(); copy(f,c,b'< '); t.join(); c.close(); f.close()
s=socket.socket(); s.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1); s.bind(('127.0.0.1',I)); s.listen(200)
while True: threading.Thread(target=one,args=(s.accept()[0],),daemon=True).start()
