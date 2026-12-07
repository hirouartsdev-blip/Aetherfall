// Aetherfall: sombra das nuvens do Cloud's Cloudy Clouds no chão, para shaders que não são a Wisp.
// Código próprio do Aetherfall. Roda como uma etapa a mais no fim da imagem (composite90): para cada pixel do
// terreno segue a direção do sol até a altura das nuvens e lê no mapa de cobertura do mod se tem nuvem lá.
//
// Defines: AF_VSH ou AF_FSH; AF_SRC (o buffer de cor que o final da shader lê).

#ifdef AF_VSH
out vec2 afUv;
void main() {
    gl_Position = ftransform();
    afUv = gl_MultiTexCoord0.xy;
}
#endif

#ifdef AF_FSH
in vec2 afUv;

uniform sampler2D AF_SRC;
uniform sampler2D overcastParams;
uniform sampler2D overcastMap;      // r: cobertura das nuvens baixas, no quadro do mapa
uniform sampler2D overcastDist;
uniform sampler2D depthtex0;
uniform mat4 gbufferProjectionInverse;
uniform mat4 gbufferModelViewInverse;
#ifdef DISTANT_HORIZONS
uniform sampler2D dhDepthTex0;
uniform mat4 dhProjectionInverse;
#endif

vec4 afParam(int i) { return texelFetch(overcastParams, ivec2(i, 0), 0); }

void main() {
    vec4 color = texture(AF_SRC, afUv);
    vec4 p7 = afParam(7);
    if (abs(p7.x - 1234.5) < 0.5) {
        // posição do pixel em relação à câmera
        vec3 view = vec3(0.0);
        bool ground = false;
        float d0 = texture(depthtex0, afUv).r;
        if (d0 < 1.0) {
            vec4 v = gbufferProjectionInverse * vec4(vec3(afUv, d0) * 2.0 - 1.0, 1.0);
            view = v.xyz / v.w;
            ground = true;
        }
#ifdef DISTANT_HORIZONS
        else {
            float dd = texture(dhDepthTex0, afUv).r;
            if (dd < 1.0) {
                vec4 v = dhProjectionInverse * vec4(vec3(afUv, dd) * 2.0 - 1.0, 1.0);
                view = v.xyz / v.w;
                ground = true;
            }
        }
#endif
        // onde a nuvem está na frente, o pixel já é a nuvem
        float cd = abs(texture(overcastDist, afUv).r);
        if (ground && !(cd > 0.0 && cd < length(view))) {
            vec3 pos = mat3(gbufferModelViewInverse) * view;
            vec4 p0 = afParam(0), p1 = afParam(1), p3 = afParam(3), p5 = afParam(5);
            vec3 sun = length(p3.xyz) > 0.01 ? normalize(p3.xyz) : vec3(0.0, 1.0, 0.0);
            float day = clamp(p3.w, 0.0, 1.0);
            vec3 L = sun.y > -0.05 ? sun : -sun;
            float mapSize = p0.z;
            float base = p0.w + p1.x * 0.35;          // um pouco acima da base das nuvens baixas
            if (mapSize > 1.0 && L.y > 0.08 && pos.y < base) {
                vec2 xz = pos.xz + L.xz * ((base - pos.y) / L.y);
                vec2 muv = (xz - p0.xy) / mapSize;
                if (all(greaterThan(muv, vec2(0.0))) && all(lessThan(muv, vec2(1.0)))) {
                    float cover = smoothstep(0.25, 0.75, texture(overcastMap, muv).r);
                    // as bordas do mapa somem aos poucos
                    vec2 edge = min(muv, 1.0 - muv);
                    cover *= smoothstep(0.0, 0.08, min(edge.x, edge.y));
                    float strength = p5.y > 0.0 ? clamp(p5.y, 0.0, 1.0) : 1.0;
                    float dark = cover * strength * mix(0.25, 0.42, day) * smoothstep(0.08, 0.3, L.y);
                    color.rgb *= 1.0 - dark;
                }
            }
        }
    }
    // (o DRAWBUFFERS fica no arquivo que inclui este, com o número do buffer)
    gl_FragData[0] = color;
}
#endif
