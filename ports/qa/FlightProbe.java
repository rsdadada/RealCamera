package com.xtracr.rcprobe;

import com.xtracr.realcamera.RealCameraCore;
import com.xtracr.realcamera.config.ConfigFile;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/** The resource pack and optional shader stay in the local QA instance. */
public final class FlightProbe {
    private static final boolean SHADERS = false;
    private static final StringBuilder results = new StringBuilder("mode,tick,frame,y,dy,torso,legL,legR,deltaL,deltaR,heightVelocity,verticalVelocity,frameID,playerLoaded,velocityY,rlty,llty,bty\n");
    private static Method variables;
    private static Object iris;
    private static int start, mode = -1, frames, lastTick = -1, samples, changed, shadows, shadowChanges;
    private static final Map<String, Float> sample = new HashMap<>(), pass = new HashMap<>();
    private static boolean inSample, inShadow;
    private static double high, low, maxDeviation, maxRate, minAnimation, maxAnimation;
    private static boolean ascended, stopped, descended;
    private static final boolean CONTROL = false;
    private static final boolean THIRD_ONLY = false;
    private static ModelPart torso, legL, legR;
    private static double body, left, right;
    private static int measured, measuredLeft, measuredRight;
    private static boolean warmed;

    public static void measure(ModelPart part) {
        if (mode < 0 || inShadow || inSample) return;
        if (part == torso) {
            body = part.y;
            measured++;
        } else if (part == legL) {
            left = part.y;
            measuredLeft++;
        } else if (part == legR) {
            right = part.y;
            measuredRight++;
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Float> state() {
        try {
            return (Map<String, Float>) variables.invoke(Minecraft.getInstance().player);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void beforeSample() {
        if (mode != 1) return;
        sample.clear();
        sample.putAll(state());
        inSample = true;
    }

    public static void afterSample() {
        if (!inSample) return;
        samples++;
        if (!sample.equals(state())) changed++;
        inSample = false;
    }

    public static void beforeShadow() {
        if (mode < 0 || inShadow) return;
        pass.clear();
        pass.putAll(state());
        inShadow = true;
    }

    public static void afterShadow() {
        if (!inShadow) return;
        shadows++;
        if (!pass.equals(state())) shadowChanges++;
        inShadow = false;
    }

    @SuppressWarnings("rawtypes")
    private static void begin(Minecraft game, int next) {
        mode = next;
        frames = samples = changed = shadows = shadowChanges = 0;
        maxDeviation = maxRate = 0;
        high = low = 10; // Exclude the teleport from the measured distance.
        ascended = stopped = descended = false;
        measured = measuredLeft = measuredRight = 0;
        minAnimation = maxAnimation = 0;
        Object renderer = game.getEntityRenderDispatcher().getRenderer(game.player);
        check(renderer instanceof LivingEntityRenderer, "Unknown player renderer");
        HumanoidModel model = (HumanoidModel) ((LivingEntityRenderer) renderer).getModel();
        torso = model.body;
        legL = model.leftLeg;
        legR = model.rightLeg;
        System.out.println("RC_TEST torso model=" + torso.getClass().getName());
        start = game.player.tickCount;
        lastTick = -1;
        if (!THIRD_ONLY) ConfigFile.config().enabled = next == 1;
        game.options.setCameraType(next == 1 ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_FRONT);
        game.player.setYRot(180);
        game.player.setXRot(next == 1 ? 88 : 0);
        game.player.getAbilities().flying = true;
        game.player.getAbilities().setFlyingSpeed(0.12f);
        game.player.onUpdateAbilities();
        game.player.setDeltaMovement(0, 0, 0);
        game.player.connection.sendCommand("tp @s 0 10 0");
        System.out.println("RC_TEST flight begin=" + mode);
    }

    private static Float get(Map<String, Float> map, String name) {
        return map.getOrDefault("var." + name, map.get(name));
    }

    @SuppressWarnings("rawtypes")
    static void step(Minecraft game, long now) throws Exception {
        if (mode == -2 || game.player == null || game.level == null || game.player.tickCount < 80 || GameAdapter.screen(game) != null) return;
        if (mode < 0) {
            check(game.player.getAbilities().mayfly, "Creative mode required");
            // Detailed Animations Reworked only enables height-driven animation
            // after the character has walked or crouched.
            if (!warmed) {
                warmed = true;
                start = game.player.tickCount;
                game.player.getAbilities().flying = false;
                game.player.onUpdateAbilities();
                game.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                game.player.connection.sendCommand("tp @s 0 -60 0");
                game.options.keyUp.setDown(true);
                game.options.keyShift.setDown(true);
                return;
            }
            if (game.player.tickCount - start < 32) return;
            game.options.keyUp.setDown(false);
            game.options.keyShift.setDown(false);
            variables = game.player.getClass().getMethod("emf$getVariableMap");
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                iris = api.getMethod("getInstance").invoke(null);
                boolean enabled = (boolean) api.getMethod("isShaderPackInUse").invoke(iris);
                System.out.println("RC_TEST Iris shaders=" + enabled);
                check(enabled == SHADERS, "Shader pack did not match test");
            } catch (ClassNotFoundException e) {
                check(!SHADERS, "Iris not loaded");
            }
            begin(game, 0);
            return;
        }
        int t = game.player.tickCount - start;
        if (t < 10) {
            game.player.setYRot(180);
            // Start both views facing the same way, independent of the saved world's yaw.
            game.player.yHeadRot = game.player.yHeadRotO = 180;
            game.player.yBodyRot = game.player.yBodyRotO = 180;
            game.player.setXRot(mode == 1 ? 88 : 0);
            return;
        }
        boolean up = t >= 20 && t < 48, down = t >= 70 && t < 98;
        game.options.keyJump.setDown(up);
        game.options.keyShift.setDown(down);
        if (frames == 0) {
            System.out.println("RC_TEST EMF variables=" + state().size() + " playerLoaded=" + get(state(), "player_loaded"));
            check(state().size() >= 20, "Player animation did not run");
            check(!Float.valueOf(0).equals(get(state(), "player_loaded")), "Animation did not enable height tracking");
        }
        if (t == 15 || t == 40 || t == 64 || t == 90 || t == 114) {
            if (lastTick != t) GameAdapter.capture(game, "flight-" + mode + "-" + t);
        }
        lastTick = t;
        check(game.player.getAbilities().flying, "Flight ended");
        if (!THIRD_ONLY) check(RealCameraCore.isActive() == (mode == 1), "Camera state mismatch in flight");
        if (!THIRD_ONLY && mode == 1) {
            check(RealCameraCore.isRendering(), "Body disabled in flight");
            if (!CONTROL) check(GameAdapter.pitch(game) > 45, "Camera could not look down " + GameAdapter.pitch(game));
        }
        double y = game.player.getY(), speed = game.player.getDeltaMovement().y;
        if (up && speed > 0.15) ascended = true;
        if (ascended && t > 55 && t < 70 && Math.abs(speed) < 0.01) stopped = true;
        if (stopped && down && speed < -0.15) descended = true;
        double dl = left - body - 12, dr = right - body - 12;
        check(Double.isFinite(body + left + right + y), "Invalid pose");
        high = Math.max(high, y);
        low = Math.min(low, y);
        maxDeviation = Math.max(maxDeviation, Math.max(Math.abs(dl), Math.abs(dr)));
        maxRate = Math.max(maxRate, Math.abs(speed));
        var map = state();
        // V1.15 drives the leg pivots directly. V0.19 uses a separate vertical
        // velocity variable and can keep the vanilla pivots at rest throughout.
        Float velocity = get(map, "VelocityY");
        double motion = velocity == null ? dl : velocity;
        minAnimation = Math.min(minAnimation, motion);
        maxAnimation = Math.max(maxAnimation, motion);
        results.append(mode).append(',').append(t).append(',').append(frames++).append(',')
                .append(y).append(',').append(speed).append(',').append(body).append(',')
                .append(left).append(',').append(right).append(',').append(dl).append(',').append(dr).append(',')
                .append(get(map, "HeightVelocity")).append(',').append(get(map, "VerticalVelocity1")).append(',')
                .append(get(map, "LastFrameCount")).append(',').append(get(map, "player_loaded")).append(',')
                .append(get(map, "VelocityY")).append(',').append(get(map, "rlty")).append(',')
                .append(get(map, "llty")).append(',').append(get(map, "bty")).append('\n');
        if (t < 120) return;
        System.out.println("RC_TEST flight mode=" + mode + " frames=" + frames + " distance=" + (high - low)
                + " speed=" + maxRate + " maxLegDelta=" + maxDeviation + " measured=" + measured + " samples=" + samples
                + " sampleChanges=" + changed + " shadows=" + shadows + " shadowChanges=" + shadowChanges
                + " minAnimation=" + minAnimation + " maxAnimation=" + maxAnimation + " pitch=" + GameAdapter.pitch(game)
                + " headYaw=" + game.player.yHeadRot + " bodyYaw=" + game.player.yBodyRot);
        Files.writeString(new File(game.gameDirectory, "flight.csv").toPath(), results);
        check(high - low > 6 && descended, "Ascent, stop and descent were not completed");
        check(Math.min(measured, Math.min(measuredLeft, measuredRight)) > 10, "Missing torso or leg transforms");
        if (THIRD_ONLY) {
            mode = -2;
            System.out.println("RC_TEST PASS");
            game.stop();
        } else if (mode == 0) {
            begin(game, 1);
        } else {
            check(samples > 10, "No camera sampling observed");
            if (SHADERS) check(shadows > 0, "No Iris shadow pass observed");
            if (!CONTROL) {
                check(changed == 0, "Camera sampling leaked animation state");
                check(shadowChanges == 0, "Iris shadow pass leaked animation state");
                check(minAnimation < -0.05 && maxAnimation > 0.05, "Vertical animation was frozen");
                // The third-person control can itself show a broken pose on some versions.
                check(maxDeviation <= 6, "Leg displacement exceeded half a leg");
            }
            ConfigFile.config().enabled = false;
            mode = -2;
            System.out.println("RC_TEST PASS");
            game.stop();
        }
    }
}
