package com.xtracr.realcamera.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.util.Pair;
import com.xtracr.realcamera.RealCameraCore;
import com.xtracr.realcamera.compat.CompatibilityHelper;
import com.xtracr.realcamera.config.ConfigFile;
import com.xtracr.realcamera.util.CrosshairUtil;
import com.xtracr.realcamera.util.RaycastUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Predicate;

@Mixin(GameRenderer.class)
public abstract class MixinGameRenderer {
    @Shadow
    @Final
    private Minecraft minecraft;
    @Shadow
    @Final
    private Camera mainCamera;

    @WrapOperation(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/ProjectileUtil;getEntityHitResult(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;D)Lnet/minecraft/world/phys/EntityHitResult;"))
    private @Nullable EntityHitResult realcamera$wrapGetEntityHitResult(Entity except, Vec3 from, Vec3 _to, AABB box, Predicate<Entity> matching, double maxValue, Operation<EntityHitResult> original, Entity cameraEntity, double blockInteractionRange, double entityInteractionRange, float partialTicks) {
        if (!ConfigFile.config().dynamicCrosshair && RealCameraCore.isActive()) {
            double interactionRange = Math.max(blockInteractionRange, entityInteractionRange);
            Pair<Vec3, Vec3> fromAndTo = RaycastUtil.getFromAndTo(cameraEntity, interactionRange * interactionRange, partialTicks);
            Vec3 newFrom = fromAndTo.getFirst();
            Vec3 newTo = fromAndTo.getSecond();
            double sqDistance = newTo.distanceToSqr(newFrom);
            AABB newBox = cameraEntity.getBoundingBox().expandTowards(newTo.subtract(newFrom)).inflate(1.0, 1.0, 1.0);
            CrosshairUtil.capturedEntityHitResult = original.call(except, newFrom, newTo, newBox, matching, sqDistance);
        } else {
            CrosshairUtil.capturedEntityHitResult = original.call(except, from, _to, box, matching, maxValue);
        }
        return CrosshairUtil.capturedEntityHitResult;
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void realcamera$initialize(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        RealCameraCore.initialize(minecraft, renderLevel);
    }

    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V"))
    private void realcamera$atCameraUpdate(DeltaTracker deltaTracker, CallbackInfo ci) {
        Entity entity = minecraft.getCameraEntity();
        float partialTicks = deltaTracker.getGameTimeDeltaPartialTick(entity == null || !minecraft.level.tickRateManager().isEntityFrozen(entity));
        CompatibilityHelper.NEA_setDeltaTick(partialTicks);
        if (RealCameraCore.isActive() && !ConfigFile.config().isClassic) {
            minecraft.getEntityRenderDispatcher().prepare(mainCamera, minecraft.crosshairPickEntity);
            RealCameraCore.computeCamera(minecraft, partialTicks);
        }
    }
}
