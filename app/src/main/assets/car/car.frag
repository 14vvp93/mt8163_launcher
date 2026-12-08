precision mediump float;
varying mediump vec3 vNormal;
varying mediump vec3 vPos;
varying mediump vec2 vUv;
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

vec3 studio(vec3 dir, float rough) {
    vec2 uv = vec2(atan(dir.z, dir.x) * 0.15915494 + 0.5,
                   acos(clamp(dir.y, -1.0, 1.0)) * 0.31830989);
    vec3 srgb = texture2D(uStudio, uv, rough * 2.6).rgb;
    vec3 linearEnv = srgb * srgb;
    float neutral = dot(linearEnv, vec3(0.2126, 0.7152, 0.0722));
    return mix(linearEnv, vec3(neutral), 0.18) * 1.18;
}

void main() {
    if (uGroundShadow > 0.5) {
        vec2 p=abs(vUv*2.0-1.0);
        float falloff=(1.0-smoothstep(0.62,1.0,p.x))*(1.0-smoothstep(0.55,1.0,p.y));
        gl_FragColor=vec4(0.0,0.0,0.0,0.76*falloff);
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
    vec3 n = normalize(vNormal);
    if (!gl_FrontFacing) n = -n;
    // Orthographic camera: one view direction, matching the lowered camera.
    vec3 v = normalize(vec3(0.0, 1.05, 7.0));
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
    if (uWindowGlass > 0.5) alpha = c.a + (1.0 - c.a) * edge * 0.46;
    gl_FragColor = vec4(clamp(displayColor, 0.0, 1.0), alpha);
}
