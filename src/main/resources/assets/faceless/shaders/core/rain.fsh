#version 150

#moj_import <fog.glsl>

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in float vertexDistance;
in vec2 texCoord0;
in vec4 vertexColor;
in float hides;

out vec4 fragColor;

void main() {
    float across = 1.0 - abs(2.0 * fract(texCoord0.x) - 1.0);   // a soft line down the middle (two pixels of this are one pixel of rain)
    float v = texCoord0.y;
    float along = smoothstep(0.0, 0.22, v) * (1.0 - smoothstep(0.86, 1.0, v)) * mix(0.7, 1.0, v);   // soft at both ends, a little brighter at the head
    along *= 0.88 + 0.12 * sin(v * 23.0 + floor(texCoord0.x) * 5.0);   // (a falling drop wobbles: its streak isn't even)

    vec4 color = vertexColor * ColorModulator;
    float alpha = color.a * across * along;

    // into the fog: its colour, and thinner, to nothing where the fog is whole
    float clear = linear_fog_fade(vertexDistance, FogStart, FogEnd);
    vec3 rgb = mix(FogColor.rgb, color.rgb, mix(1.0, clear, FogColor.a));
    alpha *= clear;

    if (alpha < 0.006) {
        discard;
    }
    // (colour already times alpha: drawn with ONE, ONE_MINUS_SRC_ALPHA)
    fragColor = vec4(rgb * alpha, max(alpha * hides, 0.004));
}
