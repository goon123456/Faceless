#version 150

// One square per block of standing water. client/PuddleSurface says what goes in each field.
in vec3 Position;   // the block's corners, from the mesh's anchor block
in vec4 Color;      // r: which of the 8 blocks around are water too (bits)  g,b: which corner of the block (0 or 1)  a: how much the wet ground shines here (stone 1, earth 0.3)
in vec2 UV0;        // at this corner: x: the tick the water came  y: the tick it went (a big number if it hasn't); from the mesh's base tick
in ivec2 UV2;       // the block's light, as the game packs it (block, sky)
in vec3 Normal;     // at this corner: x: rain falls on it (0..1)  y: how full it can get (0..1)  z: spare

uniform mat4 ModelViewMat;   // the camera's turn only
uniform mat4 ProjMat;
uniform vec3 CamOffset;      // the anchor, from the camera
uniform vec2 WorldOffset;    // the anchor's x and z in the world, wrapped to 0..1024
uniform float Ticks;         // game ticks since the mesh's base tick (with the part-tick)

out vec3 vRel;        // from the camera, along the world's axes
out vec2 vWorld;      // where in the world (x, z), wrapped
out vec2 vCell;       // where in the block (0..1)
flat out int vMask;
flat out ivec2 vLight;
out float vRain;
out float vLevel;     // 0: no water here yet (or any more) .. 1: as much as there will be
out float vFull;      // how full this water gets at all (the film of wet is the low end)
out float vGloss;

void main() {
    vec3 rel = Position + CamOffset;
    gl_Position = ProjMat * ModelViewMat * vec4(rel, 1.0);
    vRel = rel;
    vWorld = Position.xz + WorldOffset;
    vCell = Color.gb;
    vMask = int(Color.r * 255.0 + 0.5);
    vLight = UV2;
    vRain = Normal.x;
    // water takes two and a half seconds to creep in, and as long to draw back
    float came = clamp((Ticks - UV0.x) / 50.0, 0.0, 1.0), went = clamp((Ticks - UV0.y) / 50.0, 0.0, 1.0);
    vLevel = came * (1.0 - went) * Normal.y;
    vFull = Normal.y;
    vGloss = Color.a;
}
