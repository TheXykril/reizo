// Reizo image effects, shared by post/grade.fsh (1.21.x) and post/grade_rp.fsh (26.x).
// Written for Reizo (GPL-3.0-or-later). The including shader declares InSampler, DepthSampler,
// texCoord and fragColor.

layout(std140) uniform ReizoGrade {
    vec4 Tone;   // exposure (stops), contrast, saturation, temperature
    vec4 Frame;  // vignette, letterbox bar (fraction of height), aspect (width / height), distortion
    vec4 Lens;   // bloom, depth of field strength, focus distance (blocks; 0 automatic), aberration
    vec4 Screen; // texel width, texel height, depth-0 plane, depth-1 plane (26.x swaps near and far)
    vec4 View;   // where the picture goes on screen: x, y (from the bottom), width, height; 0..1
    vec4 Backdrop; // color around the picture when View is smaller than the screen
    vec4 Spot;   // freeze frame highlight: x, y (from the bottom), radius (of the height), strength
};

// The point of the world picture this pixel shows (texCoord mapped through View).
vec2 uv0;

const vec3 Luma = vec3(0.2126, 0.7152, 0.0722);
const float GoldenAngle = 2.39996323;
const int DofTaps = 24;

float linearDepth(vec2 uv) {
    float d = texture(DepthSampler, uv).r * 2.0 - 1.0;
    float n = Screen.z;
    float f = Screen.w;
    return 2.0 * n * f / (f + n - d * (f - n));
}

// Autofocus: the distance at the centre of the picture. When a sample next to the centre is much
// nearer (a subject the centre just misses, with the distance behind it), focus on that instead.
float autoFocus() {
    float c = linearDepth(vec2(0.5));
    float m = min(min(linearDepth(vec2(0.47, 0.5)), linearDepth(vec2(0.53, 0.5))),
                  min(linearDepth(vec2(0.5, 0.46)), linearDepth(vec2(0.5, 0.54))));
    return m < 0.5 * c ? m : c;
}

// Blur radius in pixels: 0 in focus, up to 1/60 of the height at full strength.
float blurRadius(float depth, float focus) {
    float maxRadius = Lens.y / (60.0 * Screen.y);
    return maxRadius * clamp(abs(depth - focus) / max(depth, 0.001), 0.0, 1.0);
}

vec3 depthOfField(vec3 sharp) {
    // A focus distance of 0 means automatic.
    float focus = Lens.z > 0.0 ? Lens.z : autoFocus();
    float centre = blurRadius(linearDepth(uv0), focus);
    if (centre < 0.5) {
        return sharp;
    }
    vec3 sum = sharp;
    float weight = 1.0;
    for (int i = 1; i <= DofTaps; i++) {
        float r = centre * sqrt(float(i) / float(DofTaps));
        float a = float(i) * GoldenAngle;
        vec2 uv = uv0 + vec2(cos(a), sin(a)) * r * Screen.xy;
        // A sharper sample in front would bleed into the blur; count it less.
        float w = clamp(blurRadius(linearDepth(uv), focus) / centre, 0.1, 1.0);
        sum += texture(InSampler, uv).rgb * w;
        weight += w;
    }
    return sum / weight;
}

// Light from the bright parts of the picture spread around them. Brightness is judged by luminance
// with a soft threshold, so colors keep their hue. Each pixel turns its sample pattern by a
// different angle, which hides the rings a fixed pattern would draw.
vec3 bloom() {
    vec3 sum = vec3(0.0);
    float total = 0.0;
    float unit = 1.0 / (240.0 * Screen.y);
    float turn = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) * 6.2831853;
    for (int ring = 1; ring <= 4; ring++) {
        float r = unit * float(ring * ring + 1);
        float w = 1.0 / float(ring);
        for (int i = 0; i < 8; i++) {
            float a = turn + (float(i) + 0.5 * float(ring)) * 0.78539816;
            vec3 s = texture(InSampler, uv0 + vec2(cos(a), sin(a)) * r * Screen.xy).rgb;
            float l = dot(s, Luma);
            float knee = smoothstep(0.75, 1.0, l);
            sum += s * knee * w;
            total += w;
        }
    }
    return sum / total * Lens.x * 1.5;
}

// Lens distortion: barrel for a positive amount, pincushion for a negative one. The picture is
// scaled so a barrel's corners stay inside it.
vec2 distort(vec2 uv) {
    vec2 d = (uv - 0.5) * vec2(Frame.z, 1.0);
    float r2 = dot(d, d) / dot(vec2(Frame.z, 1.0) * 0.5, vec2(Frame.z, 1.0) * 0.5);
    float k = Frame.w * 0.35;
    return 0.5 + (uv - 0.5) * (1.0 + k * r2) / (1.0 + max(k, 0.0));
}

// Chromatic aberration: red pulled outward and blue inward, more towards the edges.
vec3 aberrate(vec3 c) {
    vec2 d = uv0 - 0.5;
    vec2 off = d * dot(d, d) * Lens.w * 0.06;
    vec3 base = texture(InSampler, uv0).rgb;
    c.r += texture(InSampler, uv0 + off).r - base.r;
    c.b += texture(InSampler, uv0 - off).b - base.b;
    return c;
}

void main() {
    uv0 = (texCoord - View.xy) / View.zw;
    if (any(lessThan(uv0, vec2(0.0))) || any(greaterThan(uv0, vec2(1.0)))) {
        fragColor = Backdrop;
        return;
    }
    if (uv0.y < Frame.y || uv0.y > 1.0 - Frame.y) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec2 framed = uv0;
    if (Frame.w != 0.0) {
        uv0 = distort(uv0);
    }
    vec3 c = texture(InSampler, uv0).rgb;
    if (Lens.y > 0.0) {
        c = depthOfField(c);
    }
    if (Lens.w > 0.0) {
        c = aberrate(c);
    }
    if (Lens.x > 0.0) {
        c += bloom();
    }
    c *= exp2(Tone.x);
    // Warm adds red and takes blue; cool does the reverse.
    c *= vec3(1.0 + 0.1 * Tone.w, 1.0, 1.0 - 0.1 * Tone.w);
    c = (c - 0.5) * Tone.y + 0.5;
    float l = dot(c, Luma);
    c = mix(vec3(l), c, Tone.z);
    if (Frame.x > 0.0) {
        vec2 d = (framed - 0.5) * vec2(Frame.z, 1.0);
        float r = length(d) / length(vec2(Frame.z, 1.0) * 0.5);
        c *= 1.0 - Frame.x * smoothstep(0.45, 1.0, r);
    }
    if (Spot.w > 0.0) {
        // Freeze frame highlight: outside the subject's circle the picture dims and greys out, and
        // a thin ring draws around them.
        float r = length((framed - Spot.xy) * vec2(Frame.z, 1.0));
        float outside = smoothstep(Spot.z, Spot.z * 1.35, r) * Spot.w;
        float grey = dot(c, Luma);
        c = mix(c, vec3(grey) * 0.38, outside * 0.85);
        float ring = 1.0 - smoothstep(0.0, 0.004, abs(r - Spot.z * 1.08));
        c = mix(c, vec3(1.0), ring * Spot.w * 0.9);
    }
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
