precision mediump float;
varying mediump vec3 vNormal;
varying mediump vec3 vPos;
uniform vec4 uColor;
uniform vec3 uGlow;
uniform float uBodyPaint;
uniform float uNeonLevel;

void main() {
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
}
