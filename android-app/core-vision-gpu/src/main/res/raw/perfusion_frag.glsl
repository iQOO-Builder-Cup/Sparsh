#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision mediump float;
uniform samplerExternalOES uCamTex;
uniform float uBaselineIndex; // Mean log(R/G) of user's own healthy reference patch
uniform float uOverlayAlpha;  // 0.0..0.65 (slider toggleable in UI)
uniform float uSensitivity;   // Default 3.5
in vec2 vTexCoord;
out vec4 fragColor;

void main() {
    vec3 srgb = texture(uCamTex, vTexCoord).rgb;
    // Approximate linearization (exact identity tonemap used on shutter pair)
    vec3 lin = pow(max(srgb, vec3(1e-4)), vec3(2.2));
    float glare = step(0.95, max(srgb.r, max(srgb.g, srgb.b)));
    float idx = log(lin.r / max(lin.g, 1e-4));
    float delta = clamp((idx - uBaselineIndex) * uSensitivity, -1.0, 1.0);
    // Cool blue = blanched/lower relative perfusion, neutral = baseline, warm coral = elevated relative perfusion
    vec3 heat = delta >= 0.0
        ? mix(vec3(0.1, 0.85, 0.55), vec3(0.95, 0.25, 0.2), delta)
        : mix(vec3(0.1, 0.85, 0.55), vec3(0.2, 0.55, 0.95), -delta);
    float alpha = uOverlayAlpha * (1.0 - glare) * smoothstep(0.10, 0.45, abs(delta));
    fragColor = vec4(mix(srgb, heat, alpha), 1.0);
}
