#version 330
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in ivec2 UV2;
out vec2 uv;
out vec4 shade;
out float flash;
flat out int trail;

void main() {
    float age = ColorModulator.x - float(UV2.x - 1) * ColorModulator.y / 30000.0;
    bool before = ColorModulator.x < 0.0;
    int chip = UV2.y >> 9;
    trail = chip == 4 ? 1 : 0;
    if (trail == 1) {
        bool wide = ColorModulator.w < 0.0;
        float tail = (wide ? 0.17 : 0.85) * (1.0 - 0.5*ModelOffset.x);
        if (before || age < 0.0 || age >= tail) {
            gl_Position = vec4(2.0,2.0,2.0,1.0);
            return;
        }
        float strength = 1.0 - smoothstep(0.0,tail,age);
        float head = 1.0 - smoothstep(0.0,0.035,age);
        vec4 eye = ModelViewMat * vec4(Position,1.0);
        eye.xy += UV0 * (1.6*strength + 2.3*head) * (1.0 - 0.60*ModelOffset.x);
        gl_Position = ProjMat * eye;
        uv = UV0;
        shade = vec4(mix(vec3(0.92,0.23,0.03),vec3(1.0,0.77,0.19),strength),1.0);
        flash = head;
        return;
    }
    if (chip == 0 ? (!before && age >= 0.0) : (before || age < 0.0 || age >= 0.32)) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }

    vec3 p = Position;
    flash = 0.0;
    if (chip != 0) {
        // One deterministic arc per piece, shared by all its vertices.
        vec3 local = vec3(UV2.y & 7, (UV2.y >> 3) & 7, (UV2.y >> 6) & 7) / 7.0 - 0.5;
        float seed = fract(float(UV2.x) * 0.618034 + float(chip) * 0.3247);
        float t = age / 0.32;
        float angle = seed * 6.2831853;
        float spin = angle + t * 5.0;
        vec3 offset = local * (0.13 + seed * 0.13) * (1.0 - smoothstep(0.48,1.0,t));
        offset.xz = mat2(cos(spin),sin(spin),-sin(spin),cos(spin)) * offset.xz;
        vec2 scatter = vec2(cos(angle),sin(angle)) * (0.16 + 1.25*t);
        float height = 0.32 + t * (4.0 + seed * 1.9 - 5.8*t);
        p += offset - local + vec3(scatter.x,height,scatter.y);
        flash = 0.64 * (1.0 - t);
    } else if (!before) {
        flash = smoothstep(-ColorModulator.z,0.0,age);
    }
    gl_Position = ProjMat * ModelViewMat * vec4(p, 1.0);
    uv = UV0;
    shade = Color;
}
