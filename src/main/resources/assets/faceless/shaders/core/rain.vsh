#version 150

#moj_import <fog.glsl>

// One streak of rain: a thin four-cornered strip laid along the way the drop is going (see client/Rain).
// Position is from the eye (the game's ModelViewMat only turns). UV0.x runs 0..1 across the strip (plus a whole
// number that says which drop it is), UV0.y from 0 at the tail to 1 at the head. Color.a holds the square root of
// how solid it is. UV2 is the light where it falls, as for anything else.

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in ivec2 UV2;

uniform sampler2D Sampler2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;
uniform float RainFlash;
uniform float RainFloor;

out float vertexDistance;
out vec2 texCoord0;
out vec4 vertexColor;
out float hides;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    vertexDistance = fog_distance(Position, FogShape);
    texCoord0 = UV0;

    // as bright as the light it falls through; in a flash of lightning, white
    vec3 light = texelFetch(Sampler2, UV2 / 16, 0).rgb;
    light = max(light, vec3(0.8, 0.9, 1.0) * RainFloor);   // (never quite nothing: wet catches what light there is)
    light = mix(light, vec3(1.0), RainFlash * 0.85);
    vertexColor = vec4(Color.rgb * light, Color.a * Color.a * (1.0 + 0.8 * RainFlash));

    // A drop in the light stands in front of what's behind it; a drop in the dark is glass: it adds the little
    // light it has and hides nothing (or dark rain would draw black lines across every lit window).
    hides = clamp(max(light.r, max(light.g, light.b)) * 1.25, 0.08, 1.0);
}
