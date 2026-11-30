#version 150

// Standing rain water. Looked straight down on it is only the ground, darker for being wet; looked along it is a
// mirror. Drawn over the finished ground with "colour + what's behind * (1 - alpha)" blending.

uniform sampler2D Sampler2;           // the game's table of light (already darkened where the dark is on)
uniform sampler2D SceneSampler;       // the picture so far, copied a moment ago (no water in it)
uniform sampler2D SceneDepthSampler;  // and how far away each point of it is

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 InvProjMat;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform int FogShape;

uniform float Ticks;        // game ticks since the mesh's base tick (with the part-tick)
uniform float Seconds;      // a running clock in seconds, wrapped every hour
uniform vec3 SkyColor;      // straight up
uniform vec3 HorizonColor;  // low down, far away (the fog's colour)
uniform float SkyFogEnd;    // how far out the sky is fogged right to that colour (the game's view distance, blocks)
uniform vec4 SunDir;        // xyz: towards the sun (or the moon at night); w: how bright it shows on water (0 in rain)
uniform vec3 SunColor;
uniform vec4 Weather;       // x: how many drops are landing (0..1)  y: wind (0 still .. 1 a gale)  zw: the way it blows
uniform vec4 Tune;          // x: mirror strength  y: how dark wet ground goes  z: ring strength  w: 1 = use the copied picture
uniform float FadeEnd;      // nothing is drawn further than this (blocks)
uniform float FilmEnd;      // the film of wet is only worked out this far from the eye

in vec3 vRel;
in vec2 vWorld;
in vec2 vCell;
flat in int vMask;
flat in ivec2 vLight;
in float vRain;
in float vLevel;
in float vFull;
in float vGloss;

out vec4 fragColor;

// ------------------------------------------------------------------ noise (no sin: the same on every card)

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec2 hash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

// Smooth noise 0..1 that repeats every `period` lattice steps (so it survives the world position being wrapped).
float vnoise(vec2 p, float period) {
    vec2 i = floor(p), f = p - i;
    vec2 u = f * f * (3.0 - 2.0 * f);
    vec2 i0 = mod(i, period), i1 = mod(i + 1.0, period);
    float a = hash12(i0), b = hash12(vec2(i1.x, i0.y)), c = hash12(vec2(i0.x, i1.y)), d = hash12(i1);
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

// ------------------------------------------------------------------ the pool's outline

// How far (blocks, at most 1) this spot is from the nearest block that is NOT water. p: 0..1 across this block.
// Bits of m: north 1, east 2, south 4, west 8, north-east 16, south-east 32, south-west 64, north-west 128.
float toDryGround(vec2 p, int m) {
    float d = 1.0;
    if ((m & 1) == 0) d = min(d, p.y);
    if ((m & 2) == 0) d = min(d, 1.0 - p.x);
    if ((m & 4) == 0) d = min(d, 1.0 - p.y);
    if ((m & 8) == 0) d = min(d, p.x);
    if ((m & 16) == 0) d = min(d, length(vec2(1.0 - p.x, p.y)));
    if ((m & 32) == 0) d = min(d, length(vec2(1.0 - p.x, 1.0 - p.y)));
    if ((m & 64) == 0) d = min(d, length(vec2(p.x, 1.0 - p.y)));
    if ((m & 128) == 0) d = min(d, length(p));
    return d;
}

// ------------------------------------------------------------------ rain rings

// Rings spreading from where drops land. p: world x,z in blocks. `perBlock` drop sites to a block, each with its own
// clock; a ring lives one beat of it and reaches almost one site across. xy: the surface's slope, z: ring crests (0..1).
vec3 rings(vec2 p, float perBlock, float period, float clock, float amount) {
    vec2 g = p * perBlock;
    vec2 gi = floor(g), gf = g - gi;
    vec3 sum = vec3(0.0);
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            vec2 o = vec2(float(i), float(j));
            vec2 id = mod(gi + o, period);
            float seed = hash12(id);
            float beat = clock * (0.75 + 0.5 * seed) + seed * 7.0;
            float cycle = floor(beat), t = beat - cycle;
            vec2 rnd = hash22(id + cycle * 17.31);
            if (rnd.x > amount) continue; // (no drop on this site this time: lighter rain, fewer rings)
            vec2 c = o + 0.15 + 0.7 * hash22(id * 1.73 + cycle * 3.17 + 5.0);
            vec2 v = gf - c;
            float r = length(v);
            float x = (r - t * 0.95) * 15.0;
            float env = exp(-x * x * 0.2) * (1.0 - t) * (1.0 - t) * smoothstep(0.0, 0.06, t) * (0.6 + 0.4 * rnd.y);
            float dh = (-sin(x) - 0.4 * x * cos(x)) * env;
            sum.xy += v / max(r, 0.0001) * dh;
            sum.z += max(cos(x), 0.0) * env;
        }
    }
    return sum;
}

// ------------------------------------------------------------------ the mirror

// How far in front of the eye a point of the picture is (blocks). s: x,y 0..1 across the screen, z its depth 0..1.
float eyeDepth(vec3 s) {
    vec4 v = InvProjMat * vec4(s * 2.0 - 1.0, 1.0);
    return -v.z / v.w;
}

float awayFromEdge(vec2 uv) {
    vec2 e = min(uv, 1.0 - uv);
    return smoothstep(0.0, 0.07, min(e.x, e.y));
}

// Where on the copied picture the mirror image of this spot is. xy: where; z: how sure (0: it can't be told).
// The mirrored line of sight is a straight line on the screen too, and its depth runs evenly along it; so it's walked
// across the screen in equal steps, comparing with the picture's own depth. Where the line first goes behind
// something, it closes in on the crossing and looks whether the line really met the thing there (then that's the
// image) or only passed behind something standing in front (then it walks on). Reaching the end with nothing met, it
// takes what lies in that direction far away: the sky, a far hillside.
const float REACH = 96.0;
const int STEPS = 24;

vec3 mirrorOf(vec3 P, vec3 R, float jitter) {
    vec4 h0 = ProjMat * (ModelViewMat * vec4(P, 1.0));
    vec4 h1 = ProjMat * (ModelViewMat * vec4(P + R * REACH, 1.0));
    if (h0.w <= 0.0001 || h1.w <= 0.0001) return vec3(0.0);
    vec3 s0 = h0.xyz / h0.w * 0.5 + 0.5, s1 = h1.xyz / h1.w * 0.5 + 0.5;
    vec3 ds = s1 - s0;
    float tMax = 1.0; // (as far along it as stays on the screen)
    if (ds.x > 0.0) tMax = min(tMax, (1.0 - s0.x) / ds.x);
    if (ds.x < 0.0) tMax = min(tMax, -s0.x / ds.x);
    if (ds.y > 0.0) tMax = min(tMax, (1.0 - s0.y) / ds.y);
    if (ds.y < 0.0) tMax = min(tMax, -s0.y / ds.y);
    float stepT = tMax / float(STEPS);
    float prev = 0.0, t = stepT * (0.3 + 0.7 * jitter);
    bool behind = false;
    for (int i = 0; i < STEPS; i++) {
        vec3 s = s0 + ds * t;
        if (textureLod(SceneDepthSampler, s.xy, 0.0).r < s.z) {
            if (!behind) {
                float lo = prev, hi = t;
                for (int k = 0; k < 5; k++) {
                    float mid = 0.5 * (lo + hi);
                    vec3 m = s0 + ds * mid;
                    if (textureLod(SceneDepthSampler, m.xy, 0.0).r < m.z) hi = mid; else lo = mid;
                }
                vec3 e = s0 + ds * hi;
                float line = eyeDepth(e);
                float gap = line - eyeDepth(vec3(e.xy, textureLod(SceneDepthSampler, e.xy, 0.0).r));
                if (gap < 0.25 + 0.04 * line) return vec3(e.xy, awayFromEdge(e.xy));
                behind = true;
            }
        } else {
            behind = false;
        }
        prev = t;
        t += stepT;
    }
    if (tMax < 1.0) return vec3(0.0); // (it ran off the screen)
    vec4 c = ProjMat * (ModelViewMat * vec4(R, 0.0));
    if (c.w <= 0.0001) return vec3(0.0);
    vec2 uv = c.xy / c.w * 0.5 + 0.5;
    if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) return vec3(0.0);
    // (what's drawn there has to be as far off as the line got, or it's something standing in front)
    if (textureLod(SceneDepthSampler, uv, 0.0).r < s1.z) return vec3(0.0);
    return vec3(uv, awayFromEdge(uv));
}

// The sky in a direction, when the picture can't say. As the game paints it: a flat sheet of sky colour 16 blocks up,
// fogged to the horizon's colour by how far out along it you look; and the sun's (or moon's) glare.
vec3 skyTowards(vec3 dir) {
    float out_ = 16.0 * length(dir.xz) / max(dir.y, 0.0005);
    vec3 c = mix(SkyColor, HorizonColor, out_ >= SkyFogEnd ? 1.0 : smoothstep(0.0, SkyFogEnd, out_));
    float s = max(dot(dir, SunDir.xyz), 0.0);
    return c + SunColor * SunDir.w * (pow(s, 220.0) * 1.3 + pow(s, 28.0) * 0.18);
}

void main() {
    float dist = length(vRel);
    vec3 V = vRel / max(dist, 0.0001); // from the eye to the water
    if (V.y > -0.002) discard;         // (seen from underneath, or dead level)
    float across = length(vRel.xz);
    if (across > FadeEnd) discard;

    // ---- where the water is: inside the pool's outline, which wanders
    // (water that is still coming, or going, counts as dry ground that far off: so it creeps in from the pool it
    // joins and draws back the same way, and the blocks beside it follow without a jump)
    float d = min(toDryGround(clamp(vCell, 0.0, 1.0), vMask), vLevel);
    float n = 0.62 * vnoise(vWorld * 0.5, 512.0) + 0.38 * vnoise(vWorld * 1.75 + 31.7, 1792.0);
    float inset = mix(0.09, 0.43, smoothstep(0.22, 0.78, n));
    float h = d - inset; // > 0: under water, by this much
    if (h < -0.2 || d < 0.002) discard;
    float water = smoothstep(0.0, 0.04, h);
    float deep = clamp(h / 0.45, 0.0, 1.0);
    // the damp margin: a dark band of wet ground round the water, fading out (and never ending on a block's edge)
    float damp = smoothstep(-0.17, -0.02, h) * smoothstep(0.0, 0.06, d);
    // (the thin film of wet is only worked out near the eye: it thins away before that edge, where puddles don't)
    float thin = 1.0 - smoothstep(0.34, 0.5, vFull);
    float keep = mix(1.0, 1.0 - smoothstep(FilmEnd - 8.0, FilmEnd - 1.5, across), thin);
    if (keep < 0.004) discard;

    // ---- the surface: rings where the rain lands on it, and a shiver when the wind gets up
    vec2 slope = vec2(0.0);
    float crest = 0.0;
    float drops = Weather.x * vRain * water;
    float close = 1.0 - smoothstep(20.0, 34.0, dist);
    if (drops * close > 0.004) {
        vec3 a = rings(vWorld, 2.0, 2048.0, Seconds * 1.25, drops);
        vec3 b = rings(vWorld + 13.7, 3.0, 3072.0, Seconds * 1.6 + 4.0, drops * 0.8);
        slope += (a.xy + 0.6 * b.xy) * Tune.z * close;
        crest = clamp(a.z + 0.6 * b.z, 0.0, 1.0) * close;
    }
    float open = smoothstep(0.25, 0.9, float(vLight.y) / 240.0); // (how much sky there is over this water)
    float wind = Weather.y * open;
    if (wind > 0.02) {
        vec2 q = vWorld * 5.0 - Weather.zw * Seconds * 1.7;
        float gust = smoothstep(0.35, 0.8, vnoise(vWorld * 0.25 - Weather.zw * Seconds * 0.4, 256.0));
        slope += vec2(cos(q.x * 1.7 + q.y * 2.3 + sin(q.y * 0.7)), cos(q.y * 1.9 - q.x * 1.3 + sin(q.x * 0.9))) * 0.05 * wind * gust * water;
    }
    vec3 N = normalize(vec3(-slope.x, 1.0, -slope.y));

    // ---- how much of a mirror it is from here: hardly at all straight down, nearly all of one at a low angle
    float cosT = clamp(dot(-V, N), 0.0, 1.0);
    float F = 0.02 + 0.98 * pow(1.0 - cosT, 5.0);
    F = 1.0 - pow(1.0 - F, Tune.x); // (the sky is far brighter than a screen can show: this stands in for that)
    F = clamp(F + 0.22 * crest, 0.0, 0.94) * water;
    // wet ground that isn't under water shines too, at a low angle: a good deal on stone, a little on earth
    float sheen = damp * (1.0 - water) * vGloss * (0.05 + 0.62 * pow(1.0 - clamp(-V.y, 0.0, 1.0), 3.0));
    float Fm = min(F + sheen, 0.94);
    float filmShare = sheen / max(F + sheen, 0.0001);

    // ---- what it mirrors
    vec4 light = texture(Sampler2, clamp(vec2(vLight) / 256.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0)));
    vec3 Rflat = vec3(V.x, -V.y, V.z);
    vec3 Rbent = reflect(V, N);
    Rbent.y = max(Rbent.y, 0.02);
    Rbent = normalize(Rbent);
    vec3 mirrored = skyTowards(Rbent) * open;
    vec3 glared = mirrored; // (the same, with lights as bright as they really are: see below)
    if (Tune.w > 0.5 && Fm > 0.015) {
        float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
        vec3 at = mirrorOf(vRel, Rflat, jitter);
        if (at.z > 0.0) {
            // the rings and the wind push the picture about, and smear lights into streaks down the water
            vec3 inView = mat3(ModelViewMat) * vec3(slope.x, 0.0, slope.y);
            vec2 uv = at.xy + inView.xy * (0.16 / (1.0 + dist * 0.12));
            float rough = clamp(drops * 0.6 + wind * 0.5, 0.0, 1.0);
            // Wet ground is no mirror, and nor is water with rain landing on it: every grain of it throws the
            // picture its own way, so a lamp comes back as a scatter of glints in a streak towards you; and while
            // drops are landing the grains keep changing.
            float scatter = max(filmShare, 0.85 * Weather.x * vRain);
            if (scatter > 0.01) {
                float flick = Weather.x * vRain > 0.02 ? floor(Seconds * 9.0) : 0.0;
                vec2 grain = hash22(mod(floor(vWorld * 36.0), 4096.0) + flick * 7.13) - 0.5;
                uv += vec2(grain.x * 0.022, grain.y * abs(grain.y) * 0.62) * scatter / (1.0 + dist * 0.05);
                rough = max(rough, scatter);
            }
            float spread = 0.003 + 0.022 * rough;
            // A lamp is many times brighter than a screen can show, which is why even a poor mirror throws it back
            // dazzling. So the brightest things in the picture count for more than they look, the more the darker
            // it is all round (by day everything is bright and nothing stands out so).
            float around = texture(Sampler2, vec2(0.5 / 16.0, 15.5 / 16.0)).r; // (how bright open ground is just now)
            float glare = 7.0 * (1.0 - smoothstep(0.1, 0.8, around));
            vec3 sum = vec3(0.0), sumGlared = vec3(0.0);
            float weight = 0.0;
            for (int i = -2; i <= 2; i++) {
                vec2 tap = clamp(uv + vec2(0.0, float(i) * spread), vec2(0.001), vec2(0.999));
                vec3 c = textureLod(SceneSampler, tap, 0.0).rgb;
                float lum = dot(c, vec3(0.3, 0.59, 0.11));
                float w = (3.0 - abs(float(i))) * (0.3 + lum);
                sum += c * w;
                sumGlared += c * w * (1.0 + glare * smoothstep(0.5, 0.95, lum));
                weight += w;
            }
            mirrored = mix(mirrored, sum / weight, at.z);
            glared = mix(glared, sumGlared / weight, at.z);
        }
    }

    // ---- put together: the ground behind shows through, darker; the mirror lies over it
    float dark = mix(Tune.y * 0.62, mix(Tune.y * 0.85, Tune.y * 1.2, deep), water) * damp;
    dark = clamp(dark, 0.0, 0.9);
    vec3 body = vec3(0.040, 0.046, 0.044) * light.rgb; // (what little colour the water has of its own)
    // (however poor the mirror, a thing is never thrown back brighter than it is)
    vec3 rgb = min(glared * Fm, max(mirrored, glared * F)) + body * dark * (1.0 - Fm);
    float alpha = Fm + dark * (1.0 - Fm);

    // ---- fog, as the game does it, and fading out at the end of what's drawn
    float fogDist = FogShape == 0 ? dist : max(across, abs(vRel.y));
    float fog = fogDist <= FogStart ? 0.0 : (fogDist < FogEnd ? smoothstep(FogStart, FogEnd, fogDist) : 1.0);
    rgb = mix(rgb, FogColor.rgb * alpha, fog * FogColor.a);
    float fade = 1.0 - smoothstep(FadeEnd - 10.0, FadeEnd, across);
    fragColor = vec4(rgb * fade * keep, alpha * fade * keep);
}
