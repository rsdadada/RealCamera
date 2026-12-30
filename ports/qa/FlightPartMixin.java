package com.xtracr.rcprobe.mixin;

import com.xtracr.rcprobe.FlightProbe;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// EMF resets the model after drawing. Measure pivots while the transforms are applied.
@Mixin(ModelPart.class)
abstract class FlightPartMixin {
    @Inject(method = "translateAndRotate", at = @At("HEAD"))
    private void realcamera$measurePart(CallbackInfo ci) {
        FlightProbe.measure((ModelPart) (Object) this);
    }
}
