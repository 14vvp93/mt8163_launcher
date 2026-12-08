'''Upgrade the existing Mazda V5 GLB without remeshing doors or body.
Uses its original light locations, adds faceted lamp inserts and separates left/right controls.
Usage: python3 upgrade_v7.py input.glb output.glb
'''
import sys,struct,json,math,copy
from pathlib import Path

def upgrade(source, output):
    raw=Path(source).read_bytes(); jl=struct.unpack_from('<I',raw,12)[0]; j=json.loads(raw[20:20+jl]); binary=bytearray(raw[28+jl:]); binary=binary[:j['buffers'][0]['byteLength']]
    def read(i):
        a=j['accessors'][i]; v=j['bufferViews'][a['bufferView']]; n={'SCALAR':1,'VEC2':2,'VEC3':3}[a['type']]; fmt={5126:'f',5125:'I',5123:'H'}[a['componentType']]; off=v.get('byteOffset',0)+a.get('byteOffset',0); size=struct.calcsize(fmt)*n
        return [x[0] if n==1 else x for x in struct.iter_unpack('<'+fmt*n,binary[off:off+a['count']*size])]
    def add(values,kind,ctype,target):
        fmt={5126:'f',5123:'H'}[ctype]; n={'SCALAR':1,'VEC3':3}[kind]; flat=values if n==1 else [v for row in values for v in row]
        while len(binary)%4:binary.append(0)
        off=len(binary); data=struct.pack('<'+fmt*len(flat),*flat);binary.extend(data)
        vi=len(j['bufferViews']);j['bufferViews'].append({'buffer':0,'byteOffset':off,'byteLength':len(data),'target':target})
        a={'bufferView':vi,'componentType':ctype,'count':len(values),'type':kind}
        if kind=='VEC3':a.update(min=[min(v[k] for v in values) for k in range(3)],max=[max(v[k] for v in values) for k in range(3)])
        j['accessors'].append(a);return len(j['accessors'])-1
    mats=j['materials']; names={m['name']:i for i,m in enumerate(mats)}
    def material(name,rgb,alpha=1,metal=.0,rough=.22):
        m={'name':name,'doubleSided':True,'pbrMetallicRoughness':{'baseColorFactor':[*rgb,alpha],'metallicFactor':metal,'roughnessFactor':rough}}
        if alpha<1:m['alphaMode']='BLEND'
        names[name]=len(mats);mats.append(m);return names[name]
    # 32S digital approximation; factory mica paint is angle-dependent, not a single RGB value.
    mats[names['carpaint']]['pbrMetallicRoughness'].update(baseColorFactor=[.155,.151,.137,1],metallicFactor=.76,roughnessFactor=.24)
    mats[names['carpaint']]['extensions']['KHR_materials_clearcoat'].update(clearcoatFactor=.94,clearcoatRoughnessFactor=.105)
    mats[names['carpaint']]['extras']={'paint_code':'32S','paint_name':'Galaxy Gray Mica','digital_match':'approximate'}
    # Lower clear-lens opacity so the reflectors underneath remain visible.
    mats[names['clearglass']]['pbrMetallicRoughness']['baseColorFactor']=[.73,.78,.83,.09]
    for name,rgb in [('TURN_LEFT',[.60,.16,.009]),('TURN_RIGHT',[.60,.16,.009]),('HIGH_BEAM',[.61,.65,.70]),('FOG_FRONT',[.58,.60,.62]),('FOG_REAR',[.46,.009,.012])]:material(name,rgb)
    ring=material('Lamp fluted reflector',[.58,.61,.64],1,.86,.24)
    groups={j['nodes'][i]['name']:j['nodes'][i] for i in j['nodes'][0]['children']}
    # Split the original amber geometry by physical side (negative Z is left).
    for g in groups.values():
        for ni in g['children']:
            node=j['nodes'][ni]; mesh=j['meshes'][node['mesh']]; result=[]
            for p in mesh['primitives']:
                if p['material']!=names['HAZARDS']:result.append(p);continue
                pos=read(p['attributes']['POSITION']);idx=read(p['indices']); parts=[[],[]]
                for k in range(0,len(idx),3):
                    face=idx[k:k+3];side=sum(pos[i][2]+g['translation'][2] for i in face)<0;parts[0 if side else 1].extend(face)
                for side,ix in zip(['TURN_LEFT','TURN_RIGHT'],parts):
                    if ix:result.append(dict(p,material=names[side],indices=add(ix,'SCALAR',5123,34963)))
            mesh['primitives']=result
    # Curved, faceted optical insert. Normal points out of the lamp; shallow convex surface with concentric flutes.
    def lens(group,name,mat,center,normal,ru,rv,depth=.006,segments=40):
        g=groups[group]; pivot=g['translation']; cx,cy,cz=[center[i]-pivot[i] for i in range(3)]; nx,ny,nz=normal; length=math.sqrt(nx*nx+ny*ny+nz*nz);nx/=length;ny/=length;nz/=length
        # horizontal tangent in XZ, vertical tangent approximately +Y
        ux,uy,uz=-nz,0,nx; ul=math.hypot(ux,uz);ux/=ul;uz/=ul
        vx,vy,vz=ny*uz, nz*ux-nx*uz,-ny*ux
        if vy<0:vx,vy,vz=-vx,-vy,-vz
        def pos(r,a,h):return (cx+ux*ru*r*math.cos(a)+vx*rv*r*math.sin(a)+nx*h,cy+uy*ru*r*math.cos(a)+vy*rv*r*math.sin(a)+ny*h,cz+uz*ru*r*math.cos(a)+vz*rv*r*math.sin(a)+nz*h)
        vs=[pos(0,0,depth)];ns=[(nx,ny,nz)]; ix=[]; rings=[.26,.52,.78,1.0]
        for r in rings:
            for k in range(segments):
                a=2*math.pi*k/segments;h=depth*(1-r*r)+.0008*math.cos(10*a)*r;vs.append(pos(r,a,h));ns.append((nx,ny,nz))
        for k in range(segments):ix.extend((0,1+k,1+(k+1)%segments))
        for q in range(len(rings)-1):
            for k in range(segments):
                a=1+q*segments+k;b=1+q*segments+(k+1)%segments;c=a+segments;d=b+segments;ix.extend((a,c,b,b,c,d))
        # Orient winding to match outward normal (both sides are rendered, but shader uses gl_FrontFacing).
        a,b,c=[vs[i] for i in ix[:3]]; ab=[b[i]-a[i] for i in range(3)];ac=[c[i]-a[i] for i in range(3)];cross=[ab[1]*ac[2]-ab[2]*ac[1],ab[2]*ac[0]-ab[0]*ac[2],ab[0]*ac[1]-ab[1]*ac[0]]
        if sum(cross[i]*[nx,ny,nz][i] for i in range(3))<0:
            for k in range(0,len(ix),3):ix[k+1],ix[k+2]=ix[k+2],ix[k+1]
        p={'attributes':{'POSITION':add(vs,'VEC3',5126,34962),'NORMAL':add(ns,'VEC3',5126,34962)},'indices':add(ix,'SCALAR',5123,34963),'material':names[mat],'mode':4}
        mi=len(j['meshes']);j['meshes'].append({'name':name,'primitives':[p]});ni=len(j['nodes']);j['nodes'].append({'name':name,'mesh':mi});g['children'].append(ni)
    for s,side in [(-1,'LEFT'),(1,'RIGHT')]:
        # Existing chrome bowls: inner high beam, middle low beam, outer amber indicator.
        lens('BODY','High beam '+side,'HIGH_BEAM',(1.879,.712,s*.487),(1,.04,s*.12),.043,.042)
        lens('BODY','Front position '+side,'PARKING_FRONT',(1.899,.746,s*.486),(1,.03,s*.12),.010,.010,.002,24)
        lens('BODY','Front indicator '+side,'TURN_'+side,(1.781,.741,s*.711),(.80,.04,s*.60),.044,.040,.005)
        lens('BODY','Fender repeater '+side,'TURN_'+side,(.961,.765,s*.835),(0,0,s),.030,.017,.003)
        lens('BODY','Fog lamp '+side,'FOG_FRONT',(2.013,.381,s*.591),(1,.02,s*.13),.031,.024,.003)
    # On this model left hatch section is negative Z. Right remains clear, independent of rear fog.
    lens('TRUNK','Left hatch rear fog','FOG_REAR',(-2.016,.826,-.503),(-1,.02,-.10),.043,.043,.004)
    j['asset']['extras']['modifications']+=' V7: 32S Galaxy Gray approximation, separate left/right indicators, fender repeaters, high beam, front fog and left hatch rear fog optical inserts.'
    while len(binary)%4:binary.append(0)
    j['buffers'][0]['byteLength']=len(binary);js=json.dumps(j,separators=(',',':')).encode();js+=b' '*((-len(js))%4)
    result=struct.pack('<4sII',b'glTF',2,28+len(js)+len(binary))+struct.pack('<I4s',len(js),b'JSON')+js+struct.pack('<I4s',len(binary),b'BIN\0')+binary
    Path(output).write_bytes(result)
    print('V7 GLB',len(result),'bytes;',sum(j['accessors'][p['indices']]['count']//3 for m in j['meshes'] for p in m['primitives']),'triangles')

if __name__=='__main__':upgrade(sys.argv[1],sys.argv[2])
