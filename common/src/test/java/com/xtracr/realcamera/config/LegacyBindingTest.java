package com.xtracr.realcamera.config;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import com.xtracr.realcamera.api.BindResult;
import com.xtracr.realcamera.config.codec.ConfigDecoder703;
import com.xtracr.realcamera.config.codec.ConfigFileMigrator;
import com.xtracr.realcamera.util.CameraTransform;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SuppressWarnings("deprecation")
class LegacyBindingTest {
    @Test
    void importsBothListsAndPreservesEditsOnReload(@TempDir Path directory) {
        var json = JsonParser.parseString("""
                {"binding": {
                    "targetList": [
                        {"name":"旧的镜头", "priority":53, "textureId":"test:skin",
                         "targetConfig":{"posU":0.25,"posV":0.75},
                         "bindConfig":{"bindX":true,"bindY":false,"bindRotation":true},
                         "offsets":{"x":-0.25,"pitch":33}, "disablingDepth":0.45,
                         "disableConfigs":[{"name":"hat","textureId":"test:hat","disableAll":true,"rectangles":[{"uMin":0.25,"vMin":0.5,"uMax":1,"vMax":1}]}]}
                    ],
                    "fixedTargetList": [{"name":"LEGACY_MODE","offsets":{"roll":12}}]
                }}
                """).getAsJsonObject();
        var gson = new Gson();
        var store = new BindTargetStore(gson, directory);
        ConfigFileMigrator.migrateLegacyTargets(json, gson, store);
        store.load();
        var target = store.find(ConfigDecoder703.legacyId("旧的镜头"));
        assertNotNull(target);
        assertEquals(53, target.priority());
        assertEquals("test:skin", target.targetConfig().textureId());
        assertEquals(0.75f, target.targetConfig().posV());
        assertEquals(0.45f, target.renderConfig().disablingDepth);
        assertTrue(target.renderConfig().disableConfigs().get(0).disableAll());
        assertEquals(0.5f, target.renderConfig().disableConfigs().get(0).rectangles().get(0).vMin());
        assertTrue(target.offsets().bindX && target.offsets().bindRotation);
        assertFalse(target.offsets().bindY);
        assertEquals(-0.25f, target.offsets().x);
        assertEquals(33, target.offsets().pitch);
        var fixed = store.find(ConfigDecoder703.legacyId("LEGACY_MODE"));
        assertNotNull(fixed);
        assertEquals("legacy:head", fixed.id().toString());
        assertEquals(12, fixed.offsets().roll);
        target.offsets().pitch = 10;
        assertTrue(store.save());
        ConfigFileMigrator.migrateLegacyTargets(json, gson, store);
        store.load();
        assertEquals(2, store.all().size());
        assertEquals(10, store.offsets(target.id()).pitch);
    }

    @Test
    void legacyNamesRemainDistinctAcrossFileSystems(@TempDir Path directory) {
        var names = List.of("head", "镜头", "imported_e9959ce5a4b4", "a/b", "a//b", "foo/../bar",
                "foo/", "name.", "aux", "con.txt", "a very long name ".repeat(10));
        var store = new BindTargetStore(new Gson(), directory);
        for (String name : names) {
            var id = ConfigDecoder703.legacyId(name);
            if (!name.equals("head") && !name.equals("a/b")) assertTrue(id.getPath().startsWith("imported_"), name);
            store.put(BindTarget.blank(id));
        }
        assertTrue(store.save());
        store.load();
        assertEquals(names.size(), store.all().size());
        for (String name : names) assertNotNull(store.find(ConfigDecoder703.legacyId(name)), name);
    }

    @Test
    void orderingSurvivesReplacementRemovalAndReload(@TempDir Path directory) {
        var store = new BindTargetStore(new Gson(), directory);
        var second = BindTarget.vanillaTarget("b", false);
        var first = BindTarget.vanillaTarget("a", false);
        store.put(second);
        store.put(first);
        assertEquals(List.of(first, second), store.ordered());
        var original = store.ordered();
        store.all().clear();
        assertSame(original, store.ordered());
        assertThrows(UnsupportedOperationException.class, original::clear);
        var promoted = new BindTarget(second.id(), second.targetConfig(), second.renderConfig(), second.offsets(), 20);
        store.put(promoted);
        assertEquals(List.of(promoted, first), store.ordered());
        assertTrue(store.save());
        assertTrue(store.remove(promoted.id()));
        assertEquals(List.of(first), store.ordered());
        assertTrue(store.get(second.id()).targetConfig().isEmpty());
        assertEquals(2, store.ordered().size());
        store.putIfAbsent(second);
        assertEquals(second.targetConfig(), store.ordered().get(store.ordered().size() - 1).targetConfig());
        store.load();
        assertEquals(promoted.id(), store.ordered().get(0).id());
    }

    @Test
    void retainsThePreviousCameraTransformContract() {
        BindResult result = new BindResult(BindTarget.blank(ConfigDecoder703.legacyId("test")));
        CameraTransform transform = result;
        transform.setPosition(new Vec3(0, 1, 0));
        result.setForward(new Vec3(0, 0, 1));
        result.setUpward(new Vec3(0, 1, 0));
        assertTrue(result.available());
        assertEquals(new Vec3(0, 1, 0), result.getPosition());
    }
}
