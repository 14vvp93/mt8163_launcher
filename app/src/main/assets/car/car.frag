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

vec3 studio(vec3 dir, float rough) {
    vec2 uv = vec2(atan(dir.z, dir.x) * 0.15915494 + 0.5,
                   acos(clamp(dir.y, -1.0, 1.0)) * 0.31830989);
    vec3 srgb = texture2D(uStudio, uv, rough * 2.6).rgb;
    vec3 linearEnv = srgb * srgb;
    float neutral = dot(linearEnv, vec3(0.2126, 0.7152, 0.0722));
    return mix(linearEnv, vec3(neutral), 0.18) * 1.18;
}

void main() {
    if (uHalo > 0.5) {
        float peak = max(uGlow.r, max(uGlow.g, uGlow.b));
        if (peak < 0.001) discard;
        vec2 p = vUv * 2.0 - 1.0;
        float r2 = dot(p, p);
        float fade = 1.0 - smoothstep(0.58, 1.0, r2);
        float power = 1.0 - exp(-peak * 0.34);
        float core = 0.22 * exp(-r2 * 18.0);
        float bloom = 0.040 * exp(-r2 * 7.0);
        // Delicate optical streaks; fade within the existing lamp halo mesh.
        float streak = 0.020 * exp(-abs(p.y) * 32.0 - abs(p.x) * 5.0);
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
    vec3 v = normalize(vec3(0.0, 1.4, 7.0));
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
    // Low-cost filmic-like shoulder, then approximate linear-to-sRGB.
    vec3 displayColor = pow(max(vec3(0.0), linear / (vec3(1.0) + linear * 0.24)),vec3(0.4545));
    float peak = max(uGlow.r, max(uGlow.g, uGlow.b));
    if (peak > 0.001) {
        vec3 hue = uGlow / peak;
        vec3 lamp = pow(hue, vec3(0.4545)) * (1.0 - exp(-peak * 1.15));
        // Retain reflector shading even at high lamp intensity.
        displayColor = mix(displayColor, lamp, min(0.78, peak * 0.36));
        // A small view-dependent glint on every active emitter, preserving lamp hue.
        float glint = pow(nv, 12.0) * (1.0 - exp(-peak * 0.48));
        displayColor += pow(hue, vec3(0.4545)) * glint * 0.06;
    }
    float alpha = c.a < 0.999 ? min(1.0, c.a + (1.0 - c.a) * edge * 0.18) : c.a;
    gl_FragColor = vec4(clamp(displayColor, 0.0, 1.0), alpha);
}
