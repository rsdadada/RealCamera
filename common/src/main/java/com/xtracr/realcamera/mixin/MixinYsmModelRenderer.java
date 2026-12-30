package com.xtracr.realcamera.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.xtracr.realcamera.renderer.MultiVertexCatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.elfmcys.yesstevemodel.geckolib3.geo.NativeModelRenderer", remap = false)
abstract class MixinYsmModelRenderer {
    // Only the vertex-consumer path exposes all faces and UVs. Keep the configured
    // GPU and shader paths for every render outside Real Camera's own capture.
    @ModifyExpressionValue(method = "renderMesh*", require = 0, at = @At(value = "INVOKE",
            target = "Lcom/elfmcys/yesstevemodel/NativeLibLoader;isLoaded()Z"))
    private static boolean realcamera$useVertexConsumer(boolean nativeRenderer, VertexConsumer consumer) {
        return nativeRenderer && !(consumer instanceof MultiVertexCatcher.CaptureBuilder);
    }
}
