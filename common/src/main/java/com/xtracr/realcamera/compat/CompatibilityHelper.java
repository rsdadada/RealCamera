package com.xtracr.realcamera.compat;

import com.xtracr.realcamera.RealCamera;
import com.xtracr.realcamera.RealCameraCore;
import com.xtracr.realcamera.api.RealCameraAPI;
import com.xtracr.realcamera.config.ConfigFile;
import com.xtracr.realcamera.mixin.accessor.CameraAccessor;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.lang.invoke.MethodHandleProxies;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.BooleanSupplier;

public class CompatibilityHelper {
    private static PlatformHelper platformHelper;
    private static Method NEA_playerTransformer_setDeltaTick;
    private static Field NEA_NEAnimationsLoader_INSTANCE;
    private static Field NEA_NEAnimationsLoader_playerTransformer;
    private static Field SBW_ClientEventHandler_zoomTime;
    private static Class<?> SBW_VehicleEntity;
    private static Method TACZ_fromLocalPlayer;
    private static Method TACZ_getAimingProgress;

    public static void initialize(PlatformHelper platformHelper) {
        CompatibilityHelper.platformHelper = platformHelper;
        LegacyBindingMode.register();
        if (isModLoaded("entity_model_features")) EMFCompat.initialize();
        if (isModLoaded("yes_steve_model") || isModLoaded("ysm")) YSMCompat.register();
        if (isModLoaded("firstperson")) try {
            // Only suppress the second body while Real Camera draws its own.
            Class<?> api = Class.forName("dev.tr7zw.firstperson.api.FirstPersonAPI");
            Class<?> handler = Class.forName("dev.tr7zw.firstperson.api.ActivationHandler");
            var isRendering = MethodHandles.lookup().findStatic(RealCameraCore.class, "isRendering", MethodType.methodType(boolean.class));
            api.getMethod("registerPlayerHandler", Object.class).invoke(null, MethodHandleProxies.asInterfaceInstance(handler, isRendering));
        } catch (ReflectiveOperationException | IllegalArgumentException | LinkageError e) {
            RealCamera.LOGGER.warn("Unable to register the First-person Model activation handler", e);
        }
        if (isModLoaded("cpm")) try {
            // CPM already detects the visible body. Use the same pose when sampling the camera target.
            Class<?> profile = Class.forName("com.tom.cpm.client.PlayerProfile");
            profile.getMethod("addInFirstPerson", BooleanSupplier.class).invoke(null, (BooleanSupplier) RealCameraAPI::isRenderInCompute);
        } catch (NoSuchMethodException ignored) {
            // Older CPM versions do not support first-person pose providers.
        } catch (ReflectiveOperationException | LinkageError e) {
            RealCamera.LOGGER.warn("Unable to register the CPM first-person pose provider", e);
        }
        if (isModLoaded("freecam")) try {
            Class<?> FC_Freecam = Class.forName("net.xolt.freecam.Freecam");
            Method FC_Freecam_isEnabled = FC_Freecam.getDeclaredMethod("isEnabled");
            DisableHelper.MAIN_FEATURE.registerOr(player -> {
                try {
                    return (boolean) FC_Freecam_isEnabled.invoke(null);
                } catch (Exception ignored) {
                    return false;
                }
            });
        } catch (Exception e) {
            RealCamera.LOGGER.warn("Compatibility with Freecam is outdated: [{}] {}", e.getClass().getName(), e.getMessage());
        }
        if (isModLoaded("notenoughanimations")) try {
            Class<?> NEA_NEAnimationsLoader = Class.forName("dev.tr7zw.notenoughanimations.NEAnimationsLoader");
            Class<?> NEA_PlayerTransformer = Class.forName("dev.tr7zw.notenoughanimations.logic.PlayerTransformer");
            NEA_playerTransformer_setDeltaTick = NEA_PlayerTransformer.getDeclaredMethod("setDeltaTick", float.class);
            NEA_NEAnimationsLoader_INSTANCE = NEA_NEAnimationsLoader.getDeclaredField("INSTANCE");
            NEA_NEAnimationsLoader_playerTransformer = NEA_NEAnimationsLoader.getDeclaredField("playerTransformer");
        } catch (Exception e) {
            RealCamera.LOGGER.warn("Compatibility with Not Enough Animations is outdated: [{}] {}", e.getClass().getName(), e.getMessage());
        }
        if (isModLoaded("superbwarfare")) try {
            Class<?> SBW_ClientEventHandler = Class.forName("com.atsuishio.superbwarfare.event.ClientEventHandler");
            SBW_ClientEventHandler_zoomTime = SBW_ClientEventHandler.getDeclaredField("zoomTime");
            SBW_VehicleEntity = Class.forName("com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity");
            DisableHelper.MAIN_FEATURE.registerOrInBinding(player -> CompatibilityHelper.SBW_gunsIsZooming());
            DisableHelper.MAIN_FEATURE.registerOrInBinding(CompatibilityHelper::SBW_isDrivingVehicle);
        } catch (Exception e) {
            RealCamera.LOGGER.warn("Compatibility with SuperbWarfare is outdated: [{}] {}", e.getClass().getName(), e.getMessage());
        }
        if (isModLoaded("tacz")) try {
            Class<?> operator = Class.forName("com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator");
            TACZ_fromLocalPlayer = operator.getMethod("fromLocalPlayer", LocalPlayer.class);
            TACZ_getAimingProgress = operator.getMethod("getClientAimingProgress", float.class);
            DisableHelper.MAIN_FEATURE.registerOrInBinding(CompatibilityHelper::TACZ_gunsIsAiming);
        } catch (Exception e) {
            RealCamera.LOGGER.warn("Compatibility with TACZ is outdated: [{}] {}", e.getClass().getName(), e.getMessage());
        }
    }

    private static boolean SBW_gunsIsZooming() {
        try {
            return SBW_ClientEventHandler_zoomTime.getDouble(null) > 0;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean SBW_isDrivingVehicle(Player player) {
        try {
            Entity vehicle = player.getVehicle();
            return vehicle != null && SBW_VehicleEntity.isAssignableFrom(vehicle.getClass());
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean TACZ_gunsIsAiming(Player player) {
        if (TACZ_getAimingProgress == null || !(player instanceof LocalPlayer localPlayer)) return false;
        try {
            Object operator = TACZ_fromLocalPlayer.invoke(null, localPlayer);
            return operator != null && (float) TACZ_getAimingProgress.invoke(operator, Minecraft.getInstance().getFrameTime()) > 0;
        } catch (ReflectiveOperationException | IllegalArgumentException | LinkageError e) {
            TACZ_getAimingProgress = null;
            RealCamera.LOGGER.warn("Unable to read TaCZ aiming progress", e);
            return false;
        }
    }

    public static void NEA_setDeltaTick(float deltaTick) {
        if (NEA_playerTransformer_setDeltaTick != null) try {
            Object INSTANCE = NEA_NEAnimationsLoader_INSTANCE.get(null);
            Object playerTransformer = NEA_NEAnimationsLoader_playerTransformer.get(INSTANCE);
            NEA_playerTransformer_setDeltaTick.invoke(playerTransformer, deltaTick);
        } catch (Exception ignored) {
        }
    }

    public static void forceSetCameraPos(Camera camera) {
        if (RealCameraCore.isActive() && !ConfigFile.config().isClassic) {
            ((CameraAccessor) camera).invokeSetPosition(RealCameraCore.getCameraPos(camera.getPosition()));
        }
    }

    public static boolean isModLoaded(String modId) {
        return platformHelper.isModLoaded(modId);
    }
}