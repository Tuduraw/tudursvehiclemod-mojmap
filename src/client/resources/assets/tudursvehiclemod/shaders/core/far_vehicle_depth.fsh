#version 330

// client.farvehicle.FarVehiclePass's two depth passes. The first makes the depth the far vehicles are drawn against: the nearer of the game's own and the LOD terrain's. With RETURN_DEPTH, the second puts the vehicles drawn back into the game's depth.

uniform sampler2D SceneDepth;
uniform sampler2D LodDepth;
#ifdef RETURN_DEPTH
uniform sampler2D PassDepth;
#endif

layout(std140) uniform FarVehicleDepthInfo {
    // Pixel and stored depth to 1 / distance (FarVehiclePass.putInverseDistance()).
    vec4 SceneToInverse;
    vec4 LodToInverse;
    // 1 / distance to stored depth, as a + b / distance: the vehicles' own projection (x, y) and the scene's (z, w).
    vec4 InverseToDepth;
    // Whether there is LOD terrain; its depth where there is none; how much further away it counts as (blocks, fraction).
    vec4 Lod;
};

in vec2 texCoord;

out vec4 fragColor;

float inverseDistance(vec4 toInverse, float depth) {
    return dot(toInverse.xy, texCoord * 2.0 - 1.0) + (1.0 - depth) * toInverse.z + toInverse.w;
}

// The stored depth, in the vehicles' projection, of what is in front here; 1 for nothing.
float preparedDepth() {
    float depth = 1.0;
    float scene = texture(SceneDepth, texCoord).r;
    if (scene < 1.0) {
        depth = InverseToDepth.x + InverseToDepth.y * inverseDistance(SceneToInverse, scene);
    }
    if (Lod.x > 0.5) {
        float lod = texture(LodDepth, texCoord).r;
        if (lod != Lod.y) {
            float blocks = 1.0 / max(inverseDistance(LodToInverse, lod), 1.0e-7);
            blocks += max(Lod.z, blocks * Lod.w);
            depth = min(depth, InverseToDepth.x + InverseToDepth.y / blocks);
        }
    }
    return clamp(depth, 0.0, 1.0);
}

void main() {
    fragColor = vec4(0.0);
#ifdef RETURN_DEPTH
    float drawn = texture(PassDepth, texCoord).r;
    if (drawn >= preparedDepth() - 1.0e-7) {
        discard;
    }
    // Just short of 1, which would mean nothing is there.
    gl_FragDepth = clamp(InverseToDepth.z + InverseToDepth.w * (drawn - InverseToDepth.x) / InverseToDepth.y, 0.0, 0.9999999);
#else
    gl_FragDepth = preparedDepth();
#endif
}
