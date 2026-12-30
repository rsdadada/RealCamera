package com.xtracr.realcamera.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.xtracr.realcamera.compat.YSMCompat;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

@Pseudo
@Mixin(targets = "com.elfmcys.yesstevemodel.geckolib3.geo.GeoEntityRenderer", remap = false)
abstract class MixinYsmVehicleRenderer {
    // OpenYSM's vehicle hook extracts a second time during entity submission.
    // Replacing an already mounted ETF state breaks the matching EMF pop.
    @WrapWithCondition(method = "*", require = 0, at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V"))
    private boolean realcamera$extractOnce(@Coerce Object renderer, Entity entity, EntityRenderState state, float partialTicks) {
        return !YSMCompat.isMountedState(renderer, entity, state);
    }
}
