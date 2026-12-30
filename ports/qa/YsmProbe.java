package com.xtracr.rcprobe;

import com.xtracr.realcamera.RealCameraCore;
import com.xtracr.realcamera.config.ConfigFile;
import com.xtracr.realcamera.gui.ModelAnalyser;
import com.xtracr.realcamera.gui.ModelViewScreen;
import com.xtracr.realcamera.renderer.state.ModelSnapshot;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;

/** Exercise the packaged editor, its own hit tests, Save action and the active camera. */
public final class YsmProbe {
    private static final String MODEL = "wine_fox/03_astronaut";
    private static final String TARGET = "rc_ysm_test";
    private static final boolean REOPEN = false;
    private static long start;
    private static int phase;
    private static ModelViewScreen preview;
    private static List<ModelSnapshot> current = List.of();
    private static Vec3 forward;
    private static int tracked;

    public static void observe(List<ModelSnapshot> records) {
        current = records;
    }

    private static void check(boolean test, String message) {
        if (!test) throw new IllegalStateException(message);
    }

    private static Object widget(String name) throws Exception {
        Field field = ModelViewScreen.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(preview);
    }

    @SuppressWarnings("unchecked")
    private static void select(int mode) throws Exception {
        var pick = ModelViewScreen.class.getDeclaredMethod("computeFocusedPrimitives",
                ModelAnalyser.class, List.class, List.class, int.class, int.class);
        pick.setAccessible(true);
        ((CycleButton<Integer>) widget("selectingButton")).setValue(mode);
        // Scan from the head center to find two non-parallel surfaces on the visible model.
        for (int radius = 0; radius <= 42; radius += 3) {
            for (int dy = -radius; dy <= radius; dy += 3) {
                for (int dx = -radius; dx <= radius; dx += 3) {
                    if (Math.max(Math.abs(dx), Math.abs(dy)) != radius) continue;
                    int x = 240 + dx, y = (mode == 1 ? 73 : 88) + dy;
                    var analyser = new ModelAnalyser();
                    analyser.computeFocusedOnModel(current, x, y, 0);
                    var faces = analyser.getFocusedPolyhedron();
                    if (faces.length == 0 || !analyser.getFocusedTextureId().contains("yes_steve_model")) continue;
                    var normal = faces[0].faceNormal();
                    if (mode != 1 && (normal.z > -0.8 || Math.abs(normal.x) > 0.12)) continue;
                    if (mode == 1 && (normal.y < 0.75 || Math.abs(normal.x) > 0.15 || Math.abs(normal.dot(forward)) > 0.35)) continue;
                    if (mode == 0) forward = normal;
                    pick.invoke(preview, new ModelAnalyser(), current, current, x, y);
                    check(preview.leftClickedWithModifier(x, y), "Surface not selectable");
                    System.out.println("RC_TEST YSM selected " + mode + " at " + x + "," + y + " normal=" + normal);
                    return;
                }
            }
        }
        throw new IllegalStateException("No suitable surface for direction " + mode);
    }

    private static void save() throws Exception {
        ((EditBox) widget("pathField")).setValue(TARGET);
        ((EditBox) widget("priorityField")).setValue("50");
        String texture = ((EditBox) widget("textureIdField")).getValue();
        check(texture.contains("yes_steve_model"), "wrong texture " + texture);
        System.out.println("RC_TEST YSM texture=" + texture);
        Button save = preview.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getMessage().getString().equalsIgnoreCase("Save")).findFirst().orElseThrow();
        save.onPress(new KeyEvent(257, 0, 0));
    }

    static void step(Minecraft game, long now) throws Exception {
        if (game.getSingleplayerServer() == null || game.player == null || game.player.tickCount < 110) return;
        int ms = (int) ((now - start) / 1_000_000L);
        switch (phase) {
            case 0 -> {
                game.player.connection.sendCommand("ysm model set @s \"" + MODEL + "\" skin");
                // Keep a second entity in the front camera's frustum on every run.
                game.player.connection.sendCommand("execute unless entity @e[tag=rc_camera_probe] run summon "
                        + "minecraft:sheep ~3 ~ ~5 {Tags:[\"rc_camera_probe\"],NoAI:1b}");
            }
            case 1 -> {
                if (ms < 4000) return;
                Class<?> playerData = Class.forName("com.elfmcys.yesstevemodel.capability.PlayerCapability");
                Object data = ((Optional<?>) playerData.getMethod("get", Player.class).invoke(null, game.player)).orElseThrow();
                Object modelId = data.getClass().getMethod("getModelId").invoke(data);
                System.out.println("RC_TEST YSM model=" + modelId);
                check(MODEL.equals(modelId), "YSM did not equip requested model");
                game.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                game.player.setXRot(0);
                game.player.setYRot(180);
                game.player.yBodyRot = game.player.yHeadRot = 180;
            }
            case 2 -> {
                if (ms < 1200) return;
                GameAdapter.capture(game, "ysm-third");
                game.options.setCameraType(CameraType.FIRST_PERSON);
                if (REOPEN) {
                    phase = 6;
                    ConfigFile.config().enabled = true;
                    start = now;
                    return;
                }
                preview = new ModelViewScreen();
                GameAdapter.screen(game, preview);
                Field rotation = ModelViewScreen.class.getDeclaredField("yRot");
                rotation.setAccessible(true);
                rotation.setFloat(preview, -(float) Math.PI / 6);
            }
            case 3 -> {
                if (ms < 1800) return;
                check(GameAdapter.screen(game) == preview, "YSM editor lost");
                GameAdapter.capture(game, "ysm-editor");
            }
            case 4 -> {
                if (ms < 400) return;
                System.out.println("RC_TEST YSM textures=" + current.stream().map(ModelSnapshot::textureId)
                        .distinct().limit(10).toList());
                int count = current.stream().filter(m -> m.textureId().contains("yes_steve_model"))
                        .mapToInt(ModelSnapshot::vertexCount).sum();
                System.out.println("RC_TEST YSM vertices=" + count);
                check(count > 0, "YSM preview empty");
                select(0);
                select(1);
                select(2);
                save();
            }
            case 5 -> {
                if (ms < 800) return;
                GameAdapter.capture(game, "ysm-selected");
                preview.onClose();
                current = List.of();
                ConfigFile.load();
                ConfigFile.config().enabled = true;
            }
            case 6 -> {
                if (ms < 1500) return;
                System.out.println("RC_TEST YSM target=" + RealCameraCore.currentTarget());
                check(RealCameraCore.isActive() && RealCameraCore.isRendering(), "camera inactive");
                check(String.valueOf(RealCameraCore.currentTarget()).endsWith(":" + TARGET), "saved YSM binding lost");
                var offsets = RealCameraCore.currentOffsets();
                check(offsets != null && offsets.roll == 0.0f, "YSM binding needs a roll correction");
                System.out.println("RC_TEST YSM roll offset=" + offsets.roll);
                game.player.setXRot(84);
                game.player.setYRot(204);
            }
            case 7 -> {
                if (ms < 500) return;
                Vec3 position = GameAdapter.camera(game);
                check(Double.isFinite(position.lengthSqr()) && position.distanceToSqr(game.player.position()) < 16, "camera position");
                check(RealCameraCore.isActive() && RealCameraCore.isRendering()
                        && String.valueOf(RealCameraCore.currentTarget()).endsWith(":" + TARGET), "lost target during movement");
                tracked++;
                if (ms < 2400) return;
                GameAdapter.capture(game, "ysm-bound");
                System.out.println("RC_TEST YSM frames=" + tracked + " camera=" + position);
                ConfigFile.config().enabled = false;
            }
            case 8 -> {
                if (ms < 600) return;
                check(!RealCameraCore.isActive() && tracked >= 10, "toggle or tracking failed");
                System.out.println("RC_TEST PASS");
                phase = -1;
                game.stop();
                return;
            }
            default -> { return; }
        }
        System.out.println("RC_TEST YSM phase=" + ++phase);
        start = now;
    }
}
