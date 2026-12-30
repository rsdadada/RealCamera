package com.xtracr.realcamera.qa;

import com.mojang.blaze3d.platform.InputConstants;
import com.xtracr.realcamera.RealCameraCore;
import com.xtracr.realcamera.config.ConfigFile;
import com.xtracr.realcamera.config.ModConfig;
import com.xtracr.realcamera.gui.ModelViewScreen;
import com.xtracr.realcamera.util.CrosshairUtil;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Locale;

/** Loaded only by the standalone test client. No input is sent to the desktop. */
public final class ClientProbe {
    private static final boolean BENCH = false;
    private static final boolean FREECAM = false;
    private static final long START = System.nanoTime();
    private static final long[] FRAMES = new long[BENCH ? 100_000 : 2400];
    private static final long WARMUP = BENCH ? 2_000_000_000L : 500_000_000L;
    private static final long WINDOW = BENCH ? 10_000_000_000L : 3_000_000_000L;
    private static final Vec3 UNPROJECTED = new Vec3(0, 0, 0);
    private static final com.sun.management.ThreadMXBean THREADS = BENCH
            ? ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class) : null;
    private static long cpuStart, bytesStart;
    private static long start, previous, progress = START;
    private static int phase, count, freecamStep;
    private static boolean busy;
    private static Screen preview;

    public static void afterFrame(Minecraft game) {
        if (busy || phase < 0) return;
        busy = true;
        try {
            if (phase == 0 && !new File(game.gameDirectory, ".realcamera-test").isFile())
                throw new IllegalStateException("Missing test directory marker");
            long now = System.nanoTime();
            if (now - progress > 15_000_000_000L) {
                System.out.println("RC_TEST waiting phase=" + phase + " screen=" + GameAdapter.screen(game)
                        + " ready=" + GameAdapter.ready(game));
                progress = now;
            }
            if (now - START > 180_000_000_000L)
                throw new IllegalStateException("Timeout at " + GameAdapter.screen(game));
            if (phase == 1 && GameAdapter.backUpTestWorld(game)) return;
            step(game, now);
        } catch (Throwable error) {
            System.err.println("RC_TEST FAIL phase=" + phase + " " + error);
            error.printStackTrace();
            phase = -1;
            game.stop();
        } finally {
            busy = false;
        }
    }

    private static void next(long now) {
        phase++;
        start = previous = now;
        count = 0;
        System.out.println("RC_TEST phase=" + phase);
    }

    private static void check(boolean condition, String problem) {
        if (!condition) throw new IllegalStateException(problem);
    }

    // Previous releases returned BindTarget.EMPTY on failure, newer ones return a nullable identifier.
    static boolean bound() {
        try {
            Object target = RealCameraCore.class.getMethod("currentTarget").invoke(null);
            if (target == null) return false;
            if (!target.getClass().getName().endsWith(".BindTarget")) return true;
            return !(boolean) target.getClass().getMethod("isEmpty").invoke(target);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void state(Minecraft game, boolean active, boolean rendering) {
        check(RealCameraCore.isActive() == active, "active mismatch");
        check(RealCameraCore.isRendering() == rendering, "player render mismatch");
        Vec3 p = GameAdapter.camera(game);
        if (!Double.isFinite(p.x + p.y + p.z) || p.distanceToSqr(game.player.position()) >= 100)
            throw new IllegalStateException("invalid camera " + p);
    }

    private static void measure(Minecraft game, long now, boolean active) {
        if (now - start > WARMUP) {
            state(game, active, active);
            if (count == 0) {
                if (active) check(bound(), "no target");
                if (BENCH) {
                    cpuStart = THREADS.getCurrentThreadCpuTime();
                    bytesStart = THREADS.getCurrentThreadAllocatedBytes();
                }
            }
            FRAMES[count++] = now - previous;
        }
        previous = now;
    }

    private static boolean report(String mode, long now) {
        if (count < FRAMES.length && now - start < WARMUP + WINDOW) return false;
        check(count >= 10, "too few samples");
        if (BENCH) {
            double cpu = (THREADS.getCurrentThreadCpuTime() - cpuStart) / 1e6 / count;
            double bytes = (double) (THREADS.getCurrentThreadAllocatedBytes() - bytesStart) / count;
            System.out.printf(Locale.ROOT, "RC_TEST render-thread mode=%s cpuMs=%.4f bytes=%.0f%n", mode, cpu, bytes);
        }
        Arrays.sort(FRAMES, 0, count);
        System.out.printf(Locale.ROOT, "RC_TEST frames mode=%s n=%d p50=%.4f p95=%.4f p99=%.4f ms%n",
                mode, count, FRAMES[count / 2] / 1e6, FRAMES[count * 95 / 100] / 1e6, FRAMES[count * 99 / 100] / 1e6);
        return true;
    }

    private static void switchFreecam(Minecraft game, boolean enable) throws ReflectiveOperationException {
        var freecam = Class.forName("net.xolt.freecam.Freecam");
        var enabled = freecam.getMethod("isEnabled");
        check((boolean) enabled.invoke(null) != enable, "Unexpected Freecam state");
        state(game, enable, enable);
        freecam.getMethod("toggle").invoke(null);
        check((boolean) enabled.invoke(null) == enable, "Freecam did not toggle");
    }

    private static void step(Minecraft game, long now) throws ReflectiveOperationException {
        long ms = (now - start) / 1_000_000;
        if (phase == 0) {
            if (GameAdapter.proceedAfterWarnings(game)) return;
            if (!(GameAdapter.screen(game) instanceof TitleScreen) || !GameAdapter.ready(game)) return;
            game.options.pauseOnLostFocus = false;
            game.options.setCameraType(CameraType.FIRST_PERSON);
            ConfigFile.config().enabled = false;
            ConfigFile.config().isClassic = false;
            ConfigFile.config().dynamicCrosshair = false;
            ConfigFile.config().renderModel = true;
            ConfigFile.save();
            next(now);
            GameAdapter.enter(game);
            return;
        }
        if (phase == 1) {
            if (game.player == null || game.level == null || game.player.tickCount < 60 || GameAdapter.screen(game) != null) return;
            // @WARMUP@
            game.player.setXRot(82);
            game.player.setYRot(0);
            next(now);
            return;
        }
        ModConfig config = ConfigFile.config();
        switch (phase) {
            case 2 -> {
                if (ms < (BENCH ? 5000 : 1500)) return;
                state(game, false, false);
                GameAdapter.capture(game, "off");
                KeyMapping.click(InputConstants.getKey("key.keyboard.f6"));
            }
            case 3 -> {
                if (ms < 1200) return;
                check(config.enabled, "F6 did not enable camera");
                state(game, true, true);
                check(bound(), "missing binding");
                System.out.println("RC_TEST bound camera=" + GameAdapter.camera(game) + " pitch=" + GameAdapter.pitch(game));
                check(GameAdapter.pitch(game) > 45, "Camera could not look down");
                GameAdapter.capture(game, "bound");
                config.dynamicCrosshair = true;
                // The projection hook must replace this sentinel even for an exactly centered hit.
                CrosshairUtil.offset = UNPROJECTED;
            }
            case 4 -> {
                game.player.setYRot((float) (ms * 0.1));
                if (ms < 900) return;
                state(game, true, true);
                Vec3 offset = CrosshairUtil.offset;
                check(offset != UNPROJECTED && Double.isFinite(offset.lengthSqr()), "Missing crosshair projection");
                check(game.hitResult != null && game.hitResult.getType() != HitResult.Type.MISS, "Lost ground target");
                System.out.println("RC_TEST crosshair hit=" + game.hitResult.getType() + " offset=" + offset);
                config.dynamicCrosshair = false;
                config.renderModel = false;
            }
            case 5 -> {
                if (ms < 350) return;
                state(game, true, false);
                config.renderModel = true;
                config.isClassic = true;
            }
            case 6 -> {
                if (ms < 600) return;
                state(game, true, true);
                GameAdapter.capture(game, "classic");
                config.isClassic = false;
                game.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
            case 7 -> {
                if (ms < 500) return;
                state(game, false, false);
                GameAdapter.capture(game, "third");
                game.options.setCameraType(CameraType.FIRST_PERSON);
            }
            case 8 -> {
                if (ms < 600) return;
                if (FREECAM && freecamStep < 2) {
                    switchFreecam(game, freecamStep++ == 0);
                    start = now;
                    return;
                }
                state(game, true, true);
                if (FREECAM) {
                    check(bound(), "Lost target after Freecam");
                    System.out.println("RC_TEST Freecam suspended and resumed binding");
                }
                preview = new ModelViewScreen();
                GameAdapter.screen(game, preview);
            }
            case 9 -> {
                if (ms < 900) return;
                check(GameAdapter.screen(game) == preview, "model view lost");
                GameAdapter.capture(game, "model");
                preview.onClose();
                preview = GameAdapter.config();
                if (preview != null) GameAdapter.screen(game, preview);
            }
            case 10 -> {
                if (ms < 600) return;
                if (preview != null) {
                    check(GameAdapter.screen(game) == preview, "settings screen lost");
                    GameAdapter.capture(game, "settings");
                    GameAdapter.screen(game, null);
                    preview = null;
                }
                game.player.setYRot(0);
                game.player.setXRot(82);
            }
            case 11 -> {
                if (ms < (BENCH ? 5000 : 1500)) return;
                state(game, true, true);
            }
            case 12, 13, 14, 15 -> {
                boolean active = phase == 12 || phase == 15;
                measure(game, now, active);
                if (!report(active ? "bound" : "off", now)) return;
                config.enabled = phase == 14 || phase == 15;
                if (phase == 15) KeyMapping.click(InputConstants.getKey("key.keyboard.f6"));
            }
            case 16 -> {
                if (ms < 600) return;
                state(game, false, false);
                check(!config.enabled, "F6 did not disable camera");
                System.out.println("RC_TEST PASS");
                phase = -1;
                game.stop();
                return;
            }
            default -> throw new IllegalStateException();
        }
        next(now);
    }
}
