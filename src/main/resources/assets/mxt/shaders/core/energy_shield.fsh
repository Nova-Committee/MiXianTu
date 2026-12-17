#version 330
in vec3 local;
in vec3 view;
in vec3 normal;
in vec4 tint;
out vec4 fragColor;

float hash(float x) {
    return fract(sin(x * 37.71) * 1471.53);
}

float fissure(vec2 p, vec2 a, vec2 b, float width, float aa) {
    vec2 d = b - a;
    float t = clamp(dot(p - a, d) / dot(d, d), 0.0, 1.0);
    float dist = length(p - a - t * d);
    return 1.0 - smoothstep(0.0, aa, dist - width * (1.0 - 0.5 * t));
}

float fracture(vec3 n, vec3 origin, float damage, float aa) {
    if (damage <= 0.0 || dot(n, origin) < 0.49) return 0.0;
    vec3 axis = normalize(cross(origin, vec3(0,1,0)));
    vec2 p = vec2(dot(n, axis), dot(n, cross(origin, axis)));
    float ink = 0.0;
    for (int i = 0; i < 7; i++) {
        float key = float(i) + 7.0 * origin.y;
        float angle = float(i) * 0.898 + 0.55 * hash(key);
        vec2 along = vec2(cos(angle), sin(angle));
        vec2 q = vec2(dot(p,along), dot(p,vec2(-along.y,along.x)));
        if (q.x < -0.025 || abs(q.y) > 0.34) continue;
        float reach = damage * (0.48 + 0.48 * hash(key + 1.7));
        vec2 a = vec2(0);
        for (int j = 1; j <= 7; j++) {
            float k = key + float(j) * 3.39;
            vec2 b = vec2(float(j) * 0.112, (hash(k) - 0.5) * 0.17);
            float growth = clamp((reach - a.x) / (b.x - a.x), 0.0, 1.0);
            if (growth <= 0.0) break;
            float w = 0.008 * (1.0 - a.x / reach);
            ink = max(ink, fissure(q, a, mix(a,b,growth), w, aa) * growth);
            if ((j == 2 || j == 4) && reach > b.x) {
                float side = b.y > 0.0 ? 1.0 : -1.0;
                vec2 c = b + vec2(0.042, side * 0.103);
                vec2 e = c + vec2(0.088, side * 0.036);
                float fade = smoothstep(b.x, b.x + 0.12, reach);
                ink = max(ink, fade * max(fissure(q,b,c,w*0.55,aa), fissure(q,c,e,w*0.24,aa)));
            }
            a = b;
        }
    }
    return ink * (1.0 - smoothstep(0.74, 0.86, length(p)));
}

void main() {
    vec3 n = normalize(local);
    float facing = dot(normalize(normal), -normalize(view));
    float rim = pow(max(0.0, 1.0 - abs(facing)), 2.0);
    float aa = clamp(length(fwidth(n)) * 0.64, 0.001, 0.014);
    float crack = fracture(n, normalize(vec3(-0.45,0.32,1)), tint.a, aa);
    crack = max(crack, fracture(n, normalize(vec3(0.82,-0.55,0.74)), tint.a - 0.24, aa));
    crack = max(crack, fracture(n, normalize(vec3(0.3,0.5,-1)), tint.a - 0.12, aa));
    crack = max(crack, fracture(n, normalize(vec3(-1,-0.65,-0.45)), tint.a - 0.38, aa));
    crack *= mix(0.24, 1.0, smoothstep(-0.14, 0.14, facing));
    float wave = 0.5 + 0.5 * sin(32.0 * n.y + 2.5 * sin(n.x * 6.0 + n.z * 4.0));
    vec3 rgb = mix(tint.rgb, vec3(1.0), 0.33 * rim + 0.65 * crack);
    fragColor = vec4(rgb, min(1.0, 0.055 + 0.025 * wave + 0.52 * rim + 0.9 * crack));
}
