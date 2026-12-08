"""Original procedural Mazda3 BK-inspired asset. Blender 4.x. No external assets."""
import bpy
import math
import json
import sys
from pathlib import Path
from mathutils import Vector

OUT = Path(sys.argv[sys.argv.index("--")+1] if "--" in sys.argv else "out")
OUT.mkdir(parents=True, exist_ok=True)
bpy.ops.wm.read_factory_settings(use_empty=True)

def material(name, rgb, metallic=0, rough=.4, emission=None):
    m = bpy.data.materials.new(name)
    m.diffuse_color = (*rgb, 1)
    m.use_nodes = True
    p = m.node_tree.nodes.get("Principled BSDF")
    p.inputs["Base Color"].default_value = (*rgb, 1)
    p.inputs["Metallic"].default_value = metallic
    p.inputs["Roughness"].default_value = rough
    if emission:
        p.inputs["Emission Color"].default_value = (*emission, 1)
        p.inputs["Emission Strength"].default_value = 0
    return m

paint = material("Graphite metallic", (.115,.137,.172), .78,.27)
dark = material("Black ABS", (.018,.021,.025), 0,.36)
rubber = material("Tyre rubber", (.015,.016,.018),0,.84)
glass = material("Smoked blue glass", (.035,.065,.085),.52,.14)
silver = material("Silver alloy", (.56,.60,.65),.83,.22)
chrome = material("Chrome", (.64,.69,.72),.96,.17)
fabric = material("Charcoal upholstery", (.045,.048,.053),0,.76)
plate_white = material("Plate white", (.88,.91,.94),.1,.4)
blue = material("UA blue", (.02,.18,.65),0,.4)
yellow = material("UA yellow", (.98,.71,.02),0,.4)
head = material("HEADLIGHTS", (.53,.57,.61),.48,.17,(1,.92,.72))
park = material("PARKING_FRONT", (.48,.48,.43),.25,.22,(1,.86,.58))
tail = material("PARKING_REAR", (.26,.014,.02),.3,.2,(1,.025,.012))
indicator = material("HAZARDS", (.34,.13,.012),.22,.22,(1,.32,.008))
number_light = material("PLATE_LIGHT", (.55,.55,.52),.1,.24,(1,.96,.83))
root = bpy.data.objects.new("Mazda_BK", None)
bpy.context.collection.objects.link(root)
root["reference_dimensions_mm"] = [4420,1755,1465]
root["wheelbase_mm"] = 2640
panels = {}
lights = {}

def attach(obj, parent):
    # Object is built in world coordinates, then retains its world transform.
    bpy.context.view_layer.update()
    matrix = obj.matrix_world.copy()
    obj.parent = parent
    obj.matrix_parent_inverse = parent.matrix_world.inverted()
    obj.matrix_world = matrix
    return obj

def mesh(name, verts, faces, mat, parent=root, thickness=0, bevel=0, smooth=False):
    data=bpy.data.meshes.new(name)
    data.from_pydata(verts,[],faces)
    data.update()
    obj=bpy.data.objects.new(name,data)
    bpy.context.collection.objects.link(obj)
    data.materials.append(mat)
    if thickness:
        mod=obj.modifiers.new("Panel thickness","SOLIDIFY")
        mod.thickness=thickness
        mod.offset=0
    if bevel:
        mod=obj.modifiers.new("Rounded edges","BEVEL")
        mod.width=bevel
        mod.segments=2
    if smooth:
        for poly in data.polygons: poly.use_smooth=True
    return attach(obj,parent)

def cube(name, loc, dims, mat, parent=root, bevel=.025):
    bpy.ops.mesh.primitive_cube_add(size=1, location=loc)
    o=bpy.context.object
    o.name=name
    o.dimensions=dims
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    o.data.materials.append(mat)
    if bevel:
        m=o.modifiers.new("Rounded edges","BEVEL"); m.width=bevel; m.segments=3
    return attach(o,parent)

def ellipsoid(name,loc,dims,mat,parent=root):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=24,ring_count=12,location=loc)
    o=bpy.context.object; o.name=name
    o.scale=tuple(d/2 for d in dims)
    bpy.ops.object.transform_apply(location=False,rotation=False,scale=True)
    o.data.materials.append(mat)
    for p in o.data.polygons: p.use_smooth=True
    return attach(o,parent)

def rod(name,a,b,r,mat,parent=root,vertices=12):
    a,b=Vector(a),Vector(b); v=b-a
    bpy.ops.mesh.primitive_cylinder_add(vertices=vertices,radius=r,depth=v.length,location=(a+b)*.5)
    o=bpy.context.object; o.name=name
    o.rotation_euler=v.to_track_quat("Z","Y").to_euler()
    o.data.materials.append(mat)
    return attach(o,parent)

def surface(name,points,mat,parent=root,thick=.012,bevel=.004):
    return mesh(name,points,[tuple(range(len(points)))],mat,parent,thick,bevel)

def loft(name, sections, mat, parent=root):
    # Each section: y, half-width, bottom, shoulder, top. Body cross-section.
    verts=[]; faces=[]
    for y,w,b,s,t in sections:
        verts.extend([(-w*.77,y,b),(-w*.94,y,b+.045),(-w,y,s),
                      (-w*.85,y,t-.025),(-w*.56,y,t),(0,y,t+.008),
                      (w*.56,y,t),(w*.85,y,t-.025),(w,y,s),
                      (w*.94,y,b+.045),(w*.77,y,b)])
    n=11
    for j in range(len(sections)-1):
        for i in range(n):
            k=(i+1)%n
            faces.append((j*n+i,j*n+k,(j+1)*n+k,(j+1)*n+i))
    faces.extend([tuple(reversed(range(n))),tuple(range((len(sections)-1)*n,len(sections)*n))])
    return mesh(name,verts,faces,mat,parent,bevel=.015,smooth=True)

def hinge(name, location, axis, degrees):
    o=bpy.data.objects.new(name,None)
    bpy.context.collection.objects.link(o)
    o.parent=root; o.location=location
    o.rotation_mode="XYZ"
    o.empty_display_size=.12
    o["axis"]=axis; o["open_degrees"]=degrees
    panels[name]={"axis":axis,"open_degrees":degrees,"pivot_blender_m":list(location)}
    return o

# Front/rear axle positions separated by 2.640 m. Front is -Y, Z up.
front=-1.32; rear=1.32; wheel_r=.315
cube("Floorpan",(0,.02,.29),(1.26,3.85,.18),dark,bevel=.06)
# Side sills and structural floor keep door apertures genuinely open.
for s in (-1,1):
    cube("Rocker",(s*.755,.05,.35),(.16,2.05,.16),paint,bevel=.04)
loft("Bonnet and front structure",[
    (-2.205,.68,.37,.58,.69),(-2.14,.78,.30,.66,.77),
    (-1.93,.85,.32,.74,.82),(-1.57,.8775,.34,.78,.87),
    (-1.15,.85,.35,.80,.91),(-.78,.79,.37,.82,.94)],paint)
loft("Front bumper",[(-2.21,.69,.22,.41,.60),(-2.14,.81,.20,.45,.62),
    (-1.95,.85,.23,.48,.63),(-1.72,.78,.30,.49,.59)],paint)
loft("Rear bumper",[(1.68,.78,.29,.49,.62),(1.96,.86,.23,.53,.66),
    (2.12,.81,.22,.52,.65),(2.21,.70,.26,.47,.62)],paint)

# Wheel wells: remove from bumper/bonnet rather than enclosing the wheels.
for name in ("Bonnet and front structure","Front bumper","Rear bumper"):
    obj=bpy.data.objects[name]
    for axle in (front,rear):
        bpy.ops.mesh.primitive_cylinder_add(vertices=40,radius=.366,depth=2.2,
            location=(0,axle,wheel_r),rotation=(0,math.pi/2,0))
        cutter=bpy.context.object
        mod=obj.modifiers.new("Wheel opening","BOOLEAN")
        mod.object=cutter; mod.operation="DIFFERENCE"
        cutter.select_set(False)
        obj.select_set(True)
        bpy.context.view_layer.objects.active=obj
        bpy.ops.object.modifier_apply(modifier=mod.name)
        bpy.data.objects.remove(cutter,do_unlink=True)
        obj.select_set(False)

# Cabin roof, windshield, fixed pillars and rear quarter panels.
loft("Roof",[(-.31,.56,1.36,1.40,1.42),(-.06,.68,1.40,1.43,1.456),
    (.42,.69,1.41,1.44,1.457),(.92,.65,1.39,1.43,1.445),
    (1.27,.60,1.33,1.36,1.39),(1.40,.51,1.30,1.33,1.35)],paint)
surface("Windscreen",[(-.73,-.79,.94),(.73,-.79,.94),
    (.61,-.29,1.39),(-.61,-.29,1.39)],glass,thick=.009)
for s in (-1,1):
    def side(name,pts,mat,parent=root,thick=.025):
        return surface(name,[(s*x,y,z) for x,y,z in pts],mat,parent,thick)
    side("A pillar",[(.79,-.84,.88),(.74,-.79,.94),(.61,-.29,1.40),(.66,-.25,1.39)],paint)
    side("B pillar",[(.82,.23,.87),(.82,.29,.87),(.68,.30,1.42),(.68,.23,1.42)],dark)
    side("C pillar",[(.83,1.31,.87),(.80,1.55,.89),(.60,1.32,1.38),(.65,1.15,1.42)],paint)
    side("Rear quarter glass",[(.83,1.08,.91),(.79,1.44,.89),(.62,1.27,1.35),(.65,1.06,1.39)],glass)
    # Fender and sill outline following rear wheel arch.
    side("Rear quarter outer",[(.83,1.37,.88),(.82,1.95,.79),(.75,2.07,.64),
        (.82,1.72,.34),(.865,1.65,.48),(.875,1.55,.60),(.875,1.42,.67)],paint)
    side("Rear cargo trim",[(.65,1.44,.45),(.65,1.98,.46),(.65,1.94,.86),(.65,1.44,.87)],fabric)
    # Independent hinged door shell and window frame.
    for front_door in (True,False):
        name=("FRONT_" if front_door else "REAR_")+("LEFT" if s<0 else "RIGHT")
        a,b=(-.80,.225) if front_door else (.30,1.38)
        h=hinge(name,(s*.80,a,.70),[0,0,1],-s*65)
        bottom=[(.80,a,.43),(.84,b,.43)] if front_door else [
            (.80,a,.43),(.83,.94,.43),(.86,1.04,.50),(.875,1.13,.60),(.87,b,.68)]
        side(name+"_paint",bottom+[(.86,b,.88),(.86,a,.90)],paint,h,.035)
        side(name+"_inner",[(.78,a+.04,.47),(.78,b-.04,.55 if not front_door else .47),
            (.80,b-.04,.85),(.80,a+.04,.85)],fabric,h,.025)
        # Front window follows sloped windscreen; rear window follows roof.
        top_a=-.25 if front_door else a+.04
        top_b=b-.035 if front_door else 1.10
        frame=[(.86,a+.025,.915),(.86,b-.025,.915),(.665,top_b,1.405),(.665,top_a,1.405)]
        side(name+"_window",frame,glass,h,.008)
        for i in range(4):
            v=frame[i]; w=frame[(i+1)%4]
            rod(name+"_window_frame",(s*v[0],v[1],v[2]),(s*w[0],w[1],w[2]),.016,dark,h)
        ellipsoid(name+"_handle",(s*.87,b-.18,.84),(.045,.16,.035),paint,h)
        if front_door:
            rod("Mirror arm",(s*.84,a+.13,.93),(s*.95,a+.13,.94),.028,dark,h)
            ellipsoid("Mirror housing",(s*.99,a+.13,.97),(.23,.16,.13),paint,h)
            ellipsoid("Mirror glass",(s*.99,a+.215,.97),(.18,.016,.08),chrome,h)

# Rear liftgate with separate hinge and rear glass.
h=hinge("TRUNK",(0,1.32,1.37),[1,0,0],68)
surface("Liftgate window",[(-.60,1.34,1.36),(.60,1.34,1.36),
    (.73,1.94,.94),(-.73,1.94,.94)],glass,h,.018)
surface("Liftgate paint",[(-.73,1.94,.94),(.73,1.94,.94),
    (.75,2.13,.65),(-.75,2.13,.65)],paint,h,.04)
cube("Hatch spoiler",(0,1.40,1.37),(1.19,.23,.055),paint,h,.035)
rod("Rear wiper",(0,1.99,.96),(.38,1.86,1.04),.012,dark,h)
rod("Short roof antenna",(0,1.04,1.43),(0,1.12,1.53),.012,dark)

# Cabin detail: dashboard, four individual seats, wheel, console, cargo deck.
cube("Dashboard",(0,-.62,.91),(1.37,.35,.19),dark,bevel=.08)
cube("Centre console",(0,-.13,.52),(.23,.80,.22),dark,bevel=.04)
for y in (-.22,.78):
    for x in (-.36,.36):
        cube("Seat cushion",(x,y,.53),(.43,.50,.15),fabric,bevel=.07)
        back=cube("Seat back",(x,y+.20,.79),(.42,.16,.51),fabric,bevel=.07)
        ellipsoid("Headrest",(x,y+.22,1.10),(.23,.14,.18),fabric)
cube("Cargo floor",(0,1.52,.47),(1.24,.82,.07),fabric)
bpy.ops.mesh.primitive_torus_add(major_segments=28,minor_segments=8,
    location=(-.35,-.48,.97),rotation=(math.pi/2-.25,0,0),major_radius=.16,minor_radius=.021)
o=bpy.context.object; o.name="Steering wheel"; o.data.materials.append(dark); attach(o,root)

# Five-spoke alloy wheels with sidewall/rim/brake detail.
for s in (-1,1):
    for y in (front,rear):
        x=s*.765
        bpy.ops.mesh.primitive_torus_add(major_segments=40,minor_segments=12,
            location=(x,y,wheel_r),rotation=(0,math.pi/2,0),
            major_radius=.246,minor_radius=.069)
        o=bpy.context.object; o.name="Tyre"; o.scale.z=1.35
        o.data.materials.append(rubber); attach(o,root)
        cx=x+s*.073
        rod("Rim", (cx-s*.11,y,wheel_r),(cx,y,wheel_r),.223,silver,vertices=40)
        rod("Wheel inset",(cx,y,wheel_r),(cx+s*.003,y,wheel_r),.190,dark,vertices=36)
        for k in range(5):
            a=k*2*math.pi/5
            spoke=cube("Alloy spoke",(cx+s*.011,y+.107*math.sin(a),wheel_r+.107*math.cos(a)),
                (.033,.071,.204),silver,bevel=.013)
            spoke.rotation_euler.x=-a
        rod("Hub",(cx,y,wheel_r),(cx+s*.025,y,wheel_r),.067,silver,vertices=24)
        for k in range(5):
            a=k*2*math.pi/5
            rod("Lug nut",(cx+s*.024,y+.043*math.sin(a),wheel_r+.043*math.cos(a)),
                (cx+s*.032,y+.043*math.sin(a),wheel_r+.043*math.cos(a)),.009,chrome)

# Front grille: shield-shaped black mesh, not horizontal slats.
surface("Upper grille",[(-.47,-2.209,.715),(.47,-2.209,.715),
    (.34,-2.225,.56),(0,-2.23,.52),(-.34,-2.225,.56)],dark,thick=.009)
for i in range(-8,9):
    for j in range(3):
        x=i*.047; z=.565+j*.045
        if abs(x) > (.26+j*.08): continue
        pts=[(x+.022*math.cos(k*math.pi/3),-2.237,z+.020*math.sin(k*math.pi/3)) for k in range(6)]
        for k in range(3):
            rod("Mesh web",pts[k*2],pts[(k*2+1)%6],.003,dark,vertices=5)
        for k in (1,3,5):
            rod("Mesh web",pts[k],pts[(k+1)%6],.003,fabric,vertices=5)
surface("Lower intake",[(-.50,-2.216,.40),(.50,-2.216,.40),
    (.40,-2.216,.28),(-.40,-2.216,.28)],dark)
# Simplified wing badge made from chrome curves.
bpy.ops.mesh.primitive_torus_add(major_segments=24,minor_segments=8,
    location=(0,-2.251,.655),rotation=(math.pi/2,0,0),major_radius=.066,minor_radius=.006)
o=bpy.context.object; o.name="Badge oval"; o.scale.x=1.19; o.data.materials.append(chrome); attach(o,root)
for s in (-1,1):
    rod("Badge wing",(s*.064,-2.263,.678),(0,-2.263,.625),.006,chrome)

def light(name,points,mat):
    o=surface(name,points,mat,thick=.010)
    lights.setdefault(mat.name,[]).append(o.name)
    return o

for s in (-1,1):
    # Swept clear headlamp clusters and separate turn/position bulbs.
    pts=[(s*.43,-2.206,.65),(s*.73,-2.17,.64),(s*.84,-1.97,.79),(s*.62,-2.04,.78)]
    surface("Headlamp lens",pts,chrome,thick=.012)
    light("Headlight_"+str(s),[(s*.47,-2.218,.68),(s*.63,-2.195,.67),
        (s*.69,-2.14,.74),(s*.54,-2.19,.735)],head)
    light("Front position_"+str(s),[(s*.64,-2.198,.65),(s*.70,-2.18,.65),
        (s*.74,-2.14,.68),(s*.68,-2.16,.68)],park)
    light("Front turn_"+str(s),[(s*.72,-2.177,.67),(s*.80,-2.08,.72),
        (s*.81,-2.05,.75),(s*.74,-2.14,.72)],indicator)
    light("Side repeater_"+str(s),[(s*.881,-.94,.80),(s*.881,-.84,.80),
        (s*.881,-.84,.835),(s*.881,-.94,.835)],indicator)
    surface("Tail housing",[(s*.47,2.10,.69),(s*.76,2.07,.69),
        (s*.86,1.97,.87),(s*.55,2.06,.92)],dark)
    light("Rear position_"+str(s),[(s*.49,2.122,.72),(s*.72,2.102,.72),
        (s*.79,2.01,.85),(s*.56,2.09,.88)],tail)
    light("Rear turn_"+str(s),[(s*.72,2.105,.73),(s*.79,2.025,.79),
        (s*.80,2.02,.83),(s*.73,2.08,.79)],indicator)
    light("Plate light_"+str(s),[(s*.12,2.222,.49),(s*.24,2.222,.49),
        (s*.24,2.222,.51),(s*.12,2.222,.51)],number_light)

def text_mesh(name,body,loc,rotation,size,mat):
    bpy.ops.object.text_add(location=loc,rotation=rotation)
    o=bpy.context.object; o.name=name
    o.data.body=body; o.data.align_x="CENTER"; o.data.align_y="CENTER"
    o.data.size=size; o.data.materials.append(mat)
    bpy.ops.object.convert(target="MESH")
    return attach(bpy.context.object,root)

for sign in (-1,1):
    y=sign*2.224
    cube("UA plate",(0,y,.425),(.52,.014,.112),plate_white,bevel=.006)
    # Local +X points to viewer right at the front and the opposite at rear.
    d=-sign
    cube("UA band",(-.235*d,y+sign*.008,.425),(.05,.002,.108),blue,bevel=0)
    cube("Flag yellow",(-.235*d,y+sign*.010,.452),(.030,.002,.008),yellow,bevel=0)
    rotation=(math.pi/2,0,0 if sign<0 else math.pi)
    text_mesh("Plate CA5039IT","CA 5039 IT",(.023*d,y+sign*.009,.425),rotation,.071,dark)
    text_mesh("UA","UA",(-.235*d,y+sign*.011,.402),rotation,.019,plate_white)

# Export independent nodes in rest (closed, lights off) pose.
bpy.ops.object.select_all(action="DESELECT")
root.select_set(True)
for obj in root.children_recursive: obj.select_set(True)
bpy.context.view_layer.objects.active=root
bpy.ops.export_scene.gltf(filepath=str(OUT/"mazda_bk.glb"),export_format="GLB",
    use_selection=True,export_apply=True,export_extras=True,export_yup=True)
# Store pivots explicitly; Blender Z-up -> glTF Y-up is (x,z,-y).
for p in panels.values():
    x,y,z=p["pivot_blender_m"]; p["pivot_gltf_m"]=[x,z,-y]
    x,y,z=p["axis"]; p["axis_gltf"]=[x,z,-y]
meta={"model":"Mazda3 BK-inspired original procedural prototype",
      "panels":panels,"light_materials":lights,
      "light_controls":{"headlights":["HEADLIGHTS"],"parking":["PARKING_FRONT","PARKING_REAR"],
          "plate":["PLATE_LIGHT"],"hazards":["HAZARDS"]},
      "emission_on_rgb":{"HEADLIGHTS":[1,.92,.72],"PARKING_FRONT":[1,.86,.58],
          "PARKING_REAR":[1,.025,.012],"PLATE_LIGHT":[1,.96,.83],"HAZARDS":[1,.32,.008]},
      "door_transition_ms":450,"hazard_on_ms":500,"hazard_off_ms":500}
(OUT/"car_states.json").write_text(json.dumps(meta,indent=2),encoding="utf8")

# Studio preview, excluded from GLB.
floor_mat=material("Studio",(.025,.027,.033),.25,.34)
bpy.ops.mesh.primitive_plane_add(size=200,location=(0,0,-.002))
bpy.context.object.data.materials.append(floor_mat)
scene=bpy.context.scene
scene.world=bpy.data.worlds.new("Studio world"); scene.world.use_nodes=True
scene.world.node_tree.nodes["Background"].inputs[0].default_value=(.13,.15,.19,1)
scene.world.node_tree.nodes["Background"].inputs[1].default_value=.45
def aim(o,target):
    o.rotation_euler=(Vector(target)-o.location).to_track_quat("-Z","Y").to_euler()
def area(name,loc,energy,size):
    data=bpy.data.lights.new(name,"AREA"); data.energy=energy; data.shape="DISK"; data.size=size
    o=bpy.data.objects.new(name,data); scene.collection.objects.link(o); o.location=loc; aim(o,(0,0,.7))
area("Key",(1,-4,6),1600,5)
area("Fill",(-4,-1,3),1000,4)
area("Rim",(2,4,5),1800,3)
bpy.ops.object.camera_add(location=(6,-8,3.5))
cam=bpy.context.object; aim(cam,(0,0,.72)); cam.data.type="ORTHO"; cam.data.ortho_scale=5.7
scene.camera=cam
scene.render.engine="CYCLES"; scene.cycles.samples=24; scene.cycles.use_denoising=True
scene.render.resolution_x=1000; scene.render.resolution_y=680; scene.render.resolution_percentage=100
scene.render.image_settings.file_format="PNG"
bpy.ops.wm.save_as_mainfile(filepath=str(OUT/"mazda_bk.blend"))
scene.render.filepath=str(OUT/"preview_closed.png"); bpy.ops.render.render(write_still=True)
# Demonstrate a mixed state: left front, right rear and trunk, lights enabled.
for name in ("FRONT_LEFT","REAR_RIGHT","TRUNK"):
    p=panels[name]; o=bpy.data.objects[name]
    i=p["axis"].index(1)
    o.rotation_euler[i]=math.radians(p["open_degrees"])
for mat in (head,park,tail,number_light,indicator):
    mat.node_tree.nodes.get("Principled BSDF").inputs["Emission Strength"].default_value=2
cam.location=(6,8,3.9); aim(cam,(0,0,.75))
scene.render.filepath=str(OUT/"preview_mixed.png"); bpy.ops.render.render(write_still=True)
print("MODEL EXPORTED", OUT)
