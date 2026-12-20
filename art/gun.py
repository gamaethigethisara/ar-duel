"""Renders the pistol animation. Run: python art/gun.py OUT_DIR [frame ...]"""
import bpy, sys, math, os
from mathutils import Vector
out=sys.argv[1]; only=[int(a) for a in sys.argv[2:]]
bpy.ops.wm.read_factory_settings(use_empty=True)
S=bpy.context.scene
def mat(n,col,metal,rough,emit=None,bump=0):
    m=bpy.data.materials.new(n); m.use_nodes=True; b=m.node_tree.nodes["Principled BSDF"]
    b.inputs["Base Color"].default_value=(*col,1); b.inputs["Metallic"].default_value=metal; b.inputs["Roughness"].default_value=rough
    if emit: b.inputs["Emission Color"].default_value=(*emit,1); b.inputs["Emission Strength"].default_value=3
    if bump:
        t=m.node_tree.nodes.new("ShaderNodeTexNoise"); t.inputs["Scale"].default_value=90
        p=m.node_tree.nodes.new("ShaderNodeBump"); p.inputs["Strength"].default_value=bump; p.inputs["Distance"].default_value=.02
        c=m.node_tree.nodes.new("ShaderNodeTexCoord")
        m.node_tree.links.new(c.outputs["Object"],t.inputs["Vector"]); m.node_tree.links.new(t.outputs["Fac"],p.inputs["Height"]); m.node_tree.links.new(p.outputs["Normal"],b.inputs["Normal"])
    return m
STEEL=mat("steel",(.045,.048,.055),.95,.3); DARK=mat("dark",(.03,.032,.036),.9,.4)
POLY=mat("poly",(.016,.017,.02),0,.55,bump=.35); BRASS=mat("brass",(.8,.52,.18),1,.25); GLOW=mat("glow",(.1,.9,.35),0,.4,(.1,1,.35)); CHROME=mat("chrome",(.55,.56,.58),1,.22)
ACC=mat("accent",(.75,.16,.03),.2,.4)
root=bpy.data.objects.new("root",None); slide=bpy.data.objects.new("slide",None); mag=bpy.data.objects.new("mag",None)
for o in (root,slide,mag): S.collection.objects.link(o)
slide.parent=root; mag.parent=root
def fin(o,m,par,bev):
    o.data.materials.append(m); o.parent=par
    if bev:
        b=o.modifiers.new("b","BEVEL"); b.width=bev; b.segments=3; b.limit_method='ANGLE'
    for p in o.data.polygons: p.use_smooth=True
    w=o.modifiers.new("w","WEIGHTED_NORMAL"); w.keep_sharp=True
    return o
# x right, y forward, z up; units ~ cm
def box(c,s,m,par=root,bev=.06,rot=(0,0,0)):
    bpy.ops.mesh.primitive_cube_add(size=1,location=c,rotation=rot); o=bpy.context.object; o.scale=s
    bpy.ops.object.transform_apply(location=False,rotation=False,scale=True); return fin(o,m,par,bev)
def prism(pts,w,m,par=root,bev=.1,x=0):
    """side profile (y,z) extruded along x"""
    n=len(pts); v=[(x-w/2,y,z) for y,z in pts]+[(x+w/2,y,z) for y,z in pts]
    f=[tuple(range(n))[::-1],tuple(range(n,2*n))]+[(i,(i+1)%n,n+(i+1)%n,n+i) for i in range(n)]
    me=bpy.data.meshes.new("p"); me.from_pydata(v,[],f); me.update(); o=bpy.data.objects.new("p",me); S.collection.objects.link(o)
    bpy.context.view_layer.objects.active=o; o.select_set(True); bpy.ops.object.mode_set(mode='EDIT'); bpy.ops.mesh.select_all(action='SELECT'); bpy.ops.mesh.normals_make_consistent(); bpy.ops.object.mode_set(mode='OBJECT'); o.select_set(False)
    return fin(o,m,par,bev)
def cyl(c,r,l,m,par=root,axis='y',bev=.02):
    bpy.ops.mesh.primitive_cylinder_add(radius=r,depth=l,location=c,vertices=48,rotation={'y':(math.pi/2,0,0),'x':(0,math.pi/2,0),'z':(0,0,0)}[axis]); return fin(bpy.context.object,m,par,bev)
def cut(o,c,s,rot=(0,0,0)):
    bpy.ops.mesh.primitive_cube_add(size=1,location=c,rotation=rot); k=bpy.context.object; k.scale=s; k.hide_render=True; k.parent=o.parent
    b=o.modifiers.new("c","BOOLEAN"); b.object=k; b.operation='DIFFERENCE'; b.solver='EXACT'
    # boolean before bevel
    while o.modifiers.find(b.name)>0: 
        with bpy.context.temp_override(object=o): bpy.ops.object.modifier_move_up(modifier=b.name)
# slide: chamfered cross-section extruded along y
def slidebody():
    w,h0,h1,ch=1.36,0,1.62,.34
    pr=[(-w/2,h0),(w/2,h0),(w/2,h1-ch),(w/2-ch,h1),(-w/2+ch,h1),(-w/2,h1-ch)]
    v=[(x,-.6,z) for x,z in pr]+[(x,17.2,z) for x,z in pr]; n=6
    f=[tuple(range(n)),tuple(range(n,2*n))[::-1]]+[(i,n+i,n+(i+1)%n,(i+1)%n) for i in range(n)]
    me=bpy.data.meshes.new("s"); me.from_pydata(v,[],f); me.update(); o=bpy.data.objects.new("s",me); S.collection.objects.link(o)
    bpy.context.view_layer.objects.active=o; o.select_set(True); bpy.ops.object.mode_set(mode='EDIT'); bpy.ops.mesh.select_all(action='SELECT'); bpy.ops.mesh.normals_make_consistent(); bpy.ops.object.mode_set(mode='OBJECT'); o.select_set(False)
    return fin(o,STEEL,slide,.05)
sb=slidebody()
for i in range(8):
    for sx in(-1,1): cut(sb,(sx*.72,.35+i*.36,.72),(.16,.15,1.1),(math.radians(-12),0,0))
cut(sb,(.45,8.6,1.25),(1.1,3.3,1.1))          # ejection port
for sx in(-1,1): cut(sb,(sx*.72,14.4,.8),(.14,3.6,.5))
cut(sb,(0,-.62,.95),(.5,.25,.9))
box((0,8.6,1.0),(.95,3.0,.8),CHROME,slide,.12) # chamber
# sights
for sx in(-1,1):
    box((sx*.38,.55,1.86),(.42,.75,.55),DARK,slide,.04); cyl((sx*.38,.16,1.9),.085,.04,GLOW,slide,bev=0)
box((0,.55,1.68),(1.16,.75,.2),DARK,slide,.04)
box((0,16.3,1.84),(.24,.8,.5),DARK,slide,.04); cyl((0,15.88,1.92),.08,.04,GLOW,slide,bev=0)
cyl((0,8.8,.95),.46,17,CHROME); cyl((0,17.4,.95),.30,.05,DARK,bev=0)
box((0,-.45,.75),(.34,.5,.7),DARK,root,.08,(math.radians(-18),0,0)) # hammer
# frame, grip, guard, rail
prism([(-.9,-.02),(17,-.02),(17,-1.25),(8.2,-1.35),(3.2,-1.5),(.2,-1.5),(-1.2,-.75)],1.3,POLY)
for i in range(4): box((0,11.6+i*1.25,-1.45),(1.1,.62,.4),POLY,bev=.04)
prism([(.0,-1.0),(4.3,-1.3),(3.7,-4),(2.7,-9.4),(-1.9,-9.4),(-1.6,-6),(-.9,-3)],1.55,POLY,bev=.28)
for sx in(-1,1):
    prism([(.5,-2.2),(3.5,-2.6),(2.2,-8.6),(-1.2,-8.6),(-.5,-4.2)],.14,DARK,bev=.05,x=sx*.79)
    for i in range(9): box((sx*.88,1.55-i*.17,-3.1-i*.6),(.07,2.5,.2),POLY,bev=.03,rot=(math.radians(8),0,0))
for a,b in [((3.6,-3.9),(6.9,-4.1)),((6.9,-4.1),(7.9,-2.6)),((7.9,-2.6),(7.7,-1.2))]:
    L=math.dist(a,b)+.3; box((0,(a[0]+b[0])/2,(a[1]+b[1])/2),(.75,L,.36),POLY,bev=.1,rot=(math.atan2(b[1]-a[1],b[0]-a[0]),0,0))
prism([(4.7,-1.3),(5.5,-1.3),(5.3,-2.5),(5.7,-3.5),(5.25,-3.6),(4.75,-2.6)],.45,ACC,bev=.08)
for sx in(-1,1):
    box((sx*.72,4.6,-.42),(.2,2.4,.3),DARK,bev=.05); cyl((sx*.7,7.6,-.6),.22,.14,STEEL,axis='x'); box((sx*.78,1.1,-.45),(.24,1.1,.34),DARK,bev=.06)
cyl((-.8,3.4,-2.0),.25,.18,STEEL,axis='x')
# magazine (slides along grip axis)
G=Vector((0,-.13,-1)).normalized(); ang=math.atan2(.13,1)
box((0,.75,-5.6),(1.0,2.9,8.0),STEEL,mag,.12,(-ang,0,0)); box((0,.18,-9.75),(1.5,4.4,.55),POLY,mag,.14,(0,0,0))
cyl((0,1.5,-1.35),.4,2.1,BRASS,mag)
# light
W=bpy.data.worlds.new("w"); S.world=W; W.use_nodes=True; W.node_tree.nodes["Background"].inputs[0].default_value=(.55,.62,.72,1); W.node_tree.nodes["Background"].inputs[1].default_value=.3
def area(loc,tgt,size,e,col):
    l=bpy.data.lights.new("a",'AREA'); l.energy=e; l.size=size; l.color=col; o=bpy.data.objects.new("a",l); S.collection.objects.link(o); o.location=loc
    o.rotation_euler=(Vector(tgt)-Vector(loc)).to_track_quat('-Z','Y').to_euler()
area((-9,2,16),(0,7,0),9,5200,(1,.95,.88)); area((14,10,6),(0,7,0),6,2600,(.75,.85,1)); area((-12,-12,3),(0,3,-3),8,1500,(1,1,1))
cam=bpy.data.cameras.new("c"); co=bpy.data.objects.new("c",cam); S.collection.objects.link(co); S.camera=co
cam.lens_unit='FOV'; cam.angle=math.radians(50)
co.location=(-5.2,-13.5,7.2); co.rotation_euler=(Vector((-3.0,9,-.7))-co.location).to_track_quat('-Z','Y').to_euler()
S.render.engine='CYCLES'; S.cycles.device='CPU'; S.cycles.samples=48; S.cycles.use_denoising=True; S.render.film_transparent=True
S.render.resolution_x=960; S.render.resolution_y=960; cam.sensor_fit="HORIZONTAL"; cam.shift_y=-.125; S.render.image_settings.file_format='PNG'; S.render.image_settings.color_mode='RGBA'; S.view_settings.view_transform='AgX'; S.view_settings.exposure=.5
def ease(t): t=max(0,min(1,t)); return t*t*(3-2*t)
# frames: 0 idle, 1-3 fire, 4 empty (slide locked), 5..24 reload
def pose(f):
    sl=0; md=0; tilt=0; lift=0; show=True
    if 1<=f<=3: sl=[3.6,3.0,1.2][f-1]
    if f==4: sl=3.4
    if f>=5:
        t=(f-5)/19
        tilt=ease(t/.2)*(1-ease((t-.82)/.18)); lift=tilt
        if t<.42: md=ease((t-.15)/.25)*13
        else: md=13*(1-ease((t-.45)/.25))
        sl=3.4 if t<.8 else 3.4*(1-ease((t-.8)/.06))
        show=not(.40<t<.46)
    slide.location=(0,-sl,0); mag.location=G*md
    root.rotation_euler=(math.radians(10)*lift,math.radians(-26)*tilt,math.radians(10)*tilt); root.location=(-1.6*lift,1.5*lift,3.5*lift)
    for o in mag.children: o.hide_render=not show
for f in (only or range(25)):
    pose(f); S.render.filepath=os.path.join(out,f"gun_{f:02d}.png"); bpy.ops.render.render(write_still=True)
