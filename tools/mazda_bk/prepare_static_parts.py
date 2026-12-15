"""Prepare invariant wheel partitions and optical meshes on the build host."""
import struct

WHEEL_MATERIALS = {"tire", "material", "chrome", "brakedisk"}

def f32(x):
    return struct.unpack("<f", struct.pack("<f", x))[0]

def wheel_id(p):
    return (2 if p[0] < 0 else 0) + (1 if p[2] < 0 else 0)

def mesh_data(doc, read, p):
    pos = read(p["attributes"]["POSITION"], "VEC3")
    normal = read(p["attributes"]["NORMAL"], "VEC3")
    ids = read(p["indices"], "SCALAR")
    if len(pos)!=len(normal) or not ids or len(ids)%3 or min(ids)<0 or max(ids)>=len(pos):
        raise ValueError("Invalid geometry")
    return pos,normal,ids

def add_mesh(doc, append, name, material, pos, normal, ids, uv=None):
    if not ids or len(ids)%3 or len(pos)!=len(normal) or len(pos)>65535 or min(ids)<0 or max(ids)>=len(pos):
        raise ValueError("Invalid prepared mesh "+name)
    attrs = {"POSITION":append(pos,"VEC3"),"NORMAL":append(normal,"VEC3")}
    if uv is not None:
        if len(uv)!=len(pos):
            raise ValueError("Invalid UVs")
        attrs["TEXCOORD_0"] = append(uv,"VEC2")
    p = {"attributes":attrs,"indices":append(ids,"SCALAR"),"material":material,"mode":4}
    doc["meshes"].append({"name":name,"primitives":[p]})
    return len(doc["meshes"])-1

def prepare_wheels(doc, read, append):
    nodes,meshes,materials = doc["nodes"],doc["meshes"],doc["materials"]
    body = next(nodes[i] for i in nodes[0]["children"] if nodes[i]["name"]=="BODY")
    tire = next(m for m in meshes if m.get("name")=="BODY merged tire 0")
    points = read(tire["primitives"][0]["attributes"]["POSITION"],"VEC3")
    centers = []
    for i in range(4):
        pts = [p for p in points if wheel_id(p)==i]
        if not pts:
            raise ValueError("Missing wheel")
        centers.append([f32(f32(min(p[k] for p in pts)+max(p[k] for p in pts))*.5) for k in range(3)])
    doc.setdefault("extras",{})["wheelCenters"] = centers
    total = 0
    for child_id in body["children"]:
        child = nodes[child_id]
        mesh = meshes[child["mesh"]]
        primitives = mesh["primitives"]
        if not any(materials[p["material"]]["name"] in WHEEL_MATERIALS for p in primitives):
            continue
        if len(primitives)!=1:
            raise ValueError("Unexpected wheel primitive layout")
        p = primitives[0]
        name = materials[p["material"]]["name"]
        pos,normal,ids = mesh_data(doc,read,p)
        buckets = [[] for _ in range(5)]
        limit = f32(.37 if name=="tire" else .285)
        for j in range(0,len(ids),3):
            tri = ids[j:j+3]
            w = wheel_id(pos[tri[0]])
            center = centers[w]
            match = True
            for i in tri:
                dx,dy,dz = [f32(pos[i][k]-center[k]) for k in range(3)]
                if f32(f32(dx*dx)+f32(dy*dy))>f32(limit*limit) or abs(dz)>f32(.21):
                    match = False
                    break
            buckets[w if match else 4].extend(tri)
        if sum(map(len,buckets))!=len(ids):
            raise ValueError("Wheel partition lost triangles")
        result = []
        for dest,bucket in enumerate(buckets):
            if not bucket:
                result.append(-1)
                continue
            pivot = body["translation"] if dest==4 else centers[dest]
            remap,pp,nn,ii = {},[],[],[]
            for i in bucket:
                if i not in remap:
                    remap[i] = len(pp)
                    pp.append(tuple(f32(pos[i][k]-pivot[k]) for k in range(3)))
                    nn.append(normal[i])
                ii.append(remap[i])
            result.append(add_mesh(doc,append,"PREPARED "+mesh["name"]+" "+str(dest),
                                   p["material"],pp,nn,ii))
        child.setdefault("extras",{})["wheelMeshes"] = result
        total += len(ids)//3
    if total<=0:
        raise ValueError("No wheel partitions")
    return total

def region(p,pivot):
    x,z = f32(p[0]+pivot[0]),f32(p[2]+pivot[2])
    return (0 if x>f32(1.45) else 2 if x<f32(-1.45) else 4)+(0 if z<0 else 1)

def axes(r):
    side = -1 if r%2==0 else 1
    end = r//2
    nx = f32(.90 if end==0 else -.90 if end==1 else 0)
    nz = f32(side if end==2 else side*f32(.4358899))
    return nx,nz,-nz,nx

def bounds(pos,ids,pivot,mirror):
    result = {}
    for i in ids:
        x,y,z = pos[i]
        if mirror:
            z = -z
        r = region((x,y,z),pivot)
        nx,nz,tx,tz = axes(r)
        u = f32(f32(tx*x)+f32(tz*z))
        d = f32(f32(nx*x)+f32(nz*z))
        if r not in result:
            result[r] = [u,y,u,y,d]
        else:
            a = result[r]
            a[:] = [min(a[0],u),min(a[1],y),max(a[2],u),max(a[3],y),max(a[4],d)]
    return {r:a for r,a in result.items() if f32(a[2]-a[0])>f32(.002) and f32(a[3]-a[1])>f32(.002)}

def prepare_halos(doc, read, append, lights):
    nodes,meshes,materials = doc["nodes"],doc["meshes"],doc["materials"]
    count = 0
    for group_id in nodes[0]["children"]:
        group = nodes[group_id]
        combined = {}
        for child_id in group["children"]:
            for p in meshes[nodes[child_id]["mesh"]]["primitives"]:
                name = materials[p["material"]]["name"]
                if name not in lights or name=="PLATE_LIGHT":
                    continue
                pos,normal,ids = mesh_data(doc,read,p)
                variants = [(name,False)]
                if group["name"]=="TRUNK" and name=="FOG_REAR":
                    variants.append(("REVERSE",True))
                for lamp,mirror in variants:
                    b = combined.setdefault(lamp,{})
                    for r,a in bounds(pos,ids,group["translation"],mirror).items():
                        if r not in b:
                            b[r] = a
                        else:
                            c = b[r]
                            c[:] = [min(c[0],a[0]),min(c[1],a[1]),max(c[2],a[2]),max(c[3],a[3]),max(c[4],a[4])]
        halo_ids,indicators = [],[]
        for lamp,sections in combined.items():
            if not sections:
                continue
            pp,nn,uv,ii = [],[],[],[]
            for r,a in sorted(sections.items()):
                nx,nz,tx,tz = axes(r)
                u = f32(f32(a[0]+a[2])*.5)
                y = f32(f32(a[1]+a[3])*.5)
                w = max(f32(.035),min(f32(.24),f32(f32(a[2]-a[0])*f32(1.35))))
                h = max(f32(.032),min(f32(.18),f32(f32(a[3]-a[1])*f32(1.35))))
                if lamp in {"TURN_LEFT","TURN_RIGHT","HAZARDS"}:
                    w,h = f32(w*f32(1.18)),f32(h*f32(1.12))
                d = f32(a[4]+f32(.022))
                if lamp in {"TURN_LEFT","TURN_RIGHT","HAZARDS"}:
                    indicators.append({"lamp":lamp,"local":[f32(f32(nx*d)+f32(tx*u)),y,f32(f32(nz*d)+f32(tz*u)),1]})
                first = len(pp)
                for k in range(4):
                    uu,vv = k%2,0 if k<2 else 1
                    t = f32(u+f32((2*uu-1)*w))
                    pp.append((f32(f32(nx*d)+f32(tx*t)),f32(y+f32((2*vv-1)*h)),f32(f32(nz*d)+f32(tz*t))))
                    nn.append((nx,0,nz))
                    uv.append((uu,vv))
                ii.extend((first,first+1,first+2,first+2,first+1,first+3))
            mat = len(materials)
            materials.append({"name":lamp+"_HALO","alphaMode":"BLEND"})
            halo_ids.append(add_mesh(doc,append,"PREPARED "+group["name"]+" "+lamp+"_HALO",mat,pp,nn,ii,uv))
            count += len(ii)//3
        group.setdefault("extras",{}).update(haloMeshes=halo_ids,indicatorSources=indicators)
    if not count:
        raise ValueError("No optical meshes")
    return count

def prepare_static_parts(doc, read, append, lights):
    wheels = prepare_wheels(doc,read,append)
    halos = prepare_halos(doc,read,append,lights)
    print(f"Mazda prepared: {wheels} wheel/trim triangles; {halos} halo triangles")
