#version 330
uniform sampler2D Sampler0;
in vec2 uv;
in vec4 shade;
in float flash;
flat in int trail;
out vec4 fragColor;

void main() {
    if (trail == 1) {
        float r = dot(uv,uv);
        if (r > 1.0) discard;
        fragColor = mix(shade,vec4(1.0,0.99,0.84,1.0),flash*(1.0-r));
        return;
    }
    vec4 texel = texture(Sampler0,uv) * shade;
    if (texel.a < 0.1) discard;
    vec3 hot = texel.rgb * vec3(1.22,1.0,0.72) + vec3(0.54,0.31,0.07);
    fragColor = vec4(mix(texel.rgb,hot,flash),texel.a);
}
