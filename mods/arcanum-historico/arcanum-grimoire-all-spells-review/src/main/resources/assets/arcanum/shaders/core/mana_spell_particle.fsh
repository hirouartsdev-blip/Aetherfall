#version 150
#moj_import <fog.glsl>
uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform vec3 ManaTint;
in float vertexDistance;
in vec2 texCoord0;
in vec4 vertexColor;
out vec4 fragColor;

vec3 manaFilter(vec3 nativeColor) {
    float value = max(nativeColor.r, max(nativeColor.g, nativeColor.b));
    float targetValue = max(ManaTint.r, max(ManaTint.g, ManaTint.b));
    if (value <= 0.0001 || targetValue <= 0.0001) return nativeColor;
    // Shift the hue family while retaining luminance variation and some of the original material.
    vec3 tinted = value * ManaTint / targetValue;
    vec3 filtered = mix(nativeColor, tinted, 0.72);
    float filteredValue = max(filtered.r, max(filtered.g, filtered.b));
    return filtered * value / max(filteredValue, 0.0001);
}
void main() {
    vec4 color = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    if (color.a < 0.1) discard;
    color.rgb = manaFilter(color.rgb);
    fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
}
