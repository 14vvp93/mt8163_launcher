#!/usr/bin/env python3
"""Build-time home-screen LOD; preserve the original GLB meshes for the editor."""
import collections
import json
import math
from prepare_static_parts import prepare_static_parts
import struct
import sys
from pathlib import Path

CELL = 0.015  # metres; about 1.7 pixels at the home camera scale
COS_LIMIT = 0.975
MATERIALS = {"carpaint", "black", "mattemetal", "chrome"}

def cross(a, b, c):
    u = tuple(b[i] - a[i] for i in range(3))
    v = tuple(c[i] - a[i] for i in range(3))
    return (u[1]*v[2]-u[2]*v[1], u[2]*v[0]-u[0]*v[2], u[0]*v[1]-u[1]*v[0])

def dot(a, b):
    return sum(x*y for x,y in zip(a,b))

def simplify(pos, normals, ids):
    # Keep open boundaries and seams; cluster nearby vertices with similar normals.
    edges = collections.Counter()
    parents = list(range(len(pos)))

    def root(i):
        while parents[i]!=i:
            parents[i] = parents[parents[i]]
            i = parents[i]
        return i

    for a,b,c in zip(ids[::3],ids[1::3],ids[2::3]):
        for u,v in ((a,b),(b,c),(c,a)):
            edges[min(u,v),max(u,v)] += 1
            parents[root(u)] = root(v)
    locked = {v for e,count in edges.items() if count != 2 for v in e}
    cells = collections.defaultdict(list)
    remap = list(range(len(pos)))
    for i,p in enumerate(pos):
        if i in locked:
            continue
        key = (root(i),)+tuple(math.floor(x/CELL) for x in p)
        n = normals[i]
        for j in cells[key]:
            d2 = sum((a-b)**2 for a,b in zip(p,pos[j]))
            if d2 <= CELL**2 and dot(n,normals[j]) >= COS_LIMIT*math.sqrt(dot(n,n)*dot(normals[j],normals[j])):
                remap[i] = j
                break
        else:
            cells[key].append(i)

    # Undo clusters on triangles whose orientation would flip. Collapsed
    # triangles are expected and removed; surviving triangles retain winding.
    triangles = list(zip(ids[::3],ids[1::3],ids[2::3]))
    while True:
        restore = set()
        for a,b,c in triangles:
            x,y,z = remap[a],remap[b],remap[c]
            if len({x,y,z}) != 3 or (a,b,c)==(x,y,z):
                continue
            old = cross(pos[a],pos[b],pos[c])
            new = cross(pos[x],pos[y],pos[z])
            if dot(old,old)>1e-20 and dot(old,new)<=0:
                restore.update(i for i in (a,b,c) if remap[i]!=i)
        if not restore:
            break
        for i in restore:
            remap[i] = i

    out = []
    seen = set()
    for a,b,c in triangles:
        a,b,c = remap[a],remap[b],remap[c]
        if len({a,b,c}) != 3:
            continue
        key = min((a,b,c),(b,c,a),(c,a,b))
        if key in seen:
            continue
        seen.add(key)
        out.extend((a,b,c))
    if not out or len(out) > len(ids)*0.90:
        return pos,normals,ids
    used = sorted(set(out))
    mapping = {old:new for new,old in enumerate(used)}
    return [pos[i] for i in used],[normals[i] for i in used],[mapping[i] for i in out]

def prepare(source, output, settings):
    raw = source.read_bytes()
    magic,version,total,jlen,jtag = struct.unpack_from("<5I",raw)
    if (magic,version,total,jtag)!=(0x46546c67,2,len(raw),0x4e4f534a):
        raise ValueError("Invalid source GLB")
    doc = json.loads(raw[20:20+jlen])
    blen,btag = struct.unpack_from("<2I",raw,20+jlen)
    if btag!=0x004e4942 or 28+jlen+blen!=len(raw):
        raise ValueError("Invalid binary chunk")
    binary = bytearray(raw[28+jlen:])
    accessors = doc["accessors"]
    views = doc["bufferViews"]
    meshes = doc["meshes"]
    nodes = doc["nodes"]

    def read(i,kind):
        a = accessors[i]
        v = views[a["bufferView"]]
        fmt = {5123:"H",5125:"I",5126:"f"}[a["componentType"]]
        width = {"SCALAR":1,"VEC2":2,"VEC3":3}[a["type"]]
        if a["type"]!=kind or v.get("buffer",0)!=0 or "sparse" in a:
            raise ValueError("Unsupported accessor")
        fmt = "<"+fmt*width
        stride = struct.calcsize(fmt)
        if v.get("byteStride",stride)!=stride:
            raise ValueError("Unexpected accessor stride")
        off = v.get("byteOffset",0)+a.get("byteOffset",0)
        end = off+stride*a["count"]
        if end>len(binary):
            raise ValueError("Accessor outside GLB")
        return [x[0] if width==1 else x for x in struct.iter_unpack(fmt,binary[off:end])]

    def append(values,typ):
        while len(binary)%4:
            binary.append(0)
        off = len(binary)
        if typ=="SCALAR":
            payload = struct.pack("<"+"H"*len(values),*values)
        else:
            payload = b"".join(struct.pack("<"+("2f" if typ=="VEC2" else "3f"),*x) for x in values)
        binary.extend(payload)
        views.append({"buffer":0,"byteOffset":off,"byteLength":len(payload),
                      "target":34963 if typ=="SCALAR" else 34962})
        a = {"bufferView":len(views)-1,"componentType":5123 if typ=="SCALAR" else 5126,
             "count":len(values),"type":typ}
        if typ!="SCALAR":
            width = 2 if typ=="VEC2" else 3
            a.update(min=[min(v[i] for v in values) for i in range(width)],
                     max=[max(v[i] for v in values) for i in range(width)])
        else:
            a.update(min=[min(values)],max=[max(values)])
        accessors.append(a)
        return len(accessors)-1

    before = after = merged = 0
    for group_id in nodes[0]["children"]:
        group = nodes[group_id]
        candidates = collections.defaultdict(list)
        for child_id in group["children"]:
            node = nodes[child_id]
            mesh = meshes[node["mesh"]]
            if len(mesh["primitives"])!=1:
                continue
            p = mesh["primitives"][0]
            name = doc["materials"][p["material"]].get("name","")
            n = accessors[p["indices"]]["count"]//3
            before += n
            after += n
            # Leave all lights, glass, textures, original seat tagging and
            # BODY wheel partition input completely untouched.
            allowed = name in MATERIALS or name.startswith("Door card -") or name.startswith("Cargo ")
            if (not allowed or (group["name"]=="BODY" and name=="chrome")
                    or set(p["attributes"])!={"POSITION","NORMAL"}
                    or doc["materials"][p["material"]].get("alphaMode","OPAQUE")!="OPAQUE"
                    or p.get("mode",4)!=4 or n<800):
                continue
            pos = read(p["attributes"]["POSITION"],"VEC3")
            normals = read(p["attributes"]["NORMAL"],"VEC3")
            ids = read(p["indices"],"SCALAR")
            if len(pos)!=len(normals) or len(ids)%3 or not ids or min(ids)<0 or max(ids)>=len(pos):
                raise ValueError("Invalid LOD mesh")
            pp,nn,ii = simplify(pos,normals,ids)
            candidates[p["material"]].append((child_id,pp,nn,ii,len(ii)<len(ids)))
            after -= (len(ids)-len(ii))//3

        # Batch only matching opaque material within the SAME moving group.
        # 16-bit indices stay valid; the original meshes remain in place.
        for mat,items in candidates.items():
            batches = []
            batch = []
            count = 0
            for item in items:
                if batch and count+len(item[1])>65535:
                    batches.append(batch)
                    batch,count = [],0
                batch.append(item)
                count += len(item[1])
            if batch:
                batches.append(batch)
            for batch in batches:
                if len(batch)==1 and not batch[0][4]:
                    continue
                pos,normals,ids = [],[],[]
                for child,pp,nn,ii,_ in batch:
                    ids.extend(i+len(pos) for i in ii)
                    pos.extend(pp)
                    normals.extend(nn)
                if not ids or len(ids)%3 or len(pos)!=len(normals) or len(pos)>65535 or min(ids)<0 or max(ids)>=len(pos):
                    raise ValueError("LOD index overflow")
                primitive = {"attributes":{"POSITION":append(pos,"VEC3"),
                                            "NORMAL":append(normals,"VEC3")},
                             "indices":append(ids,"SCALAR"),"material":mat,"mode":4}
                meshes.append({"name":"HOME LOD "+group["name"],"primitives":[primitive]})
                for i,(child,*_) in enumerate(batch):
                    nodes[child].setdefault("extras",{})["homeMesh"] = len(meshes)-1 if i==0 else -1
                merged += len(batch)-1

    if not 0 < after <= before:
        raise ValueError("Invalid LOD triangle totals")
    doc.setdefault("extras",{})["homeLOD"] = {"originalTriangles":before,"homeTriangles":after,"mergedDraws":merged}
    prepare_static_parts(doc,read,append,json.loads(settings.read_text(encoding="utf-8"))["lights"])
    doc["buffers"][0]["byteLength"] = len(binary)
    js = json.dumps(doc,separators=(",",":"),ensure_ascii=True).encode("utf-8")
    js += b" "*(-len(js)%4)
    binary.extend(b"\0"*(-len(binary)%4))
    total = 28+len(js)+len(binary)
    output.write_bytes(struct.pack("<5I",magic,2,total,len(js),jtag)+js+
                       struct.pack("<2I",len(binary),btag)+binary)
    print(f"Mazda LOD: {before} -> {after} source triangles; {merged} merged draw calls")

if __name__=="__main__":
    prepare(Path(sys.argv[1]),Path(sys.argv[2]),Path(sys.argv[3]))
