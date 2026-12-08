// Aetherfall: as nuvens do Cloud's Cloudy Clouds (mod "overcast") em shaders que não são a Wisp.
// Código próprio do Aetherfall. O mod desenha as nuvens em texturas dele (overcast:dynamic/...) e, quando a shader
// lê essas texturas, passa um retângulo do tamanho da tela pelo programa de nuvens. Aqui cada pixel desse
// retângulo lê a nuvem que está na frente dele e pinta em dois tons (lado do sol e sombra), sumindo na distância.
// Sem o mod as texturas não têm o marcador e nada é desenhado.
//
// Defines da shader que inclui: AF_VSH ou AF_FSH; AF_SQRT_OUT (BSL guarda a cor como raiz quadrada);
// AF_GAIN (brilho na escala de luz da shader).

#ifndef AF_GAIN
#define AF_GAIN 1.0
#endif

#ifdef AF_VSH
flat out float afQuad;

void main() {
    // O retângulo do mod: cantos já em coordenadas de tela, z 0, cor do vértice 255 254 253 255.
    afQuad = (gl_Color.a > 0.99 && abs(gl_Color.g - 0.99608) < 0.002 && abs(gl_Color.b - 0.99216) < 0.002
              && gl_Vertex.z == 0.0 && abs(gl_Vertex.x) <= 1.0 && abs(gl_Vertex.y) <= 1.0) ? 1.0 : 0.0;
    // Qualquer outra nuvem (vanilla ou malha do mod) vai para fora da tela: não é desenhada.
    gl_Position = afQuad > 0.5 ? vec4(gl_Vertex.xy, 0.0, 1.0) : vec4(2.0, 2.0, 2.0, 1.0);
}
#endif

#ifdef AF_FSH
flat in float afQuad;

uniform sampler2D overcastData0;   // normal * 0.5 + 0.5
uniform sampler2D overcastData1;   // r: profundidade abaixo do topo (0 topo .. 1 base)
uniform sampler2D overcastDist;    // distância da câmera (0 = sem nuvem, negativa = face de trás)
uniform sampler2D overcastParams;  // linha de parâmetros
// A névoa de dentro da nuvem perto da câmera (opacidade; tom, começo e comprimento vezes a opacidade).
// Pedir essa textura faz o mod tirar as faces perto da câmera e calcular a névoa: por dentro a nuvem
// vira uma só, sem as divisões entre as bolotas.
uniform sampler2D overcastVolMist;
uniform sampler2D depthtex1;
uniform mat4 gbufferProjectionInverse;
uniform float viewWidth;
uniform float viewHeight;
#ifdef DISTANT_HORIZONS
uniform sampler2D dhDepthTex0;
uniform mat4 dhProjectionInverse;
#endif

vec4 afParam(int i) { return texelFetch(overcastParams, ivec2(i, 0), 0); }

vec4 afFetch(sampler2D t, vec2 uv) {
    ivec2 s = textureSize(t, 0);
    return texelFetch(t, clamp(ivec2(uv * vec2(s)), ivec2(0), s - 1), 0);
}

// distância do que está desenhado no pixel (terreno normal ou do Distant Horizons); muito longe = céu
float afSceneDist(vec2 uv) {
    float d1 = texture(depthtex1, uv).r;
    if (d1 < 1.0) {
        vec4 v = gbufferProjectionInverse * vec4(vec3(uv, d1) * 2.0 - 1.0, 1.0);
        return length(v.xyz / v.w);
    }
#ifdef DISTANT_HORIZONS
    float dd = texture(dhDepthTex0, uv).r;
    if (dd < 1.0) {
        vec4 v = dhProjectionInverse * vec4(vec3(uv, dd) * 2.0 - 1.0, 1.0);
        return length(v.xyz / v.w);
    }
#endif
    return 1.0e9;
}

void main() {
    if (afQuad < 0.5) discard;
    if (abs(afParam(7).x - 1234.5) > 0.5) discard;   // o mod não está desenhando

    vec2 uv = gl_FragCoord.xy / vec2(viewWidth, viewHeight);
    float scene = afSceneDist(uv);

    vec4 p3 = afParam(3);
    vec3 sun = length(p3.xyz) > 0.01 ? normalize(p3.xyz) : vec3(0.0, 1.0, 0.0);
    float day = clamp(p3.w, 0.0, 1.0);
    vec3 L = sun.y > -0.05 ? sun : -sun;             // de noite a lua ilumina do outro lado
    float high = clamp(sun.y * 3.0, 0.0, 1.0);        // 0 no nascer/pôr do sol, 1 com o sol alto
    vec3 litC   = mix(vec3(0.17, 0.20, 0.29), mix(vec3(1.00, 0.74, 0.55), vec3(1.00, 0.99, 0.96), high), day);
    vec3 shadeC = mix(vec3(0.085, 0.10, 0.16), mix(vec3(0.56, 0.47, 0.55), vec3(0.64, 0.71, 0.82), high), day);

    // a superfície da nuvem
    vec3 cloudCol = vec3(0.0);
    float cloudA = 0.0;
    float dist = afFetch(overcastDist, uv).r;
    if (dist != 0.0) {
        dist = abs(dist);
        if (scene > dist) {
            vec3 n = normalize(afFetch(overcastData0, uv).rgb * 2.0 - 1.0);
            float under = clamp(afFetch(overcastData1, uv).r, 0.0, 1.0);
            float lit = smoothstep(-0.12, 0.22, dot(n, L));
            cloudCol = mix(shadeC, litC, lit) * mix(1.0, 0.85, under);

            // some na distância (o céu da shader aparece por trás)
            vec4 p15 = afParam(15);
            float fogStart = p15.x, fogEnd = p15.y;
            if (fogEnd <= fogStart) {
                float drawDist = max(afParam(1).w, 64.0);
                fogStart = drawDist * 0.55;
                fogEnd = drawDist;
            }
            cloudA = 1.0 - smoothstep(fogStart, fogEnd, dist);
            // as faces perto da câmera entram aos poucos (o mod tira elas e a névoa ocupa o lugar)
            vec4 p20 = afParam(20), p21 = afParam(21);
            if (afParam(7).y >= 8.5 && p21.z > 0.5) cloudA *= smoothstep(p20.x, max(p20.y, p20.x + 1.0), dist);
        }
    }

    // a névoa de dentro da nuvem, na frente da superfície
    float mistA = 0.0;
    vec3 mistCol = vec3(0.0);
    vec4 p7 = afParam(7);
    vec4 p20 = afParam(20);
    if (p7.y >= 8.5 && p20.w > 0.5) {
        vec4 m = texture(overcastVolMist, uv);
        if (m.r > 0.002) {
            float range = max(p20.z, 1.0);
            float begin = m.b / m.r * range;
            float len = max(m.a / m.r * range, 1.0);
            mistA = clamp(m.r, 0.0, 1.0) * clamp((scene - begin) / len, 0.0, 1.0);
            mistCol = mix(shadeC, litC, clamp(m.g / m.r, 0.0, 1.0));
        }
    }

    float alpha = cloudA * (1.0 - mistA) + mistA;
    vec3 col = alpha > 0.0 ? (cloudCol * cloudA * (1.0 - mistA) + mistCol * mistA) / alpha : vec3(0.0);

    // com a câmera dentro da nuvem a tela inteira vira a névoa da nuvem (sem ver as divisas entre as bolotas)
    float inside = smoothstep(0.3, 0.62, clamp(afParam(1).y, 0.0, 1.0));
    if (inside > 0.0) {
        vec3 fogCol = mix(shadeC, litC, 0.62);
        float a2 = 1.0 - (1.0 - alpha) * (1.0 - inside);
        col = (fogCol * inside + col * alpha * (1.0 - inside)) / max(a2, 1.0e-4);
        alpha = a2;
    }
    if (alpha <= 0.004) discard;

#ifdef AF_GAMMA_OUT
    vec3 outCol = col * AF_GAIN;                      // Complementary trabalha com a cor sem linearizar
#else
    vec3 outCol = pow(col, vec3(2.2)) * AF_GAIN;
#endif
#ifdef AF_SQRT_OUT
    outCol = sqrt(max(outCol, vec3(0.0)));
#endif
    /* DRAWBUFFERS:0 */
    gl_FragData[0] = vec4(outCol, alpha);
}
#endif
