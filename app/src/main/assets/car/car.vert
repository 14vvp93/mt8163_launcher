attribute vec3 aPosition;
attribute vec3 aNormal;
attribute vec2 aUv;
uniform mat4 uMvp;
uniform mat4 uModel;
varying mediump vec3 vNormal;
varying mediump vec3 vPos;
varying mediump vec2 vUv;
varying mediump vec3 vLocal;
void main() {
    vNormal = (uModel * vec4(aNormal, 0.0)).xyz;
    vPos = (uModel * vec4(aPosition, 1.0)).xyz;
    vUv = aUv;
    vLocal = aPosition;
    gl_Position = uMvp * vec4(aPosition, 1.0);
}
