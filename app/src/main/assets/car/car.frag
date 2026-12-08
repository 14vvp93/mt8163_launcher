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

vec3 studio(vec3 dir, float rough) {
    vec2 uv = vec2(atan(dir.z, dir.x) * 0.15915494 + 0.5,
                   acos(clamp(dir.y, -1.0, 1.0)) * 0.31830989);
    vec3 srgb = texture2D(uStudio, uv, rough * 3.0).rgb;
    vec3 linearEnv = srgb * srgb;
    float neutral = dot(linearEnv, vec3(0.2126, 0.7152, 0.0722));
    return mix(linearEnv, vec3(neutral), 0.62) * 1.65;
}

void main() {
    if (uHalo > 0.5) {
        float peak = max(uGlow.r, max(uGlow.g, uGlow.b));
        if (peak < 0.001) discard;
        vec2 p = vUv * 2.0 - 1.0;
        float r2 = dot(p, p);
        float fade = 1.0 - smoothstep(0.50, 1.0, r2);
        float power = 1.0 - exp(-peak * 0.42);
        float core = 0.32 * exp(-r2 * 12.0);
        float bloom = 0.18 * exp(-r2 * 3.8);
        // Delicate optical streaks; fade within the existing lamp halo mesh.
        float streak = 0.06 * exp(-abs(p.y) * 28.0 - abs(p.x) * 4.0);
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
    vec3 v = normalize(vec3(0.0, 3.0, 7.0) - vPos);
    float nv = max(dot(n, v), 0.0);
    float edge = pow(1.0 - nv, 5.0);
    vec3 reflected = reflect(-v, n);
    vec3 f0 = mix(vec3(0.04), c.rgb, uMetal);
    vec3 fresnel = f0 + (vec3(1.0) - f0) * edge;
    vec3 env = studio(reflected, uRough);
    vec3 key = normalize(vec3(-0.5, 0.9, 0.7));
    vec3 fill = normalize(vec3(0.7, 0.4, -0.8));
    float diffuse = 0.16 + 0.98 * max(dot(n, key), 0.0)
                         + 0.24 * max(dot(n, fill), 0.0);
    vec3 base = c.rgb * diffuse * (1.0 - uMetal * 0.65);
    vec3 spec = env * fresnel * 0.74;
    float coat = uCoat.x * (0.04 + 0.96 * edge);
    vec3 coatReflection = studio(reflected, uCoat.y) * coat;
    vec3 linear = (base + spec) * (1.0 - coat) + coatReflection;
    // Low-cost filmic-like shoulder, then approximate linear-to-sRGB.
    vec3 displayColor = pow(max(vec3(0.0), linear / (vec3(1.0) + linear * 0.42)),vec3(0.4545));
    float peak = max(uGlow.r, max(uGlow.g, uGlow.b));
    if (peak > 0.001) {
        vec3 hue = uGlow / peak;
        vec3 lamp = pow(hue, vec3(0.4545)) * (1.0 - exp(-peak * 1.25));
        // Retain reflector shading even at high lamp intensity.
        displayColor = mix(displayColor, lamp, min(0.87, peak * 0.48));
        // A small view-dependent glint on every active emitter, preserving lamp hue.
        float glint = pow(nv, 12.0) * (1.0 - exp(-peak * 0.55));
        displayColor += pow(hue, vec3(0.4545)) * glint * 0.10;
    }
    float alpha = c.a < 0.999 ? min(1.0, c.a + (1.0 - c.a) * edge * 0.48) : c.a;
    gl_FragColor = vec4(clamp(displayColor, 0.0, 1.0), alpha);
}
