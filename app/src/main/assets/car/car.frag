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
uniform float uBodyPaint;
uniform float uWindowGlass;
uniform float uGroundShadow;
uniform float uCabin;
uniform float uCabinLight;
uniform float uNeonLevel;
uniform float uReflection;
uniform sampler2D uCity;

vec3 studio(vec3 dir, float rough) {
    vec2 uv = vec2(atan(dir.z, dir.x) * 0.15915494 + 0.5,
                   acos(clamp(dir.y, -1.0, 1.0)) * 0.31830989);
    vec3 srgb = texture2D(uStudio, uv, rough * 2.6).rgb;
    vec3 linearEnv = srgb * srgb;
    float neutral = dot(linearEnv, vec3(0.2126, 0.7152, 0.0722));
    return mix(linearEnv, vec3(neutral), 0.18) * 1.18;
}

// Analytic neon strips in world space: no extra texture or render pass.
vec3 neonReflection(vec3 pos, vec3 n, vec3 ray, float edge, float glass) {
    // Ground ellipse follows the original stage at the new zoom.
    float down=-ray.y;
    float t=clamp(max(pos.y,0.0)/max(down,0.04),0.0,9.0);
    vec2 hit=(pos.xz+ray.xz*t)/vec2(2.34,3.15);
    float ring=abs(length(hit)-1.0);
    float valid=smoothstep(0.025,0.12,down)*(1.0-smoothstep(7.0,9.0,t));
    float core=(1.0-smoothstep(0.020,0.105,ring))*valid;
    float halo=(1.0-smoothstep(0.06,0.34,ring))*valid;

    // Three reflected horizontal light bands: wet horizon, side strip,
    // and upper dashboard neon. Narrow bright cores over soft shoulders.
    float a=abs(ray.y+0.10);
    float b=abs(ray.y-0.19);
    float c=abs(ray.y-0.48);
    float horizon=0.36*(1.0-smoothstep(0.025,0.095,a));
    float side=0.46*(1.0-smoothstep(0.025,0.115,b));
    float top=0.30*(1.0-smoothstep(0.020,0.095,c));
    float lateral=0.38+0.62*smoothstep(0.12,0.70,max(abs(ray.x),abs(ray.z)));
    float upper=smoothstep(0.30,0.90,pos.y);
    float bands=(horizon+side+top)*lateral*upper;
    float fresnel=mix(0.68,1.0,edge);
    float reflection=(0.64*core+0.17*halo+bands)*fresnel;
    float bounce=(1.0-smoothstep(0.22,0.98,pos.y))*
                 (0.25+0.75*max(-n.y,0.0))*0.042;
    // Glass gets clear streaks without replacing the view of the interior.
    float glassRim=0.075*edge*upper;
    return vec3(1.0,0.020,0.035)*(reflection*mix(1.0,1.14,glass)
                     +bounce*(1.0-glass)+glassRim*glass);
}

// Approximate distant city reflection using the same skyline as the desktop.
// One small mipmapped lookup, only on paint and glass.
vec3 cityReflection(vec3 ray,float edge,float glass) {
    float u=atan(ray.z,ray.x)*0.15915494+0.5;
    float y=ray.y;
    float band=smoothstep(-0.13,-0.02,y)*(1.0-smoothstep(0.25,0.52,y));
    float t=clamp(0.96-(y+0.05)*2.15,0.03,0.97);
    vec3 light=texture2D(uCity,vec2(u,t),mix(1.4,0.5,glass)).rgb;
    light*=light;
    float bright=smoothstep(0.025,0.42,max(light.r,max(light.g,light.b)));
    float seam=smoothstep(0.0,0.045,u)*(1.0-smoothstep(0.955,1.0,u));
    return light*bright*band*seam*mix(0.20,0.38,glass)*mix(0.65,1.25,edge);
}

void main() {
    if (uReflection > 0.5) {
        // Fade with height and footprint, keeping the mirror inside the wet stage.
        float height=max(0.0,vPos.y);
        float radius=length(vPos.xz/vec2(2.38,3.25));
        float fade=(1.0-smoothstep(0.12,1.50,height))*
                   (1.0-smoothstep(0.77,1.02,radius));
        if(fade<0.008) discard;
        vec3 n=normalize(vNormal);
        float key=max(0.0,dot(n,vec3(-0.35,0.80,0.48)));
        float streak=0.82+0.18*smoothstep(-0.35,0.35,sin(vPos.y*49.0+vPos.z*3.0));
        vec3 col=sqrt(max(uColor.rgb,vec3(0.0)))*(0.34+0.40*key);
        col+=vec3(0.30,0.018,0.025)*(0.35+0.65*abs(n.z))*uBodyPaint*uNeonLevel;
        col+=min(uGlow,vec3(1.0))*0.48;
        float alpha=0.30*fade*streak*mix(1.0,0.72,uWindowGlass);
        // Blending is disabled for this depth-tested pass: store premultiplied RGBA.
        gl_FragColor=vec4(clamp(col,0.0,1.0)*alpha,alpha);
        return;
    }
    if (uGroundShadow > 0.5) {
        vec2 p=abs(vUv*2.0-1.0);
        float radius=length(p*vec2(0.94,1.0));
        float falloff=1.0-smoothstep(0.22,0.94,radius);
        gl_FragColor=vec4(0.0,0.0,0.0,0.48*falloff);
        return;
    }
    if (uHalo > 0.5) {
        float peak = max(uGlow.r, max(uGlow.g, uGlow.b));
        if (peak < 0.001) discard;
        vec2 p = vUv * 2.0 - 1.0;
        float r2 = dot(p, p);
        float fade = 1.0 - smoothstep(0.58, 1.0, r2);
        float power = 1.0 - exp(-peak * 0.34);
        float high = smoothstep(5.0, 10.0, peak);
        float core = mix(0.30,0.80,high) * exp(-r2 * mix(18.0,10.0,high));
        float bloom = mix(0.055,0.28,high) * exp(-r2 * mix(7.0,3.8,high));
        // Delicate optical streaks; fade within the existing lamp halo mesh.
        float streak = mix(0.035,0.15,high) * exp(-abs(p.y) * 32.0 - abs(p.x) * 5.0);
        float alpha = (core + bloom + streak) * fade * power;
        gl_FragColor = vec4(pow(uGlow / peak,vec3(0.4545)),alpha);
        return;
    }
    vec4 c = uColor;
    if (uTextured > 0.5) {
        vec4 tex = texture2D(uTexture, vUv);
        c *= vec4(tex.rgb * tex.rgb, tex.a);
    }
    // Model-local upholstery pattern follows the seats and animated door cards.
    // Broad panels and restrained micro-pattern keep the detail readable at launcher size.
    if (uCabin > 0.5 && uCabin < 2.5) {
        float fabric = 1.0;
        float insert = 1.0;
        float seam = 0.0;
        if (uCabin < 1.5) {
            float side = abs(vLocal.z);
            float seats = smoothstep(0.095,0.16,side)*(1.0-smoothstep(0.58,0.64,side))
                * smoothstep(0.34,0.44,vLocal.y)*(1.0-smoothstep(1.22,1.30,vLocal.y))
                * smoothstep(-1.40,-1.32,vLocal.x)*(1.0-smoothstep(0.38,0.45,vLocal.x));
            fabric = seats;
            float offset = abs(side-0.353);
            insert = 1.0-smoothstep(0.125,0.155,offset);
            seam = (1.0-smoothstep(0.0025,0.006,abs(offset-0.146)))*seats;
            c.rgb *= mix(1.0,1.0+0.54*insert,seats);
        }
        vec3 cell=abs(fract(vLocal*42.0)-0.5);
        float weave=(cell.x+cell.y+cell.z-0.75)*0.12;
        c.rgb *= 1.0+fabric*weave;
        c.rgb += vec3(0.017,0.018,0.020)*seam;
    }
    vec3 n = normalize(vNormal);
    if (!gl_FrontFacing) n = -n;
    // Orthographic camera: one view direction, matching the lowered camera.
    vec3 v = normalize(vec3(0.0, 0.705, 7.0));
    float nv = max(dot(n, v), 0.0);
    float edge = pow(1.0 - nv, 5.0);
    vec3 reflected = reflect(-v, n);
    vec3 f0 = mix(vec3(0.04), c.rgb, uMetal);
    // Rough surfaces must not turn white at grazing angles.
    vec3 f90 = vec3(mix(1.0, 0.18, uRough * uRough));
    // Metallic body: preserve the tinted paint under edge reflections.
    f90 = mix(f90, max(f0, vec3(0.22, 0.24, 0.27)), uBodyPaint);
    vec3 fresnel = f0 + (f90 - f0) * edge;
    vec3 env = studio(reflected, uRough);
    vec3 key = normalize(vec3(-0.5, 0.9, 0.7));
    vec3 fill = normalize(vec3(0.7, 0.4, -0.8));
    float diffuse = 0.12 + 1.10 * max(dot(n, key), 0.0)
                         + 0.18 * max(dot(n, fill), 0.0);
    vec3 base = c.rgb * diffuse * (1.0 - uMetal * 0.60);
    float specWeight = mix(0.62, 0.16, uRough * uRough);
    vec3 spec = env * fresnel * specWeight * mix(1.0, 0.60, uBodyPaint);
    // The only textured material in V8 is the plate. Keep printed black glyphs black.
    if (uTextured > 0.5) spec *= c.rgb;
    float coat = uCoat.x * (0.02 + 0.24 * edge);
    vec3 coatReflection = studio(reflected, uCoat.y) * coat;
    vec3 linear = (base + spec) * (1.0 - coat) + coatReflection;
    // Keep broad environment energy low; only bright studio features produce glossy highlights.
    // Separate the paint's diffuse colour from its polished reflection, rather than whitening the entire body.
    if (uBodyPaint > 0.5) {
        vec3 sharpEnv = studio(reflected, uRough * 0.45) / 1.18;
        float brightness = max(sharpEnv.r, max(sharpEnv.g, sharpEnv.b));
        float brightMask = smoothstep(0.20, 0.72, brightness);
        vec3 paintF = f0 + (vec3(0.26) - f0) * edge;
        vec3 paintSpec = sharpEnv * paintF * (0.12 + 0.85 * brightMask);
        float panel = pow(max(dot(n, normalize(key + v)), 0.0), 64.0);
        float rim = pow(max(dot(n, normalize(fill + v)), 0.0), 88.0);
        vec3 gloss = vec3(0.95, 0.96, 1.0) * (0.18 * panel + 0.10 * rim);
        vec3 paintBase = c.rgb * (0.075 + 1.03 * max(dot(n,key),0.0) + 0.15 * max(dot(n,fill),0.0)) * (1.0 - uMetal * 0.48);
        float clear = uCoat.x * (0.04 + 0.25 * edge);
        linear = paintBase + paintSpec + gloss + sharpEnv * clear * brightMask;
    } else if (uWindowGlass > 0.5) {
        vec3 sharpEnv = studio(reflected, 0.05) / 1.18;
        float brightness = max(sharpEnv.r,max(sharpEnv.g,sharpEnv.b));
        float highlight = smoothstep(0.30, 0.82, brightness);
        float glassGlint = pow(max(dot(n,normalize(key+v)),0.0),72.0);
        linear = c.rgb * 0.65 + sharpEnv * (0.065 + 0.24 * edge) * highlight + vec3(0.22) * glassGlint;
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
            linear += c.rgb*uCabinLight*(vec3(1.0,0.86,0.70)*lamp
                         +vec3(0.38,0.045,0.055)*footwell);
        }
    }
    // Add light in linear space only to the painted body and window glass.
    // Lamp emission, tyre rubber, number plates and the underlying paint stay unchanged.
    vec3 neon=vec3(0.0), city=vec3(0.0);
    if (uBodyPaint > 0.5 || uWindowGlass > 0.5) {
        neon=neonReflection(vPos,n,reflected,edge,uWindowGlass)*uNeonLevel;
        city=cityReflection(reflected,edge,uWindowGlass);
        linear+=neon+city;
    }
    // Low-cost filmic-like shoulder, then approximate linear-to-sRGB.
    vec3 displayColor = pow(max(vec3(0.0), linear / (vec3(1.0) + linear * 0.24)),vec3(0.4545));
    float peak = max(uGlow.r, max(uGlow.g, uGlow.b));
    if (peak > 0.001) {
        vec3 hue = uGlow / peak;
        bool amber = hue.g > 0.15 && hue.g < 0.65 && hue.b < 0.08;
        float high = smoothstep(5.0,10.0,peak);
        vec3 lamp = pow(hue,vec3(amber?0.65:0.4545)) * (1.0-exp(-peak*1.35));
        float weight = min(0.92,peak*0.44);
        displayColor = mix(displayColor,lamp,mix(weight,0.985,high));
        float glint = pow(nv,12.0) * (1.0-exp(-peak*0.48));
        displayColor += lamp * glint * mix(0.10,0.30,high);
        if (amber) {
            float core = pow(nv,24.0);
            displayColor = mix(displayColor,vec3(1.0,0.70,0.12),0.20*core);
        }
    }
    float alpha = c.a < 0.999 ? min(1.0, c.a + (1.0 - c.a) * edge * 0.18) : c.a;
    if (uWindowGlass > 0.5) {
        alpha=c.a+(1.0-c.a)*edge*0.46;
        // Raise opacity only at bright reflected streaks so they remain visible
        // after glass blending; the rest of the window keeps its transparency.
        alpha+= (1.0-alpha)*0.36*smoothstep(0.06,0.60,neon.r);
        alpha+=(1.0-alpha)*0.20*smoothstep(0.015,0.18,max(city.r,max(city.g,city.b)));
    }
    gl_FragColor = vec4(clamp(displayColor, 0.0, 1.0), alpha);
}
