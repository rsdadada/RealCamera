package com.xtracr.realcamera.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerRenderer.class)
public abstract class MixinPlayerRenderer {
    @WrapOperation(method = "extractFlightData", at = @At(value = "INVOKE", target = "Ljava/lang/Math;acos(D)D"))
    private static double realcamera$fixVanillaFallFlying(double n, Operation<Double> original) {
        return original.call(Mth.clamp(n, -1.0, 1.0));
    }
}
