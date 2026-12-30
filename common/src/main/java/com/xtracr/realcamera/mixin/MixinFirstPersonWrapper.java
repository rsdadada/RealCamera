package com.xtracr.realcamera.mixin;

import com.xtracr.realcamera.RealCameraCore;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.tr7zw.firstperson.MinecraftWrapper", remap = false)
public abstract class MixinFirstPersonWrapper {
    // In 2.2.3 the shadow pass still uses the last offset after the body was disabled.
    @Inject(method = "getOffset", at = @At("HEAD"), cancellable = true, require = 0)
    private void realcamera$skipStaleOffset(CallbackInfoReturnable<Vec3> cir) {
        if (RealCameraCore.isRendering()) cir.setReturnValue(Vec3.ZERO);
    }
}
