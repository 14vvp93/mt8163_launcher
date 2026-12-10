precision mediump float;
varying mediump vec3 vNormal;
varying mediump vec3 vPos;
varying mediump vec2 vUv;
varying mediump vec3 vLocal;
uniform vec4 uColor;
uniform vec3 uGlow;
uniform float uMetal;
uniform float uRough;
uniform vec2 uCoat;
uniform sampler2D uTexture;
uniform sampler2D uStudio;
uniform float uTextured;
uniform float uHalo;
uniform float uOptics;
uniform int uIndicatorCount;
uniform vec4 uIndicatorPoints[6];
uniform float uBodyPaint;
uniform float uWindowGlass;
uniform float uGroundShadow;
uniform vec4 uShadowWheels;
uniform float uCabin;
uniform float uCabinLight;
uniform float uNeonLevel;
uniform float uReflection;
uniform sampler2D uCity;

vec2 studioUv(vec3 dir) {
    return vec2(atan(dir.z,dir.x)*0.15915494+0.5,
                acos(clamp(dir.y,-1.0,1.0))*0.31830989);
}

vec3 studio(vec2 uv,float rough) {
    vec3 rgb=texture2D(uStudio,uv,rough*2.6).rgb;
    vec3 linear=rgb*rgb;
    return mix(linear,vec3(dot(linear,vec3(0.2126,0.7152,0.0722))),0.18)*1.18;
}

// High-contrast dark studio. Rectangular reflected softboxes follow the
// actual surface normals. No grey ambient texture is used for paint or glass.
// A long roof light and two side strips give crisp highlights on curved panels.
float softbox(vec3 ray,vec3 center,vec3 across,float width,float height,float feather) {
    float f=dot(ray,center);
    if(f<0.02) return 0.0;
    float x=abs(dot(ray,across));
    float y=abs(dot(ray,cross(center,across)));
    return (1.0-smoothstep(width*f,(width+feather)*f,x))*
           (1.0-smoothstep(height*f,(height+feather)*f,y));
}
float glossStrips(vec3 ray,float feather) {
    float roof=softbox(ray,vec3(0.0,0.83205,-0.55470),vec3(1.0,0.0,0.0),
                       1.35,0.075,feather);
    float left=softbox(ray,vec3(-0.94072,0.33866,0.0),vec3(0.0,0.0,1.0),
                       1.10,0.065,feather);
    float right=softbox(ray,vec3(0.94072,0.33866,0.0),vec3(0.0,0.0,1.0),
                        1.10,0.065,feather);
    float front=softbox(ray,vec3(0.0,0.6,0.8),vec3(1.0,0.0,0.0),
                        0.95,0.10,feather*1.6);
    return max(max(roof,left),max(right*0.80,front*0.72));
}

// The actual stage ring lies on the ground, not on the roof or the windows.
// Use a reflected ray/plane intersection, plus one subdued distant horizon.
vec3 neonReflection(vec3 pos,vec3 n,vec3 ray,float edge,float glass) {
    float down=-ray.y;
    float ringLight=0.0;
    if(down>0.035) {
        float t=max(pos.y,0.0)/down;
        if(t<8.0) {
            vec2 hit=(pos.xz+ray.xz*t)/vec2(2.34,3.15);
            float ring=abs(length(hit)-1.0);
            ringLight=(0.43*(1.0-smoothstep(0.018,0.09,ring))+
                       0.10*(1.0-smoothstep(0.06,0.26,ring)))*
                       smoothstep(0.035,0.12,down)*(1.0-smoothstep(6.0,8.0,t));
        }
    }
    float horizon=0.12*(1.0-smoothstep(0.022,0.09,abs(ray.y+0.025)));
    horizon*=smoothstep(0.15,0.55,-ray.z);
    float bounce=(1.0-smoothstep(0.18,0.85,pos.y))*0.024*max(-n.y,0.0);
    float strength=(ringLight+horizon+bounce*(1.0-glass))*mix(0.40,0.86,edge);
    return vec3(1.0,0.035,0.048)*strength*mix(0.78,0.56,glass);
}

// The picture is a rear-facing panorama, NOT a 360-degree environment.
// Project the reflected direction onto that rear plane; no repeated towers
// or wrap seam on the front-facing surfaces. The studio map fills other rays.
vec3 cityReflection(vec3 ray,float edge,float glass) {
    float back=-ray.z;
    if(back<0.08 || ray.y< -0.10 || ray.y>0.45) return vec3(0.0);
    float u=0.5+0.42*ray.x/max(back,0.15);
    float t=0.96-(ray.y+0.03)*2.35;
    if(u<=0.0||u>=1.0||t<=0.0||t>=1.0) return vec3(0.0);
    float fade=smoothstep(0.08,0.32,back)*
        smoothstep(0.0,0.09,u)*(1.0-smoothstep(0.91,1.0,u))*
        smoothstep(0.0,0.08,t)*(1.0-smoothstep(0.88,1.0,t));
    vec3 rgb=texture2D(uCity,vec2(u,t),mix(1.65,0.70,glass)).rgb;
    vec3 light=rgb*rgb;
    float lum=dot(light,vec3(0.2126,0.7152,0.0722));
    light=mix(light,vec3(lum),mix(0.24,0.55,glass));
    float bright=smoothstep(0.025,0.32,max(light.r,max(light.g,light.b)));
    return light*bright*fade*mix(0.21,0.30,glass)*mix(0.38,1.0,edge);
}

// Nearby paint/glass only: weak amber reflection follows the actual
// animated indicator position, and is zero on the off phase.
vec3 indicatorSpill(vec3 pos,vec3 n,vec3 ray,float glass) {
    float energy=0.0;
    for(int i=0;i<6;i++) {
        if(i>=uIndicatorCount) break;
        vec3 d=uIndicatorPoints[i].xyz-pos;
        float r2=dot(d,d);
        if(r2<0.36 && r2>0.0001) {
            vec3 l=d*inversesqrt(r2);
            float range=1.0-smoothstep(0.025,0.36,r2);
            float spec=max(dot(ray,l),0.0);
            float s2=spec*spec;
            float glossy=s2*s2*s2;
            energy+=range*(0.035*max(dot(n,l),0.0)*(1.0-glass)+0.085*glossy);
        }
    }
    return vec3(1.0,0.27,0.018)*min(0.12,energy)*mix(1.0,0.68,glass);
}

void main() {
    if (uReflection > 0.5) {
        // Real inverted geometry, visible only near ground contact. No fake
        // full-height compressed duplicate, and no striped colour overlay.
        float h=max(0.0,vPos.y);
        float r2=dot(vPos.xz/vec2(2.38,3.25),vPos.xz/vec2(2.38,3.25));
        float fade=(1.0-smoothstep(0.045,0.48,h))*
                   (1.0-smoothstep(0.64,1.0,r2));
        if(fade<0.008) discard;
        vec3 n=normalize(vNormal);
        float key=max(0.0,dot(n,vec3(-0.35,0.80,0.48)));
        vec3 col=sqrt(max(uColor.rgb,vec3(0.0)))*(0.45+0.32*key);
        col+=vec3(0.11,0.014,0.018)*uBodyPaint*uNeonLevel*abs(n.z);
        col+=min(uGlow,vec3(1.0))*0.40;
        float alpha=0.27*fade;
        gl_FragColor=vec4(clamp(col,0.0,1.0)*alpha,alpha);
        return;
    }
    if (uGroundShadow > 0.5) {
        vec2 p=vUv*2.0-1.0;
        vec2 local=p*vec2(2.48,1.18);
        float radius=length(p*vec2(0.96,1.05));
        float body=1.0-smoothstep(0.24,0.94,radius);
        // Nearest axle and side give all four tire contact patches in one pass.
        float dx=min(abs(local.x-uShadowWheels.x),abs(local.x-uShadowWheels.y));
        float dz=min(abs(local.y-uShadowWheels.z),abs(local.y-uShadowWheels.w));
        vec2 tire=vec2(dx/0.34,dz/0.23);
        float contact=1.0-smoothstep(0.16,1.0,dot(tire,tire));
        float edgeFade=(1.0-smoothstep(0.85,1.0,abs(p.x)))*
                       (1.0-smoothstep(0.88,1.0,abs(p.y)));
        float alpha=(1.0-(1.0-0.56*body)*(1.0-0.52*contact))*edgeFade;
        gl_FragColor=vec4(0.0,0.0,0.0,alpha);
        return;
    }
    if (uHalo > 0.5) {
        float peak=max(uGlow.r,max(uGlow.g,uGlow.b));
        if(peak<0.001) discard;
        vec3 view=normalize(vec3(0.0,0.6555,7.0));
        float facing=max(dot(normalize(vNormal),view),0.0);
        // A lamp facing away is not a glow source visible through the body.
        float visible=smoothstep(0.02,0.40,facing);
        if(visible<0.001) discard;
        vec2 p=vUv*2.0-1.0;
        float r2=dot(p,p);
        float fade=1.0-smoothstep(0.48,1.0,r2);
        float strength=1.0-exp(-peak*0.22);
        float high=smoothstep(3.0,10.0,peak);
        float core=0.68*exp(-r2*20.0);
        float bloom=mix(0.09,0.24,high)*exp(-r2*4.5);
        float streak=mix(0.035,0.16,high)*exp(-abs(p.y)*30.0-abs(p.x)*4.0);
        vec3 hue=uGlow/peak;
        bool amber=hue.g>0.1&&hue.g<0.6&&hue.b<0.08;
        vec3 tint=pow(hue,vec3(amber?0.68:0.4545));
        // A small soft gold flare, not a white flash across the car.
        if(amber) streak+=0.09*exp(-abs(p.y)*18.0-abs(p.x)*3.2);
        float alpha=min(0.94,(core+bloom+streak)*fade*strength*visible);
        gl_FragColor=vec4(tint,alpha);
        return;
    }
    vec4 c = uColor;
    if (uTextured > 0.5) {
        vec4 tex = texture2D(uTexture, vUv);
        c *= vec4(tex.rgb * tex.rgb, tex.a);
    }
    // The original V8 seats are tagged by their connected mesh components
    // in UV.x. The dashboard and its new end caps use exactly the same black.
    if(uCabin>0.5 && uCabin<1.5) {
        c.rgb=vec3(0.0085,0.009,0.0095);
        if(vUv.x>0.5) {
            vec3 cell=abs(fract(vLocal*42.0)-0.5);
            float weave=1.0+0.16*(cell.x+cell.y+cell.z-0.75);
            c.rgb=vec3(0.009,0.011,0.019)*weave;
        }
    } else if(uCabin>4.5) {
        // Black door cloth with fine, muted red warp threads, fixed to the
        // moving door in local coordinates (no additional texture).
        float thread=smoothstep(0.52,0.88,0.5+0.5*cos(vLocal.x*345.575));
        float cross=0.66+0.34*cos(vLocal.y*414.69);
        c.rgb=vec3(0.007,0.008,0.009)+vec3(0.028,0.0015,0.0025)*thread*cross;
    } else if(uCabin>1.5 && uCabin<2.5) {
        vec3 cell=abs(fract(vLocal*35.0)-0.5);
        c.rgb=vec3(0.009,0.010,0.011)*(1.0+0.13*(cell.x+cell.y+cell.z-0.75));
    } else if(uCabin>3.5) {
        vec3 grain=abs(fract(vLocal*29.0)-0.5);
        c.rgb*=1.0+0.075*(grain.x+grain.y+grain.z-0.75);
    }
    vec3 n=normalize(vNormal);
    vec3 v=normalize(vec3(0.0,0.6555,7.0));
    // Orient double-sided material normals toward the actual view.
    if(dot(n,v)<0.0) n=-n;
    float nv=clamp(dot(n,v),0.0,1.0);
    float e=1.0-nv;
    float e2=e*e;
    float edge=e2*e2*e;
    vec3 reflected=reflect(-v,n);
    vec3 key=normalize(vec3(-0.5,0.9,0.7));
    vec3 fill=normalize(vec3(0.7,0.4,-0.8));
    float nk=max(dot(n,key),0.0),nf=max(dot(n,fill),0.0);
    vec3 f0=mix(vec3(0.04),c.rgb,uMetal);
    // Transparent molded outer lamp cover: use existing GLB shell normals,
    // a single reflected environment sample and narrow dielectric glints.
    if(uOptics>1.5&&uOptics<2.5) {
        vec3 env=studio(studioUv(reflected),0.055)/1.18;
        float fresnel=0.04+0.96*edge;
        float gloss=pow(max(dot(n,normalize(key+v)),0.0),96.0);
        float rim=pow(max(dot(n,normalize(fill+v)),0.0),64.0);
        vec3 spec=env*(0.26+0.62*fresnel)+vec3(0.85,0.93,1.0)*(0.65*gloss+0.38*rim);
        float bright=max(spec.r,max(spec.g,spec.b));
        bool red=c.r>c.g*3.0;
        float alpha=clamp((red?0.26:0.075)+0.36*fresnel+0.26*smoothstep(0.06,0.65,bright),0.0,0.68);
        vec3 tint=red?vec3(0.59,0.025,0.04):vec3(0.07,0.08,0.09);
        if(uIndicatorCount>0) spec+=indicatorSpill(vPos,n,reflected,1.0);
        gl_FragColor=vec4(clamp(sqrt(max(spec,vec3(0.0)))*(red?vec3(0.78,0.32,0.34):vec3(1.0))+tint,0.0,1.0),alpha);
        return;
    }
    vec3 linear;
    // Calculate environment coordinates once, and only for reflective materials.
    // Cabin plastic/fabric and matte rubber need no environment sampling.
    if(uOptics>3.5) {
        // Passive molded red reflector: always visible, never emissive.
        vec3 env=studio(studioUv(reflected),0.20)/1.18;
        float sheen=0.035+0.08*edge+0.05*max(env.r,max(env.g,env.b));
        linear=vec3(0.07+0.11*nk+sheen,0.002+0.012*sheen,0.004+0.016*sheen);
    } else if(uOptics>0.5) {
        // Chrome bowls and colored optical inserts keep readable internal structure.
        vec3 env=studio(studioUv(reflected),0.15)/1.18;
        float shine=pow(max(dot(n,normalize(key+v)),0.0),48.0);
        linear=c.rgb*(0.12+0.62*nk)+env*(0.20+0.47*edge)+vec3(0.70,0.77,0.83)*shine;
        if(uOptics<1.5) {
            vec2 q=(vUv-0.5)*2.0;
            float radial=length(q);
            float bezel=smoothstep(0.68,0.78,radial)*(1.0-smoothstep(0.91,1.02,radial));
            float recess=smoothstep(0.43,0.65,radial)*(1.0-smoothstep(0.70,0.78,radial));
            float flutes=0.88+0.12*cos(q.x*31.4);
            linear=linear*(1.0-0.43*recess)*flutes+vec3(0.34,0.39,0.44)*bezel;
        }
    } else if(uBodyPaint>0.5) {
        // Galaxy Gray Mica: neutral grey metallic pigment, restrained clearcoat.
        // Only localized light sources reflect in the coat, never a grey veil.
        float feather=0.035+uCoat.y*0.65+uRough*0.12;
        float strip=glossStrips(reflected,feather);
        float metal=clamp(uMetal,0.0,1.0);
        float fresnel=0.04+0.96*edge;
        float sky=smoothstep(0.10,0.85,reflected.y);
        vec3 base=c.rgb*(0.055+0.42*nk*nk+0.10*nf)*(1.0-0.28*metal);
        vec3 metallic=c.rgb*(sky*(0.12+0.22*metal)+strip*(0.20+0.42*metal));
        float panel=pow(max(dot(n,normalize(key+v)),0.0),80.0);
        float rim=pow(max(dot(n,normalize(fill+v)),0.0),104.0);
        float coat=uCoat.x*(strip*(0.075+0.18*fresnel)+0.13*panel+0.075*rim);
        linear=base+metallic+vec3(0.96,0.97,0.98)*coat;
    } else if(uWindowGlass>0.5) {
        // Transparent dark glass; only real reflected light adds brightness.
        float strip=glossStrips(reflected,0.055);
        float glint=pow(max(dot(n,normalize(key+v)),0.0),90.0);
        linear=c.rgb*0.28+vec3(0.88,0.94,1.0)*
            (strip*(0.07+0.20*edge)+0.10*glint);
    } else {
        float diffuse=0.12+1.10*nk+0.18*nf;
        linear=c.rgb*diffuse*(1.0-uMetal*0.60);
        if(uRough<0.72||uMetal>0.12||uCoat.x>0.001) {
            vec2 uv=studioUv(reflected);
            vec3 env=studio(uv,uRough);
            vec3 f90=vec3(mix(1.0,0.18,uRough*uRough));
            vec3 fresnel=f0+(f90-f0)*edge;
            vec3 spec=env*fresnel*mix(0.62,0.16,uRough*uRough);
            if(uTextured>0.5) spec*=c.rgb;
            float coat=uCoat.x*(0.02+0.24*edge);
            linear=(linear+spec)*(1.0-coat);
            if(coat>0.001) linear+=studio(uv,uCoat.y)*coat;
        }
    }
    // Soft cabin fill reveals the dark trim without changing exterior or lamp materials.
    if (uCabin > 0.5) {
        linear += c.rgb * (0.22 + 0.18 * max(n.y,0.0));
        if (uCabinLight > 0.001) {
            // Warm overhead courtesy light, with a restrained red floor bounce.
            // Only cabin materials receive this light; no tint on exterior paint.
            float up=max(n.y,0.0);
            float ceiling=1.0-smoothstep(0.88,1.48,vPos.y);
            float lamp=(0.34+0.90*up)*(0.55+0.45*ceiling);
            float footwell=(1.0-smoothstep(0.28,0.76,vPos.y))*(0.45+0.55*up);
            float steering=1.0;
            if(uCabin<1.5) steering=1.0-0.48*smoothstep(0.03,0.32,vLocal.x)
                                                    *smoothstep(0.48,0.78,vLocal.y);
            linear+=c.rgb*uCabinLight*steering*(vec3(1.0,0.91,0.80)*lamp*0.78
                         +vec3(0.20,0.035,0.040)*footwell);
        }
    }
    // Add light in linear space only to the painted body and window glass.
    // Lamp emission, tyre rubber, number plates and the underlying paint stay unchanged.
    vec3 neon=vec3(0.0), city=vec3(0.0);
    if (uBodyPaint > 0.5 || uWindowGlass > 0.5) {
        neon=neonReflection(vPos,n,reflected,edge,uWindowGlass)*uNeonLevel;
        city=cityReflection(reflected,edge,uWindowGlass);
        // Keep the stage visible in the paint without a broad luminous veil.
        // Glass keeps the original reflection strengths.
        linear+=neon+city*(uBodyPaint>0.5?0.25:1.0);
        if(uIndicatorCount>0) {
            vec3 spill=indicatorSpill(vPos,n,reflected,uWindowGlass);
            linear+=spill*(uBodyPaint>0.5?0.70:1.0);
        }
    }
    // Low-cost filmic-like shoulder, then approximate linear-to-sRGB.
    vec3 mapped=max(vec3(0.0),linear/(vec3(1.0)+linear*0.24));
    vec3 displayColor;
    if(uBodyPaint>0.5) {
        // Match PaintSettings' sRGB decoding; do not lift the dark channels
        // with the approximate gamma curve used by the other materials.
        vec3 low=mapped*12.92;
        vec3 high=1.055*pow(mapped,vec3(0.4166667))-vec3(0.055);
        displayColor=mix(low,high,step(vec3(0.0031308),mapped));
    } else displayColor=pow(mapped,vec3(0.4545));
    float peak = max(uGlow.r, max(uGlow.g, uGlow.b));
    if (peak > 0.001) {
        vec3 hue=uGlow/peak;
        bool amber=hue.g>0.15&&hue.g<0.65&&hue.b<0.08;
        vec3 lamp=pow(hue,vec3(amber?0.68:0.4545));
        if(uOptics>0.5&&uOptics<1.5) {
            vec2 q=(vUv-0.5)*2.0;
            float r2=dot(q,q);
            float core=1.0-smoothstep(0.04,0.62,r2);
            float rim=smoothstep(0.48,0.68,r2)*(1.0-smoothstep(0.85,1.04,r2));
            float power=1.0-exp(-peak*0.64);
            float mask=0.50+0.50*core;
            displayColor=mix(displayColor,lamp*power,mask*power);
            displayColor+=lamp*(0.19*rim+0.18*core)*power;
            // White-hot projector center for white lamps, color preserved
            // for amber and red signal sections.
            float white=smoothstep(0.35,0.82,min(hue.g,hue.b));
            displayColor=mix(displayColor,vec3(1.0),white*core*power*0.50);
        } else {
            displayColor=mix(displayColor,lamp,1.0-exp(-peak*0.55));
        }
    }
    float alpha = c.a < 0.999 ? min(1.0, c.a + (1.0 - c.a) * edge * 0.18) : c.a;
    if (uWindowGlass > 0.5) {
        // Clear at normal incidence; only grazing angles and actual
        // reflected highlights increase opacity.
        alpha=c.a+(1.0-c.a)*edge*0.20;
        alpha+=(1.0-alpha)*0.30*smoothstep(0.045,0.32,max(linear.r,max(linear.g,linear.b)));
    }
    gl_FragColor = vec4(clamp(displayColor, 0.0, 1.0), alpha);
}
