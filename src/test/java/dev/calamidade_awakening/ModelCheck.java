package dev.calamidade_awakening;

import dev.calamidade_awakening.api.ModelClips;
import dev.calamidade_awakening.api.ModelGeometry;
import dev.calamidade_awakening.api.ModelMath;
import dev.calamidade_awakening.api.SkyMotionMath;
import dev.calamidade_awakening.api.SkyObjectsMath;
import dev.calamidade_awakening.api.v1.Model;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.SkyAnchor;
import dev.calamidade_awakening.api.v1.SkyImpostor;
import dev.calamidade_awakening.api.v1.SkyModel;
import dev.calamidade_awakening.api.v1.SkyMotion;
import dev.calamidade_awakening.api.v1.SkyProfile;
import dev.calamidade_awakening.api.v1.Timeline;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Sky Objects &amp; Blockbench Integration 0.17.0: geometry parsing (modern and legacy formats, box and per-face UV,
 * mirror, inflate, hierarchy, locators, invalid files), animation clips (interpolation, loop modes, Molang fallback,
 * blending), the pose and sockets, sky placement (angular size, facing, orientation, object frames), the level of
 * detail and the per-profile budget, socket anchoring in the motion hierarchy, the public API and the wiring of the
 * shader and the bundled VFXSample assets. Pure; part of checkBudget, also alone through {@code ./gradlew testModels}.
 */
public final class ModelCheck {
    private ModelCheck() {}
    private static int passed;

    public static void main(String[] args) {
        run();
        System.out.println("testModels: " + passed + " checks passed");
    }

    static void run() {
        group("parsing", ModelCheck::parsing);
        group("uv", ModelCheck::uv);
        group("bones", ModelCheck::bones);
        group("clips", ModelCheck::clips);
        group("invalid", ModelCheck::invalid);
        group("placement", ModelCheck::placement);
        group("budget", ModelCheck::budget);
        group("motion", ModelCheck::motion);
        group("api", ModelCheck::api);
        group("wiring", ModelCheck::wiring);
    }

    private static void group(String name, Runnable body) {
        int before = passed;
        body.run();
        System.out.println("PASS model." + name + " (" + (passed - before) + " checks)");
    }

    // ---------------------------------------------------------------- fixtures

    /** A body with a child arm (rotated pivot), a locator and a mirrored, inflated cube; texture 64 × 32. */
    static final String GEO = """
        {"format_version": "1.12.0", "minecraft:geometry": [{
          "description": {"identifier": "geometry.test", "texture_width": 64, "texture_height": 32},
          "bones": [
            {"name": "arm", "parent": "body", "pivot": [4, 10, 0], "rotation": [0, 0, 0],
             "cubes": [{"origin": [4, 6, -1], "size": [2, 4, 2], "uv": [32, 0]}],
             "locators": {"tip": [5, 6, 0]}},
            {"name": "body", "pivot": [0, 0, 0],
             "cubes": [{"origin": [-4, 0, -2], "size": [8, 10, 4], "uv": [0, 0]},
                       {"origin": [-1, 10, -1], "size": [2, 2, 2], "uv": [0, 14], "mirror": true, "inflate": 0.5}]}
          ]}]}
        """;

    static final String ANIM = """
        {"format_version": "1.8.0", "animations": {
          "animation.test.wave": {"loop": true, "animation_length": 2,
            "bones": {"arm": {"rotation": {"0.0": [0, 0, 0], "1.0": [0, 0, 90], "2.0": [0, 0, 0]}},
                      "ghost": {"position": [0, 1, 0]}}},
          "animation.test.pop": {"animation_length": 1,
            "bones": {"body": {"scale": {"0.0": [1, 1, 1], "1.0": {"post": [2, 2, 2], "lerp_mode": "step"}}}}},
          "animation.test.smooth": {"loop": "hold_on_last_frame",
            "bones": {"arm": {"position": {"0": {"vector": [0, 0, 0], "lerp_mode": "catmullrom"},
                                           "1": {"vector": [4, 0, 0], "lerp_mode": "catmullrom"},
                                           "2": {"vector": [4, 4, 0], "lerp_mode": "catmullrom"}}},
                      "body": {"rotation": ["math.sin(query.anim_time * 90) * 10", 0, 0]}}}
        }}
        """;

    // ---------------------------------------------------------------- parsing

    private static void parsing() {
        var g = ModelGeometry.parse(GEO, null);
        require("geometry.test".equals(g.identifier()) && "1.12.0".equals(g.formatVersion()), "identifier and format");
        require(g.textureWidth() == 64 && g.textureHeight() == 32, "texture size");
        require(g.bones().size() == 2 && g.bones().get(0).name().equals("body") && g.bones().get(1).parent() == 0,
            "parents are ordered before their children");
        require(g.bone("arm") == 1 && g.bone("nope") == -1, "bone lookup");
        require(g.cubes() == 3, "cube count");
        // Bedrock x is mirrored into model space: origin x 4..6 becomes -6..-4.
        var arm = g.bones().get(1).cubes().get(0);
        near(arm.min()[0], -6, "x mirrored (min)");
        near(arm.max()[0], -4, "x mirrored (max)");
        near(g.bones().get(1).pivot()[0], -4, "pivot x mirrored");
        var inflated = g.bones().get(0).cubes().get(1);
        near(inflated.max()[1] - inflated.min()[1], 3, "inflate grows both sides");
        near(g.bones().get(1).locators().get(0).offset()[0], -5, "locator x mirrored");
        // The same model in the legacy 1.10.0 layout.
        String legacy = """
            {"format_version": "1.10.0", "geometry.old": {"texturewidth": 16, "textureheight": 16,
              "bones": [{"name": "root", "pivot": [0, 0, 0], "cubes": [{"origin": [0, 0, 0], "size": [1, 1, 1], "uv": [0, 0]}]}]}}
            """;
        var old = ModelGeometry.parse(legacy, "old");
        require("geometry.old".equals(old.identifier()) && old.textureWidth() == 16 && old.cubes() == 1, "legacy layout");
        // Multi-geometry files pick by identifier, with or without the prefix.
        String two = """
            {"format_version": "1.12.0", "minecraft:geometry": [
              {"description": {"identifier": "geometry.a"}, "bones": [{"name": "a"}]},
              {"description": {"identifier": "geometry.b"}, "bones": [{"name": "b"}]}]}
            """;
        require(ModelGeometry.parse(two, "b").bones().get(0).name().equals("b"), "pick a geometry by identifier");
        require(ModelGeometry.parse(two, "geometry.a").bones().get(0).name().equals("a"), "identifier with prefix");
        // Unsupported parts are skipped with a warning.
        String extras = """
            {"format_version": "1.16.0", "minecraft:geometry": [{"description": {"identifier": "geometry.x"},
              "bones": [{"name": "m", "poly_mesh": {}, "binding": "q.item_slot_to_bone_name"}]}]}
            """;
        var x = ModelGeometry.parse(extras, null);
        require(x.warnings().size() == 2, "poly_mesh and binding are warnings: " + x.warnings());
        // Planes keep their two faces only.
        String plane = """
            {"format_version": "1.12.0", "minecraft:geometry": [{"description": {"identifier": "geometry.p"},
              "bones": [{"name": "p", "cubes": [{"origin": [0, 0, 0], "size": [4, 4, 0], "uv": [0, 0]}]}]}]}
            """;
        var faces = ModelGeometry.parse(plane, null).bones().get(0).cubes().get(0).faces();
        int kept = 0;
        for (var f : faces) if (f != null) kept++;
        require(kept == 2 && faces[0] != null && faces[2] != null, "a zero-depth plane keeps north and south");
        // Bake: quads grouped by material, normalized UVs, one bone per vertex.
        var mesh = ModelGeometry.bake(g, new int[] {0, 1}, 2);
        require(mesh.quads() == 18 && mesh.groupQuads()[0] == 12 && mesh.groupQuads()[1] == 6 && mesh.groupStart()[1] == 12,
            "18 quads, the arm's 6 in group 1");
        for (int v = 0; v < mesh.vertices(); v++) {
            float u = mesh.uvs()[v * 2], w = mesh.uvs()[v * 2 + 1];
            if (u < 0 || u > 1 || w < 0 || w > 1) throw new AssertionError("ModelCheck: UV outside 0..1 at vertex " + v);
        }
        passed++;
        require(mesh.bones()[12 * 4] == 1 && mesh.bones()[0] == 0, "vertex bones follow the groups");
        float[] c = g.center();
        near(c[0], -1, "bounds center (the arm reaches x = -6, the body x = 4)");
    }

    // ---------------------------------------------------------------- UV

    private static void uv() {
        var faces = new ModelGeometry.Face[6];
        faces(faces, 0, 0, 8, 10, 4, false);
        // Java ModelPart layout: north at (u+d, v+d) w × h, east at (u, v+d), west at (u+d+w, v+d), south at (u+2d+w, v+d).
        face(faces[0], 4, 4, 12, 14, "north");
        face(faces[1], 0, 4, 4, 14, "east");
        face(faces[3], 12, 4, 16, 14, "west");
        face(faces[2], 16, 4, 24, 14, "south");
        // Up at u+d .. u+d+w, down at u+d+w .. u+d+2w, both v .. v+d.
        require(Math.min(faces[4].u0(), faces[4].u1()) == 4 && Math.max(faces[4].u0(), faces[4].u1()) == 12, "up spans u+d..u+d+w");
        require(Math.min(faces[5].u0(), faces[5].u1()) == 12 && Math.max(faces[5].u0(), faces[5].u1()) == 20, "down spans u+d+w..u+d+2w");
        require(Math.min(faces[4].v0(), faces[4].v1()) == 0 && Math.max(faces[4].v0(), faces[4].v1()) == 4, "up spans v..v+d");
        var mirrored = new ModelGeometry.Face[6];
        faces(mirrored, 0, 0, 8, 10, 4, true);
        // Mirror: east and west swap rectangles and every face flips horizontally.
        require(mirrored[1].u0() == faces[3].u1() && mirrored[1].u1() == faces[3].u0(), "mirror: east takes west's rectangle flipped");
        require(mirrored[0].u0() == faces[0].u1() && mirrored[0].u1() == faces[0].u0(), "mirror flips north");
        // Per-face UV taken as written (mirror ignored).
        String perFace = """
            {"format_version": "1.12.0", "minecraft:geometry": [{"description": {"identifier": "geometry.f", "texture_width": 16, "texture_height": 16},
              "bones": [{"name": "b", "cubes": [{"origin": [0, 0, 0], "size": [2, 2, 2], "mirror": true,
                "uv": {"north": {"uv": [1, 2], "uv_size": [3, 4]}, "up": {"uv": [5, 5], "uv_size": [-2, -2]}}}]}]}]}
            """;
        var f = ModelGeometry.parse(perFace, null).bones().get(0).cubes().get(0).faces();
        face(f[0], 1, 2, 4, 6, "per-face north");
        face(f[4], 5, 5, 3, 3, "negative uv_size flips");
        require(f[1] == null && f[5] == null, "faces without UV are not drawn");
    }

    private static void faces(ModelGeometry.Face[] out, float u, float v, float w, float h, float d, boolean mirror) {
        // Through a parse so the package-private layout is exercised as the loader uses it.
        String json = String.format(java.util.Locale.ROOT, """
            {"format_version": "1.12.0", "minecraft:geometry": [{"description": {"identifier": "geometry.u", "texture_width": 64, "texture_height": 64},
              "bones": [{"name": "b", "cubes": [{"origin": [0, 0, 0], "size": [%s, %s, %s], "uv": [%s, %s], "mirror": %s}]}]}]}
            """, w, h, d, u, v, mirror);
        var faces = ModelGeometry.parse(json, null).bones().get(0).cubes().get(0).faces();
        System.arraycopy(faces, 0, out, 0, 6);
    }

    private static void face(ModelGeometry.Face f, float u0, float v0, float u1, float v1, String what) {
        require(f != null && f.u0() == u0 && f.v0() == v0 && f.u1() == u1 && f.v1() == v1,
            what + ": " + (f == null ? "null" : f.u0() + "," + f.v0() + " .. " + f.u1() + "," + f.v1()));
    }

    // ---------------------------------------------------------------- bones and pose

    private static void bones() {
        var g = ModelGeometry.parse(GEO, null);
        float[][] rest = ModelMath.restPose(g.bones());
        float[] p = ModelMath.transform(rest[1], 1, 2, 3);
        near(p[0], 1, "rest pose is the identity (x)");
        near(p[2], 3, "rest pose is the identity (z)");
        // Rotating the arm 90° about z around its pivot (-4, 10, 0) takes its tip (-5, 6, 0) to (0, 9, 0)... in model space.
        var clips = ModelClips.parse(ANIM);
        var wave = ModelClips.bind(clips.get("animation.test.wave"), g);
        var pose = new ModelMath.Pose(2);
        ModelMath.evaluate(g, pose, new ModelClips.Bound[] {wave}, new double[] {1}, new float[] {1}, 1);
        float[] tip = ModelMath.socket(g, pose.matrices, "tip");
        // Rz(90): (x, y) -> (-y, x) around the pivot: (-1, -4) -> (4, -1) -> (0, 9).
        near(tip[0], 0, "tip after 90° about z (x)");
        near(tip[1], 9, "tip after 90° about z (y)");
        float[] restTip = ModelMath.socket(g, rest[0].length == 12 ? flatten(rest) : null, "tip");
        near(restTip[0], -5, "rest tip");
        float[] pivot = ModelMath.socket(g, pose.matrices, "arm");
        near(pivot[0], -4, "a bone socket is its pivot (fixed under its own rotation)");
        near(pivot[1], 10, "bone pivot y");
        require(ModelMath.socket(g, pose.matrices, "nope") == null, "unknown sockets are null");
        // Children follow their parents: scaling the body ×2 at its pivot moves the arm's pivot.
        var pop = ModelClips.bind(clips.get("animation.test.pop"), g);
        ModelMath.evaluate(g, pose, new ModelClips.Bound[] {pop}, new double[] {1}, new float[] {1}, 1);
        float[] scaled = ModelMath.socket(g, pose.matrices, "arm");
        near(scaled[1], 20, "the child inherits the parent's scale");
        // Weights blend: half a wave turns 45°.
        ModelMath.evaluate(g, pose, new ModelClips.Bound[] {wave}, new double[] {1}, new float[] {.5f}, 1);
        tip = ModelMath.socket(g, pose.matrices, "tip");
        double angle = Math.toDegrees(Math.atan2(tip[1] - 10, tip[0] + 4));
        near(angle, Math.toDegrees(Math.atan2(-4, -1)) + 45, "weight 0.5 is half the rotation (rest angle + 45°)");
        // Bounds and radius.
        require(ModelMath.radius(g) > 5 && ModelMath.radius(g) < 10, "radius from the rest bounds: " + ModelMath.radius(g));
    }

    private static float[] flatten(float[][] m) {
        float[] out = new float[m.length * 12];
        for (int i = 0; i < m.length; i++) System.arraycopy(m[i], 0, out, i * 12, 12);
        return out;
    }

    // ---------------------------------------------------------------- clips

    private static void clips() {
        var clips = ModelClips.parse(ANIM);
        require(clips.size() == 3, "three clips");
        var wave = clips.get("animation.test.wave");
        require(wave.loop() == ModelClips.Loop.LOOP && wave.length() == 2, "loop and length");
        require(wave.named("wave") && wave.named("animation.test.wave") && !wave.named("test"), "short and full names");
        var pop = clips.get("animation.test.pop");
        require(pop.loop() == ModelClips.Loop.ONCE, "loop defaults to once");
        var smooth = clips.get("animation.test.smooth");
        require(smooth.loop() == ModelClips.Loop.HOLD && smooth.length() == 2, "hold_on_last_frame; length from the last key");
        require(smooth.warnings().size() == 1 && smooth.warnings().get(0).contains("Molang"), "Molang is a warning: " + smooth.warnings());
        // Loop modes.
        near(wave.time(5, ModelClips.Loop.LOOP), 1, "loop wraps");
        near(wave.time(-1, ModelClips.Loop.LOOP), 1, "loop wraps negative times");
        near(wave.time(5, ModelClips.Loop.HOLD), 2, "hold clamps");
        require(Double.isNaN(wave.time(5, ModelClips.Loop.ONCE)) && wave.time(1.5, ModelClips.Loop.ONCE) == 1.5, "once stops");
        // Interpolation (rotation z is kept, x and y negated).
        float[] out = new float[3];
        var arm = wave.bones().get(0);
        arm.rotation().sample(.5, out, 0);
        near(out[2], 45, "linear halfway");
        arm.rotation().sample(1, out, 0);
        near(out[2], 90, "on a key");
        var body = pop.bones().get(0);
        body.scale().sample(.99, out, 0);
        near(out[0], 1.99, "linear up to a step key's pre value (pre = post when only post is given)");
        var sm = smooth.bones().stream().filter(b -> b.bone().equals("arm")).findFirst().orElseThrow();
        sm.position().sample(1, out, 0);
        near(out[0], -4, "catmull-rom passes through its keys (x negated)");
        sm.position().sample(.5, out, 0);
        require(out[0] < 0 && out[0] > -4, "catmull-rom between keys: " + out[0]);
        sm.position().sample(9, out, 0);
        near(out[1], 4, "past the last key: the last value");
        // Step keys hold their value until the next key.
        String step = """
            {"animations": {"s": {"bones": {"b": {"position": {"0": {"vector": [1, 1, 1], "lerp_mode": "step"}, "1": [5, 5, 5]}}}}}}
            """;
        var st = ModelClips.parse(step).get("s").bones().get(0).position();
        st.sample(.9, out, 0);
        near(out[1], 1, "step holds");
        // Missing bones are reported and ignored.
        var g = ModelGeometry.parse(GEO, null);
        var bound = ModelClips.bind(wave, g);
        require(ModelClips.missingBones(bound).equals(List.of("ghost")), "missing bone reported");
        float[] rot = new float[6], pos = new float[6], scale = {1, 1, 1, 1, 1, 1};
        ModelClips.accumulate(bound, 1, 1, rot, pos, scale, new float[3]);
        require(pos[0] == 0 && pos[3] == 0 && rot[5] == 90, "the ghost track adds nothing");
        ModelClips.accumulate(bound, Double.NaN, 1, rot, pos, scale, new float[3]);
        require(rot[5] == 90, "a finished ONCE clip adds nothing");
    }

    // ---------------------------------------------------------------- invalid files

    private static void invalid() {
        bad("", "empty");
        bad("[1, 2]", "root not an object");
        bad("{nope", "not JSON");
        bad("{\"format_version\": \"1.12.0\"}", "no geometry");
        bad("{\"minecraft:geometry\": [{\"description\": {\"identifier\": \"geometry.a\"}, \"bones\": []}]}", "no bones");
        bad("{\"minecraft:geometry\": [{\"description\": {\"identifier\": \"geometry.a\"}, \"bones\": [{\"name\": \"a\", \"parent\": \"zz\"}]}]}", "unknown parent");
        bad("{\"minecraft:geometry\": [{\"description\": {\"identifier\": \"geometry.a\"}, \"bones\": [{\"name\": \"a\"}, {\"name\": \"a\"}]}]}", "duplicate bone");
        bad("{\"minecraft:geometry\": [{\"description\": {\"identifier\": \"geometry.a\"}, \"bones\": [{\"name\": \"a\", \"parent\": \"b\"}, {\"name\": \"b\", \"parent\": \"a\"}]}]}", "cycle");
        bad("{\"minecraft:geometry\": [{\"description\": {\"identifier\": \"geometry.a\"}, \"bones\": [{\"name\": \"a\", \"cubes\": [{\"origin\": [0, 0], \"size\": [1, 1, 1]}]}]}]}", "vector of 2");
        bad("{\"minecraft:geometry\": [{\"description\": {\"identifier\": \"geometry.a\"}, \"bones\": [{\"name\": \"a\", \"cubes\": [{\"origin\": [0, 0, 0], \"size\": [-1, 1, 1]}]}]}]}", "negative size");
        bad("{\"minecraft:geometry\": [{\"description\": {\"identifier\": \"geometry.a\", \"texture_width\": 0}, \"bones\": [{\"name\": \"a\"}]}]}", "texture size");
        bad("{\"minecraft:geometry\": [{\"description\": {\"identifier\": \"geometry.a\"}, \"bones\": [{\"name\": \"a\"}]}]}", "geometry.missing", "identifier not found");
        StringBuilder many = new StringBuilder("{\"minecraft:geometry\": [{\"description\": {\"identifier\": \"geometry.a\"}, \"bones\": [");
        for (int i = 0; i <= ModelGeometry.MAX_BONES; i++) many.append(i == 0 ? "" : ",").append("{\"name\": \"b").append(i).append("\"}");
        bad(many.append("]}]}").toString(), "too many bones");
        badClips("{}", "no animations");
        badClips("{\"animations\": {\"a\": {\"bones\": {\"b\": {\"rotation\": {\"x\": [0, 0, 0]}}}}}}", "key time not a number");
        badClips("{\"animations\": {\"a\": {\"animation_length\": 99999}}}", "length cap");
        badClips("{\"animations\": {\"a\": {\"bones\": {\"b\": {\"rotation\": [1, 2]}}}}}", "two components");
    }

    private static void bad(String json, String what) { bad(json, null, what); }

    private static void bad(String json, String id, String what) {
        try { ModelGeometry.parse(json, id); } catch (ModelGeometry.FormatException expected) { passed++; return; }
        throw new AssertionError("ModelCheck: expected a format error: " + what);
    }

    private static void badClips(String json, String what) {
        try { ModelClips.parse(json); } catch (ModelClips.FormatException expected) { passed++; return; }
        throw new AssertionError("ModelCheck: expected a format error: " + what);
    }

    // ---------------------------------------------------------------- sky placement

    private static void placement() {
        float[] center = {0, 8, 0};
        float radius = 8;
        double distance = 50;
        // The bounds center lands on the direction, at the sky distance.
        for (double[] dir : new double[][] {{0, 30}, {90, 10}, {-135, 60}, {10, 89.9}}) {
            float[] m = ModelMath.skyPlacement(SkyMotionMath.IDENTITY, dir[0], dir[1], 20, ModelMath.Facing.VIEWER, 0, 0, 0, null,
                center, radius, distance);
            float[] at = ModelMath.transform(m, center[0], center[1], center[2]);
            double[] want = SkyObjectsMath.direction(dir[0], dir[1]);
            near(at[0], want[0] * distance, "center x at " + dir[0] + "/" + dir[1]);
            near(at[1], want[1] * distance, "center y at " + dir[0] + "/" + dir[1]);
            double[] back = ModelMath.angles(at[0], at[1], at[2]);
            near(back[1], dir[1], "angles() inverts direction() (elevation)");
        }
        // Angular size: the bounding sphere subtends `size` degrees.
        float[] m = ModelMath.skyPlacement(SkyMotionMath.IDENTITY, 0, 0, 20, ModelMath.Facing.VIEWER, 0, 0, 0, null, center, radius, distance);
        double scale = Math.sqrt(m[0] * m[0] + m[4] * m[4] + m[8] * m[8]);
        near(Math.toDegrees(2 * Math.asin(scale * radius / distance)), 20, "angular size");
        near(ModelMath.skyRadius(20, distance), scale * radius, "skyRadius matches the placement");
        // VIEWER: the model's front (−z) faces the camera, its top (+y) toward the zenith.
        double[] c = SkyObjectsMath.direction(0, 0);
        float[] front = direction(m, 0, 0, -1);
        near(front[0] * c[0] + front[1] * c[1] + front[2] * c[2], -1, "VIEWER: front toward the camera");
        float[] up = direction(m, 0, 1, 0);
        near(up[1], 1, "VIEWER: up toward the zenith");
        // Yaw turns the model about its own up: 180° shows its back.
        float[] turned = ModelMath.skyPlacement(SkyMotionMath.IDENTITY, 0, 0, 20, ModelMath.Facing.VIEWER, 180, 0, 0, null, center, radius, distance);
        float[] tf = direction(turned, 0, 0, -1);
        near(tf[0] * c[0] + tf[1] * c[1] + tf[2] * c[2], 1, "yaw 180: front away from the camera");
        // WORLD: the model's axes are the object frame's (north stays north wherever the model is).
        float[] w = ModelMath.skyPlacement(SkyMotionMath.IDENTITY, 90, 20, 20, ModelMath.Facing.WORLD, 0, 0, 0, null, center, radius, distance);
        float[] north = direction(w, 0, 0, -1);
        near(north[2], -1, "WORLD: front stays north");
        // A celestial frame turns everything with the sky (the center follows the frame).
        double[] frame = SkyObjectsMath.frame(.25, true, 0);
        float[] cm = ModelMath.skyPlacement(frame, 0, 30, 20, ModelMath.Facing.WORLD, 0, 0, 0, null, center, radius, distance);
        float[] at = ModelMath.transform(cm, center[0], center[1], center[2]);
        double[] want = SkyObjectsMath.apply(frame, SkyObjectsMath.direction(0, 30)[0], SkyObjectsMath.direction(0, 30)[1], SkyObjectsMath.direction(0, 30)[2]);
        near(at[1], want[1] * distance, "object frames move the model");
        // PATH: the front points along the motion.
        double[] tangent = {1, 0, 0};
        float[] path = ModelMath.skyPlacement(SkyMotionMath.IDENTITY, 0, 0, 20, ModelMath.Facing.PATH, 0, 0, 0, tangent, center, radius, distance);
        near(direction(path, 0, 0, -1)[0], 1, "PATH: front along the motion");
        // Pixels from the projection.
        near(ModelMath.pixels(10, 1 / Math.tan(Math.toRadians(35)), 1080), Math.tan(Math.toRadians(5)) / Math.tan(Math.toRadians(35)) * 1080,
            "apparent pixels");
        require(ModelMath.pixels(1e9, 1, 100) < 1e7, "pixels are bounded");
    }

    /** Unit world direction of a model axis through a placement. */
    private static float[] direction(float[] m, float x, float y, float z) {
        float[] a = ModelMath.transform(m, x, y, z), o = ModelMath.transform(m, 0, 0, 0);
        float dx = a[0] - o[0], dy = a[1] - o[1], dz = a[2] - o[2];
        float l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        return new float[] {dx / l, dy / l, dz / l};
    }

    // ---------------------------------------------------------------- budget and level of detail

    private static void budget() {
        // Profiles grow monotonically.
        String[] profiles = {"LOW", "BALANCED", "HIGH", "ULTRA"};
        for (int i = 1; i < profiles.length; i++) {
            var a = ModelMath.caps(profiles[i - 1]);
            var b = ModelMath.caps(profiles[i]);
            require(b.instances() > a.instances() && b.quads() > a.quads() && b.bones() > a.bones() && b.draws() > a.draws(),
                profiles[i] + " allows more than " + profiles[i - 1]);
        }
        // Size tiers with hysteresis.
        require(ModelMath.wanted(500, 24, 96, true, null) == ModelMath.Tier.FULL, "large: full");
        require(ModelMath.wanted(60, 24, 96, true, null) == ModelMath.Tier.REDUCED, "medium: reduced animation");
        require(ModelMath.wanted(10, 24, 96, true, null) == ModelMath.Tier.FALLBACK, "small with a fallback: fallback");
        require(ModelMath.wanted(10, 24, 96, false, null) == ModelMath.Tier.REDUCED, "small without a fallback: still geometry");
        require(ModelMath.wanted(1, 24, 96, false, null) == ModelMath.Tier.HIDDEN, "sub-pixel without a fallback: hidden");
        require(ModelMath.wanted(25, 24, 96, true, ModelMath.Tier.FALLBACK) == ModelMath.Tier.FALLBACK, "hysteresis keeps the fallback just above");
        require(ModelMath.wanted(23, 24, 96, true, ModelMath.Tier.FULL) == ModelMath.Tier.REDUCED, "hysteresis keeps the geometry just below");
        // Admission: priority first, then size; geometry and instances demote to the fallback.
        var low = ModelMath.caps("LOW");
        List<ModelMath.Candidate> list = new ArrayList<>();
        list.add(new ModelMath.Candidate(0, 50, 400, 500, 10, 2, true, 24, 96, null));
        list.add(new ModelMath.Candidate(1, 90, 100, 500, 10, 2, false, 24, 96, null));
        list.add(new ModelMath.Candidate(2, 50, 300, 500, 10, 2, true, 24, 96, null));
        int demoted = ModelMath.admit(list, low);
        var byIndex = new ModelMath.Tier[3];
        for (var cand : list) byIndex[cand.index] = cand.tier;
        require(byIndex[1] == ModelMath.Tier.FULL && byIndex[0] == ModelMath.Tier.FULL, "highest priority, then largest");
        require(byIndex[2] == ModelMath.Tier.FALLBACK && demoted == 1, "the third model over LOW's 2 instances shows its fallback");
        // Quads: a model larger than the whole budget is hidden without a fallback.
        list.clear();
        list.add(new ModelMath.Candidate(0, 50, 400, low.quads() + 1, 1, 1, false, 24, 96, null));
        ModelMath.admit(list, low);
        require(list.get(0).tier == ModelMath.Tier.HIDDEN, "over the quad budget without a fallback: hidden");
        // Bones: a model over the bone budget is reduced, then frozen.
        list.clear();
        list.add(new ModelMath.Candidate(0, 50, 400, 10, 40, 1, false, 24, 96, null));
        list.add(new ModelMath.Candidate(1, 40, 400, 10, 40, 1, false, 24, 96, null));
        ModelMath.admit(list, low);
        list.sort((a, b) -> a.index - b.index);
        require(list.get(0).tier == ModelMath.Tier.FULL && list.get(1).tier == ModelMath.Tier.REDUCED, "bones: the second is reduced");
        list.clear();
        for (int i = 0; i < 2; i++) list.add(new ModelMath.Candidate(i, 50 - i, 400, 10, 200, 1, false, 24, 96, null));
        ModelMath.admit(list, low);
        list.sort((a, b) -> a.index - b.index);
        require(list.get(0).tier == ModelMath.Tier.REDUCED && !list.get(0).frozen && list.get(1).frozen,
            "over the bone budget: reduced, then frozen (the last pose is kept)");
        // A model without animation costs no bones.
        list.clear();
        for (int i = 0; i < 2; i++) list.add(new ModelMath.Candidate(i, 50, 400, 10, 0, 1, false, 24, 96, null));
        ModelMath.admit(list, low);
        require(!list.get(0).frozen && !list.get(1).frozen, "static models are never frozen");
        // Reduced updates are staggered: every model updates once in REDUCED_RATE frames.
        for (int index = 0; index < 3; index++) {
            int turns = 0;
            for (long f = 0; f < ModelMath.REDUCED_RATE; f++) if (ModelMath.reducedTurn(f, index)) turns++;
            require(turns == 1, "one reduced update per period");
        }
        require(ModelMath.reducedTurn(0, 0) != ModelMath.reducedTurn(0, 1), "staggered by index");
    }

    // ---------------------------------------------------------------- motion: socket anchors

    private static void motion() {
        // A child anchored to a socket of a parent model attaches at the socket's direction in the parent's frame.
        var parent = new SkyMotionMath.Node(1, "station", null, false, 0, 0, 30, 0, 1);
        parent.sockets = bone -> bone.equals("dock") ? new double[] {10, 5} : null;
        var child = new SkyMotionMath.Node(1, "ship", SkyMotion.follow(SkyAnchor.socket("station", "dock")).build(), false, 0, 0, 0, 0, 1);
        var plain = new SkyMotionMath.Node(1, "probe", SkyMotion.follow(SkyAnchor.object("station")).build(), false, 0, 0, 0, 0, 1);
        var missing = new SkyMotionMath.Node(1, "lost", SkyMotion.follow(SkyAnchor.socket("station", "nope")).build(), false, 0, 0, 0, 0, 1);
        int fell = SkyMotionMath.resolve(List.of(parent, child, plain, missing), 6000, Double.NaN, null, null);
        require(fell == 0, "sockets resolve without fallbacks");
        double[] want = SkyMotionMath.forward(SkyMotionMath.at(parent.frame, 10, 5));
        double[] got = SkyMotionMath.forward(child.frame);
        near(got[0], want[0], "socket anchor x");
        near(got[1], want[1], "socket anchor y");
        double[] center = SkyMotionMath.forward(plain.frame);
        double[] exp = SkyObjectsMath.direction(0, 30);
        near(center[1], exp[1], "an object anchor still uses the model's center");
        near(SkyMotionMath.forward(missing.frame)[1], exp[1], "an unknown socket attaches at the model's center");
        require(SkyAnchor.socket("station", "dock").bone().equals("dock") && SkyAnchor.object("station").bone() == null, "anchor bone");
        require(!SkyAnchor.socket("a", "b").equals(SkyAnchor.object("a")), "socket anchors differ from object anchors");
    }

    // ---------------------------------------------------------------- API

    private static void api() {
        fails(() -> Model.of("calamidade:models/a.geo.json").build(), "a base texture is required");
        fails(() -> Model.of("not a resource!").texture("a:b.png").build(), "resource names");
        var model = Model.of("vfx_sample:models/sky/station.geo.json").texture("vfx_sample:textures/sky/models/station.png")
            .animations("vfx_sample:animations/sky/station.animation.json")
            .material(Model.Material.builder().texture("vfx_sample:textures/sky/models/station_glass.png")
                .surface(Model.Surface.TRANSLUCENT).opacity(.6f).bones("glass", "dome*").build())
            .build();
        require(model.groups() == 2 && model.groupOf("glass") == 1 && model.groupOf("dome_left") == 1 && model.groupOf("hull") == 0,
            "materials by bone name and prefix");
        require(model.textureOf(1).endsWith("station_glass.png") && model.textureOf(0).endsWith("station.png"), "texture per group");
        fails(() -> {
            var b = Model.of("a:b.geo.json").texture("a:b.png");
            for (int i = 0; i < Model.MAX_MATERIALS; i++) b.material(Model.Material.builder().bones("x" + i).build());
            b.build();
        }, "material cap");
        fails(() -> Model.Animation.loop("spin").speed(Model.Animation.MAX_SPEED + 1), "speed cap");
        var spin = Model.Animation.loop("spin").speed(2).offset(1).build();
        Timeline tl = Timeline.builder(100).track("t", Timeline.keyframe(0, 0f), Timeline.keyframe(100, 10f)).build();
        near(spin.time(3, tl.at(0)), 8, "offset shifts the clock, then speed scales it");
        var tracked = Model.Animation.play("spin").timeTrack("t").build();
        near(tracked.time(99, tl.at(50)), 5, "a time track drives the clip time");
        var sky = SkyModel.of(model).direction(30, 40).size(12).orientation(10, 0, 0).animate(spin)
            .fallback(SkyImpostor.of("vfx_sample:textures/sky/models/station_impostor.png").build()).lod(16, 64).id("station").build();
        require(sky.hasFallback() && sky.animated() == false && sky.priority() == 50 && sky.order() == SkyModel.DEFAULT_ORDER, "defaults");
        var state = sky.sample(tl.at(0), 1);
        require(state.size() == 12 && state.azimuth() == 30 && state.elevation() == 40 && state.yaw() == 10, "sampled state");
        fails(() -> SkyModel.of(model).size(SkyModel.MAX_SIZE + 1), "size cap");
        fails(() -> SkyModel.of(model).lod(-1, 50), "thresholds are not negative");
        var tracking = SkyModel.of(model).track(SkyModel.Param.SIZE, "t").build();
        require(tracking.animated(), "a track animates the model");
        fails(() -> tracking.validate(Timeline.builder(10).build()), "unknown track");
        near(tracking.sample(tl.at(50), 1).size(), 5, "SIZE follows its track");
        fails(() -> SkyProfile.State.builder().models(tracking), "profiles take constant models only");
        var profile = SkyProfile.State.builder().models(sky).build();
        require(profile.models().size() == 1, "profile models");
        fails(() -> SkyProfile.State.builder().models(sky, sky, sky, sky, sky), "profile model cap");
        var point = Point.skySocket("station", "dock", 40);
        require(point.source() == Point.Source.SKY_SOCKET && "station".equals(point.skyModel()) && "dock".equals(point.skyBone())
            && point.reach() == 40 && !point.source().entity(), "sky socket points");
        fails(() -> Point.skySocket("station", "dock", 0), "distance range");
        require(Point.center().skyModel() == null, "other points have no sky model");
    }

    // ---------------------------------------------------------------- wiring

    private static void wiring() {
        String vsh = read("src/main/resources/assets/calamidade_awakening/shaders/core/sky_model.vsh");
        String fsh = read("src/main/resources/assets/calamidade_awakening/shaders/core/sky_model.fsh");
        String json = read("src/main/resources/assets/calamidade_awakening/shaders/core/sky_model.json");
        require(vsh.contains("texelFetch(CaBoneData") && vsh.contains("CaModelDepth"), "bones from the data texture; linear depth");
        require(fsh.contains("caObjPixel") && fsh.contains("sky_objects.glsl"), "composed like every sky object");
        for (String u : new String[] {"CaModelMat", "CaModelTint", "CaModelEmit", "CaModelLight", "CaModelLightColor", "CaModelAmbient",
            "CaModelDepth", "CaObjA", "CaObjB", "CaFrame", "CaVeil"})
            require(json.contains("\"" + u + "\""), "uniform declared: " + u);
        String lang = read("src/main/resources/assets/calamidade_awakening/lang/en_us.json");
        require(lang.contains("perf.calamidade_awakening.models") && lang.contains("perf.calamidade_awakening.modelcost"), "F7 lines");
        // The VFXSample assets parse, bind and stay within the LOW budget per model.
        Path root = Path.of("examples/vfx-sample/src/main/resources/assets/vfxsample");
        Path models = root.resolve("geo/sky");
        require(Files.isDirectory(models), "the VFXSample model assets exist");
        try (var files = Files.list(models)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".geo.json")).sorted().toList()) {
                var g = ModelGeometry.parse(Files.readString(p), null);
                var mesh = ModelGeometry.bake(g, new int[g.bones().size()], 1);
                String name = p.getFileName().toString().replace(".geo.json", "");
                require(mesh.quads() > 0 && mesh.quads() <= ModelMath.caps("LOW").quads(), name + ": quads " + mesh.quads());
                require(g.warnings().isEmpty(), name + ": no warnings " + g.warnings());
                // The two imperial meshes share one pixel atlas. Check the actual resource and UV dimensions.
                boolean imperial = name.equals("diadem") || name.equals("sovereign");
                Path texture = root.resolve("textures/sky/models/" + (imperial ? "imperial" : name) + ".png");
                require(Files.isRegularFile(texture), name + ": texture");
                if (imperial) {
                    var atlas = javax.imageio.ImageIO.read(texture.toFile());
                    require(atlas != null && atlas.getWidth() == g.textureWidth() && atlas.getHeight() == g.textureHeight(),
                        name + ": imperial atlas dimensions");
                }
                Path anim = root.resolve("animations/sky/" + name + ".animation.json");
                if (Files.exists(anim)) {
                    Map<String, ModelClips.Clip> clips = ModelClips.parse(Files.readString(anim));
                    for (var c : clips.values()) {
                        require(c.warnings().isEmpty(), name + "/" + c.name() + ": no warnings " + c.warnings());
                        require(ModelClips.missingBones(ModelClips.bind(c, g)).isEmpty(), name + "/" + c.name() + ": every bone exists");
                    }
                }
            }
        } catch (java.io.IOException e) {
            throw new AssertionError("ModelCheck: " + e);
        }
    }

    private static String read(String path) {
        try { return Files.readString(Path.of(path)); } catch (java.io.IOException e) { throw new AssertionError("ModelCheck: " + e); }
    }

    // ---------------------------------------------------------------- helpers

    private static void near(double got, double want, String what) {
        require(Math.abs(got - want) < 1e-3 * Math.max(1, Math.abs(want)), what + ": got " + got + ", want " + want);
    }

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError("ModelCheck: " + what);
        passed++;
    }

    private static void fails(Runnable r, String what) {
        try { r.run(); } catch (IllegalArgumentException | IllegalStateException e) { passed++; return; }
        throw new AssertionError("ModelCheck: expected a failure: " + what);
    }
}
