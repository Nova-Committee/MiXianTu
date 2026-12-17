#version 330
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
out vec3 normal;
out vec3 local;
out vec3 view;
out vec4 tint;

void main() {
    local = vec3(cos(UV0.x) * cos(UV0.y), sin(UV0.y), sin(UV0.x) * cos(UV0.y));
    vec4 p = ModelViewMat * vec4(Position, 1.0);
    normal = mat3(ModelViewMat) * Normal;
    view = p.xyz;
    tint = Color;
    gl_Position = ProjMat * p;
    // Keep distant shell caps at sky depth without moving their projected edges or changing near clipping.
    gl_Position.z = min(gl_Position.z, gl_Position.w);
}
