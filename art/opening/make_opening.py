# v2026.12.27.3
"""
A Kue app's opening, made in Blender from the logo's own shapes: the frame, slab, stem and arms arrive, lock together
and turn to face front exactly as the logo is drawn. Writes the 132 see-through pictures the app plays (Opening.kt),
60 for each second. They are saved a little smaller than drawn, so a TV can unpack them in time.

    pip install bpy svgpathtools shapely pillow numpy
    python art/opening/make_opening.py                                  (KueTV, into app/src/main/assets/opening)
    python art/opening/make_opening.py --colours "#E5262F" "#FD5E74"    (KueHealth's frame)

About half an hour on two processor cores. --size 220 --samples 6 --step 3 makes a rough one in seconds.
"""
import argparse, os
HERE=os.path.dirname(os.path.abspath(__file__)); RES=os.path.join(HERE,'..','..','app','src','main')
_a=argparse.ArgumentParser()
_a.add_argument('--logo',default=os.path.join(RES,'res','drawable','kuetv_icon_fore.xml'))
_a.add_argument('--colours',nargs=2,default=['#0FB5A6','#4CD3D2'])
_a.add_argument('--out',default=os.path.join(RES,'assets','opening'))
_a.add_argument('--size',type=int,default=600); _a.add_argument('--saved',type=int,default=512); _a.add_argument('--samples',type=int,default=24)
_a.add_argument('--step',type=int,default=1)
ARGS=_a.parse_args()
import bpy, math, re
from mathutils import Matrix
from svgpathtools import parse_path
from shapely.geometry import Polygon, box
from shapely.ops import unary_union
from shapely import affinity

P=re.findall(r'pathData="([^"]+)"',open(ARGS.logo).read())
def poly(d):
    pts=[]
    for seg in parse_path(d):
        n=14 if type(seg).__name__=='Arc' else 1
        for i in range(n):
            z=seg.point(i/n); pts.append((z.real,z.imag))
    return Polygon(pts).buffer(0)
rect,shadow,stem,_,_,arms=[poly(p) for p in P]
back=unary_union([rect,affinity.translate(shadow.buffer(17,quad_segs=14),7,9)])
back=back.buffer(7,quad_segs=10).buffer(-7,quad_segs=10)
gap=arms.buffer(18,quad_segs=14)
stem_cut=stem.difference(gap)
if stem_cut.geom_type!='Polygon':
    stem_cut=max(stem_cut.geoms,key=lambda g:g.area)
stem_cut=stem_cut.buffer(-5,quad_segs=8).buffer(5,quad_segs=8)   # ease the two sharp tips
CX,CY,S=347.5,317.5,0.01
def place(g): return affinity.affine_transform(g,[S,0,0,-S,-CX*S,CY*S])
def rrect(cx,cy,w,h,r): return box(cx-w/2+r,cy-h/2+r,cx+w/2-r,cy+h/2-r).buffer(r,quad_segs=20)

def lin(h):
    h=h.lstrip('#'); c=[int(h[i:i+2],16)/255 for i in (0,2,4)]
    return tuple((x/12.92 if x<=.04045 else ((x+.055)/1.055)**2.4) for x in c)+(1,)

def reset():
    bpy.ops.wm.read_factory_settings(use_empty=True)

def mat(name,col,rough=.32,coat=.55,col2=None,span=None):
    m=bpy.data.materials.new(name); m.use_nodes=True; nt=m.node_tree
    b=nt.nodes['Principled BSDF']
    b.inputs['Base Color'].default_value=lin(col)
    b.inputs['Roughness'].default_value=rough
    b.inputs['Coat Weight'].default_value=coat
    b.inputs['Coat Roughness'].default_value=.08
    b.inputs['Specular IOR Level'].default_value=.35
    if col2:   # gentle gradient, bottom left to top right, as on the icons
        g=nt.nodes.new('ShaderNodeTexCoord'); sep=nt.nodes.new('ShaderNodeSeparateXYZ')
        add=nt.nodes.new('ShaderNodeMath'); add.operation='ADD'
        mr=nt.nodes.new('ShaderNodeMapRange'); mix=nt.nodes.new('ShaderNodeMix'); mix.data_type='RGBA'
        mr.inputs['From Min'].default_value=-span*.45; mr.inputs['From Max'].default_value=span*1.0
        nt.links.new(g.outputs['Object'],sep.inputs[0])
        nt.links.new(sep.outputs['X'],add.inputs[0]); nt.links.new(sep.outputs['Y'],add.inputs[1])
        nt.links.new(add.outputs[0],mr.inputs['Value']); nt.links.new(mr.outputs['Result'],mix.inputs['Factor'])
        mix.inputs['A'].default_value=lin(col); mix.inputs['B'].default_value=lin(col2)
        nt.links.new(mix.outputs['Result'],b.inputs['Base Color'])
    return m

def solid(name,g,z0,z1,bev,material,seg=6):
    """Raise a flat shape between two heights with rounded edges."""
    cu=bpy.data.curves.new(name,'CURVE'); cu.dimensions='2D'; cu.fill_mode='BOTH'
    rings=[g.exterior]+list(g.interiors)
    for r in rings:
        pts=list(r.coords)[:-1]; out=[pts[0]]
        for p in pts[1:]:
            if math.dist(p,out[-1])>1e-3: out.append(p)
        if math.dist(out[0],out[-1])<1e-3: out.pop()
        sp=cu.splines.new('POLY'); sp.points.add(len(out)-1)
        for i,p in enumerate(out): sp.points[i].co=(p[0],p[1],0,1)
        sp.use_cyclic_u=True
    cu.extrude=(z1-z0)/2-bev; cu.bevel_depth=bev; cu.bevel_resolution=seg; cu.offset=-bev
    tmp=bpy.data.objects.new(name+'_c',cu); bpy.context.scene.collection.objects.link(tmp)
    dg=bpy.context.evaluated_depsgraph_get()
    me=bpy.data.meshes.new_from_object(tmp.evaluated_get(dg))
    bpy.data.objects.remove(tmp)
    import bmesh
    bm=bmesh.new(); bm.from_mesh(me); bmesh.ops.remove_doubles(bm,verts=bm.verts,dist=1e-4)
    bmesh.ops.recalc_face_normals(bm,faces=bm.faces); bm.to_mesh(me); bm.free()
    me.transform(Matrix.Translation((0,0,(z0+z1)/2)))
    for p in me.polygons: p.use_smooth=True
    me.set_sharp_from_angle(angle=math.radians(35))
    me.materials.clear(); me.materials.append(material)
    o=bpy.data.objects.new(name,me); bpy.context.scene.collection.objects.link(o)
    w=o.modifiers.new('wn','WEIGHTED_NORMAL'); w.keep_sharp=True; w.weight=100
    return o

def empty(name,parent=None):
    e=bpy.data.objects.new(name,None); bpy.context.scene.collection.objects.link(e)
    if parent: e.parent=parent
    return e

MATS={}
def k_mats():
    MATS['black']=mat('black','#0A0A0A',.30,.5)
    MATS['blue']=mat('blue','#006EFB'); MATS['cyan']=mat('cyan','#00BEFB')

def make_k(tag='',parent=None,depth=1.0):
    d=depth
    a=solid('slab'+tag,place(back),0,.42*d,.055,MATS['black'])
    b=solid('stem'+tag,place(stem_cut),.42*d,1.20*d,.075,MATS['blue'])
    c=solid('arms'+tag,place(arms),.42*d,1.45*d,.075,MATS['cyan'])
    if parent:
        for o in (a,b,c): o.parent=parent
    return a,b,c

def area(name,loc,target,size,power,col=(1,1,1),sy=None):
    l=bpy.data.lights.new(name,'AREA'); l.energy=power; l.size=size; l.color=col
    if sy: l.shape='RECTANGLE'; l.size_y=sy
    o=bpy.data.objects.new(name,l); bpy.context.scene.collection.objects.link(o)
    from mathutils import Vector
    o.location=loc; o.rotation_euler=(Vector(target)-Vector(loc)).to_track_quat('-Z','Y').to_euler()
    return o

def world(col,strength):
    w=bpy.data.worlds.new('w'); bpy.context.scene.world=w; w.use_nodes=True
    bg=w.node_tree.nodes['Background']; bg.inputs[0].default_value=lin(col); bg.inputs[1].default_value=strength

def camera(loc,target,lens=85):
    from mathutils import Vector
    c=bpy.data.cameras.new('cam'); c.lens=lens; o=bpy.data.objects.new('cam',c)
    bpy.context.scene.collection.objects.link(o); o.location=loc
    o.rotation_euler=(Vector(target)-Vector(loc)).to_track_quat('-Z','Y').to_euler()
    bpy.context.scene.camera=o; return o

def setup(w,h,samples):
    s=bpy.context.scene; s.render.engine='CYCLES'; s.cycles.device='CPU'
    s.cycles.samples=samples; s.cycles.use_adaptive_sampling=True; s.cycles.adaptive_threshold=.02
    s.cycles.use_denoising=True; s.cycles.denoiser='OPENIMAGEDENOISE'
    s.cycles.max_bounces=5; s.cycles.diffuse_bounces=3; s.cycles.glossy_bounces=3
    s.cycles.caustics_reflective=False; s.cycles.caustics_refractive=False
    s.render.resolution_x=w; s.render.resolution_y=h; s.render.resolution_percentage=100
    s.view_settings.view_transform='Standard'; s.view_settings.look='None'
    s.render.use_persistent_data=True
    s.render.image_settings.file_format='PNG'
    return s

def mats():
    MATS['black']=mat('black','#050506',.28,.25); MATS['blue']=mat('blue','#006EFB',.36,.22); MATS['cyan']=mat('cyan','#00BEFB',.36,.22)
    for m in MATS.values(): m.node_tree.nodes['Principled BSDF'].inputs['Specular IOR Level'].default_value=.22

FPS=60; LAST=131
U=.01/(.857*.13169)                       # one unit of the logo's 100 x 100 in the scene
WIDE=1.6*100*U                            # how much the picture takes in: 1.6 times the logo
R=math.radians
cl=lambda x:max(0,min(1,x)); seg=lambda t,a,b:cl((t-a)/(b-a))
out4=lambda x:1-(1-x)**4
inout=lambda x:4*x**3 if x<.5 else 1-(-2*x+2)**3/2
in2=lambda x:x*x
def pose(t):
    u=out4(seg(t,0,.52)); tile=((0,-2.2*(1-u),-9*(1-u)),(R(-62)*(1-u),0,0))
    u=out4(seg(t,.14,.62)); p=in2(seg(t,.55,.67)); slab=((0,-11*(1-u),1.0*(1-p)),(R(-60)*(1-u),0,0))
    u=out4(seg(t,.26,.80)); p=in2(seg(t,.72,.84)); stem=((0,11*(1-u),1.7*(1-p)),(R(50)*(1-u),0,0))
    u=out4(seg(t,.44,1.02)); p=in2(seg(t,.94,1.08)); arms=((11*(1-u),1.5*(1-u),2.2*(1-p)),(0,R(60)*(1-u),R(-110)*(1-u)))
    k=0
    for at,much in ((.67,.35),(.84,.45),(1.08,1)):
        if t>at: d=t-at; k+=much*math.exp(-7*d)*math.sin(17*d)
    q=inout(seg(t,1.14,1.92))
    ry=R(-33+4*t)*(1-q)+R(4)*k; rx=R(-17)*(1-q)+R(-2.5)*k
    f=seg(t,1.66,2.15); ry+=R(3)*math.sin(math.pi*f)*(1-f)**.6 if f>0 else 0
    if t>=2.15: ry=rx=0
    return tile,slab,stem,arms,((0,0,-.3*k),(rx,ry,0)),32*(400/32)**inout(seg(t,1.2,2.1))
def key(o,p,f):
    o.location,o.rotation_euler=p; o.keyframe_insert('location',frame=f); o.keyframe_insert('rotation_euler',frame=f)
reset(); s=setup(ARGS.size,ARGS.size,ARGS.samples); mats()
s.render.film_transparent=True; s.render.image_settings.color_mode='RGBA'
rr=lambda w,r:rrect(0,0,w*U,w*U,r*U)
teal=mat('ring',ARGS.colours[0],.34,.25,ARGS.colours[1],100*U); teal.node_tree.nodes['Principled BSDF'].inputs['Specular IOR Level'].default_value=.22
white=mat('white','#FFFFFF',.5,.1); white.node_tree.nodes['Principled BSDF'].inputs['Specular IOR Level'].default_value=.2
root=empty('root'); tile=empty('tile',root); ks=empty('ks',root)
ks.location=((49.91-50)*U,-(51.02-50)*U,0)
solid('ringo',rr(100,22).difference(rr(76,13)),-1.1,.62,.13,teal,seg=7).parent=tile
solid('panel',rr(77,13.5),-1.0,0,.02,white).parent=tile
a,b,c=make_k(parent=ks)
world('#EAF2FB',.62); s.world.cycles_visibility.glossy=False
kk=area('key',(-12,16,19),(0,0,0),5,2900); kk.visible_glossy=False
f=area('fill',(3,-2,30),(0,0,0),15,1750); f.visible_glossy=False
area('rim',(17,3,5),(0,0,.5),2.2,800,sy=14); area('strip',(-16,2,6),(0,0,.5),1.6,420,sy=14); area('top',(0,18,6),(0,0,.5),14,420,sy=2)
cam=camera((0,0,32),(0,0,0),32/WIDE*36); cam.data.clip_end=2000
for f in range(-1,LAST+2):
    T,A,B,CC,Q,D=pose(max(0,f)/FPS); key(tile,T,f); key(a,A,f); key(b,B,f); key(c,CC,f); key(root,Q,f)
    cam.location=(0,0,D); cam.keyframe_insert('location',frame=f); cam.data.lens=D/WIDE*36; cam.data.keyframe_insert('lens',frame=f)
s.render.use_motion_blur=True; s.render.motion_blur_shutter=.6; s.render.fps=FPS

import tempfile
import numpy as np
from PIL import Image
os.makedirs(ARGS.out,exist_ok=True)
# The pieces come out of the dark: each picture fades towards its edges, and the first few fade in.
x=np.arange(ARGS.size)+.5; e=np.minimum(np.minimum(x,ARGS.size-x)/(ARGS.size*.117),1); e=e*e*(3-2*e); edge=np.outer(e,e)
with tempfile.TemporaryDirectory() as d:
    for f in range(0,LAST+1,ARGS.step):
        s.frame_set(f); s.render.filepath=os.path.join(d,'p.png'); bpy.ops.render.render(write_still=True)
        a=np.array(Image.open(s.render.filepath).convert('RGBA'))
        a[...,3]=(a[...,3]*edge*min(1,(f+1)/12)).round().astype(np.uint8); a[a[...,3]==0]=0
        Image.fromarray(a,'RGBA').resize((ARGS.saved,ARGS.saved),Image.LANCZOS).save(os.path.join(ARGS.out,'%03d.webp'%f),quality=82,alpha_quality=90,method=6)
