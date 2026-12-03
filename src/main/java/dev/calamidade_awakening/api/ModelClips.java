package dev.calamidade_awakening.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Animation clips of the 0.17.0 model infrastructure (pure, no Minecraft): the parser of Bedrock / GeckoLib style
 * {@code .animation.json} files exported by Blockbench, binding to a {@link ModelGeometry.Geometry} and sampling.
 *
 * <p><b>Supported subset</b> ({@code format_version} 1.8.0, the version Blockbench and GeckoLib export): named clips
 * with {@code loop} ({@code true}, {@code false}, {@code "hold_on_last_frame"}), {@code animation_length} (or the last
 * keyframe), per bone {@code rotation} (degrees), {@code position} (pixels) and {@code scale} channels written as a
 * constant ({@code [x, y, z]} or one number) or as keyframes keyed by time in seconds; keyframe values as arrays,
 * {@code {"vector": [...]}} or {@code {"pre": [...], "post": [...]}}, {@code lerp_mode} {@code linear} (default),
 * {@code catmullrom} and {@code step}. Values must be numbers or strings holding a number: Molang expressions
 * ({@code "math.sin(query.anim_time * 90) * 10"}) are not evaluated; such a value counts as 0 and the clip carries a
 * warning. Ignored with a warning: {@code relative_to}, sound, particle and timeline effects,
 * {@code anim_time_update}, {@code blend_weight}, {@code start_delay}, {@code loop_delay}.
 *
 * <p>Values are converted to model space like the geometry: rotation x and y negated, position x negated.
 */
public final class ModelClips {
    private ModelClips() {}

    /** Most clips per file. */
    public static final int MAX_CLIPS = 64;
    /** Most keyframes per channel. */
    public static final int MAX_KEYS = 512;
    /** Longest clip, seconds. */
    public static final double MAX_LENGTH = 3600;

    /** How a clip behaves past its end. */
    public enum Loop {
        /** Wraps around. */
        LOOP,
        /** Plays once; past the end it no longer contributes (the rest pose shows). */
        ONCE,
        /** Plays once and holds the last frame. */
        HOLD
    }

    /** Interpolation from a keyframe to the next. */
    public enum Lerp { LINEAR, CATMULLROM, STEP }

    /** A keyframe: time in seconds, the value arriving ({@code pre}) and leaving ({@code post}), and its lerp mode. */
    public record Key(double time, float[] pre, float[] post, Lerp lerp) {}

    /** One channel (rotation, position or scale) as keyframes sorted by time; a constant has one key at 0. */
    public record Channel(Key[] keys) {
        /** Value at {@code t} seconds into {@code out[at..at+2]}. */
        public void sample(double t, float[] out, int at) {
            Key[] k = keys;
            if (k.length == 1 || t <= k[0].time()) { copy(k[0].pre(), out, at); return; }
            if (t >= k[k.length - 1].time()) { copy(k[k.length - 1].post(), out, at); return; }
            int i = 0;
            while (i + 1 < k.length && k[i + 1].time() <= t) i++;
            Key a = k[i], b = k[i + 1];
            double span = b.time() - a.time();
            float f = span <= 0 ? 1 : (float) ((t - a.time()) / span);
            if (a.lerp() == Lerp.STEP) { copy(a.post(), out, at); return; }
            if (a.lerp() == Lerp.CATMULLROM || b.lerp() == Lerp.CATMULLROM) {
                float[] p0 = k[Math.max(0, i - 1)].post(), p1 = a.post(), p2 = b.pre(), p3 = k[Math.min(k.length - 1, i + 2)].pre();
                for (int c = 0; c < 3; c++) out[at + c] = catmull(p0[c], p1[c], p2[c], p3[c], f);
                return;
            }
            for (int c = 0; c < 3; c++) out[at + c] = a.post()[c] + (b.pre()[c] - a.post()[c]) * f;
        }

        private static void copy(float[] v, float[] out, int at) { out[at] = v[0]; out[at + 1] = v[1]; out[at + 2] = v[2]; }
    }

    /** Catmull-Rom spline through p1 (f = 0) and p2 (f = 1). */
    static float catmull(float p0, float p1, float p2, float p3, float f) {
        float f2 = f * f, f3 = f2 * f;
        return .5f * (2 * p1 + (-p0 + p2) * f + (2 * p0 - 5 * p1 + 4 * p2 - p3) * f2 + (-p0 + 3 * p1 - 3 * p2 + p3) * f3);
    }

    /** The channels of one bone in a clip (null = not animated). */
    public record BoneTrack(String bone, Channel rotation, Channel position, Channel scale) {}

    /** A clip: full name ({@code animation.station.spin}), length in seconds, loop mode, bone tracks and warnings. */
    public record Clip(String name, double length, Loop loop, List<BoneTrack> bones, List<String> warnings) {
        /** True when {@code wanted} names this clip: the full name, or its last dotted part ({@code spin}). */
        public boolean named(String wanted) {
            return name.equals(wanted) || name.endsWith("." + wanted);
        }

        /** Clip time for a playback time (seconds since start) with a loop mode; NaN when a ONCE clip is over. */
        public double time(double seconds, Loop mode) {
            if (length <= 0) return 0;
            return switch (mode) {
                case LOOP -> ((seconds % length) + length) % length;
                case HOLD -> Math.clamp(seconds, 0, length);
                case ONCE -> seconds > length ? Double.NaN : Math.max(0, seconds);
            };
        }
    }

    /** A clip bound to a geometry: bone index of each track (−1 = the bone does not exist, ignored). */
    public record Bound(Clip clip, int[] boneIndex) {}

    /** Raised for a file outside the supported subset that cannot be skipped. */
    public static final class FormatException extends RuntimeException {
        public FormatException(String message) { super(message); }
    }

    /** Parses an {@code .animation.json} document into clips by name (file order). */
    public static Map<String, Clip> parse(String json) {
        if (json == null) throw new FormatException("empty file");
        if (json.length() > ModelGeometry.MAX_CHARS) throw new FormatException("file larger than " + ModelGeometry.MAX_CHARS + " characters");
        JsonObject top;
        try {
            top = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException bad) {
            throw new FormatException("not valid JSON: " + bad.getMessage());
        }
        if (!top.has("animations")) throw new FormatException("no 'animations' object");
        Map<String, Clip> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : top.getAsJsonObject("animations").entrySet()) {
            if (out.size() >= MAX_CLIPS) throw new FormatException("more than " + MAX_CLIPS + " clips");
            out.put(e.getKey(), clip(e.getKey(), e.getValue().getAsJsonObject()));
        }
        return out;
    }

    private static Clip clip(String name, JsonObject a) {
        List<String> warnings = new ArrayList<>();
        Loop loop = Loop.ONCE;
        if (a.has("loop")) {
            JsonElement l = a.get("loop");
            if (l.isJsonPrimitive() && l.getAsJsonPrimitive().isBoolean()) loop = l.getAsBoolean() ? Loop.LOOP : Loop.ONCE;
            else if ("hold_on_last_frame".equals(l.getAsString())) loop = Loop.HOLD;
        }
        for (String ignored : new String[] {"anim_time_update", "blend_weight", "start_delay", "loop_delay", "sound_effects",
            "particle_effects", "timeline"})
            if (a.has(ignored)) warnings.add("'" + ignored + "' is not supported and is ignored");
        double last = 0;
        List<BoneTrack> bones = new ArrayList<>();
        if (a.has("bones")) for (Map.Entry<String, JsonElement> e : a.getAsJsonObject("bones").entrySet()) {
            JsonObject b = e.getValue().getAsJsonObject();
            if (b.has("relative_to")) warnings.add("bone '" + e.getKey() + "': relative_to is ignored");
            Channel r = channel(b, "rotation", e.getKey(), warnings, 0), p = channel(b, "position", e.getKey(), warnings, 1),
                s = channel(b, "scale", e.getKey(), warnings, 2);
            for (Channel c : new Channel[] {r, p, s}) if (c != null) last = Math.max(last, c.keys()[c.keys().length - 1].time());
            bones.add(new BoneTrack(e.getKey(), r, p, s));
        }
        double length = a.has("animation_length") ? a.get("animation_length").getAsDouble() : last;
        if (!Double.isFinite(length) || length < 0 || length > MAX_LENGTH)
            throw new FormatException("clip '" + name + "': animation_length must be 0.." + MAX_LENGTH + " seconds");
        return new Clip(name, length, loop, List.copyOf(bones), List.copyOf(warnings));
    }

    /** kind: 0 rotation (x, y negated), 1 position (x negated), 2 scale. */
    private static Channel channel(JsonObject bone, String key, String boneName, List<String> warnings, int kind) {
        if (!bone.has(key)) return null;
        JsonElement e = bone.get(key);
        if (e.isJsonArray() || e.isJsonPrimitive()) {
            float[] v = convert(value(e, boneName, warnings), kind);
            return new Channel(new Key[] {new Key(0, v, v, Lerp.LINEAR)});
        }
        JsonObject o = e.getAsJsonObject();
        if (o.has("vector")) {
            float[] v = convert(value(o.get("vector"), boneName, warnings), kind);
            return new Channel(new Key[] {new Key(0, v, v, Lerp.LINEAR)});
        }
        List<Key> keys = new ArrayList<>();
        for (Map.Entry<String, JsonElement> k : o.entrySet()) {
            if (keys.size() >= MAX_KEYS) throw new FormatException("bone '" + boneName + "': more than " + MAX_KEYS + " keyframes");
            double t;
            try {
                t = Double.parseDouble(k.getKey());
            } catch (NumberFormatException bad) {
                throw new FormatException("bone '" + boneName + "': keyframe time '" + k.getKey() + "' is not a number");
            }
            if (!Double.isFinite(t) || t < 0 || t > MAX_LENGTH) throw new FormatException("bone '" + boneName + "': keyframe time out of range");
            JsonElement v = k.getValue();
            float[] pre, post;
            Lerp lerp = Lerp.LINEAR;
            if (v.isJsonObject()) {
                JsonObject kv = v.getAsJsonObject();
                if (kv.has("lerp_mode")) lerp = switch (kv.get("lerp_mode").getAsString()) {
                    case "catmullrom" -> Lerp.CATMULLROM;
                    case "step" -> Lerp.STEP;
                    case "linear" -> Lerp.LINEAR;
                    default -> {
                        warnings.add("bone '" + boneName + "': lerp_mode '" + kv.get("lerp_mode").getAsString() + "' is played as linear");
                        yield Lerp.LINEAR;
                    }
                };
                JsonElement single = kv.has("vector") ? kv.get("vector") : null;
                pre = kv.has("pre") ? value(kv.get("pre"), boneName, warnings) : single != null ? value(single, boneName, warnings) : null;
                post = kv.has("post") ? value(kv.get("post"), boneName, warnings) : single != null ? value(single, boneName, warnings) : null;
                if (pre == null) pre = post;
                if (post == null) post = pre;
                if (pre == null) throw new FormatException("bone '" + boneName + "': keyframe without a value");
            } else pre = post = value(v, boneName, warnings);
            keys.add(new Key(t, convert(pre, kind), convert(post, kind), lerp));
        }
        if (keys.isEmpty()) return null;
        keys.sort((x, y) -> Double.compare(x.time(), y.time()));
        return new Channel(keys.toArray(new Key[0]));
    }

    private static float[] value(JsonElement e, String bone, List<String> warnings) {
        if (e.isJsonArray()) {
            var a = e.getAsJsonArray();
            if (a.size() == 1) { float v = scalar(a.get(0), bone, warnings); return new float[] {v, v, v}; }
            if (a.size() != 3) throw new FormatException("bone '" + bone + "': a value needs 1 or 3 components");
            return new float[] {scalar(a.get(0), bone, warnings), scalar(a.get(1), bone, warnings), scalar(a.get(2), bone, warnings)};
        }
        float v = scalar(e, bone, warnings);
        return new float[] {v, v, v};
    }

    private static float scalar(JsonElement e, String bone, List<String> warnings) {
        if (!e.isJsonPrimitive()) throw new FormatException("bone '" + bone + "': expected a number");
        var p = e.getAsJsonPrimitive();
        if (p.isNumber()) return finite(p.getAsFloat(), bone);
        String s = p.getAsString().trim();
        try {
            return finite(Float.parseFloat(s), bone);
        } catch (NumberFormatException expression) {
            String w = "bone '" + bone + "': Molang expression '" + s + "' is not evaluated (counts as 0)";
            if (!warnings.contains(w)) warnings.add(w);
            return 0;
        }
    }

    private static float finite(float v, String bone) {
        if (!Float.isFinite(v)) throw new FormatException("bone '" + bone + "': value is not finite");
        return v;
    }

    private static float[] convert(float[] v, int kind) {
        return switch (kind) {
            case 0 -> new float[] {-v[0], -v[1], v[2]};
            case 1 -> new float[] {-v[0], v[1], v[2]};
            default -> v.clone();
        };
    }

    /** Binds a clip to a geometry's bones (tracks of missing bones are kept with index −1 and ignored). */
    public static Bound bind(Clip clip, ModelGeometry.Geometry g) {
        int[] idx = new int[clip.bones().size()];
        for (int i = 0; i < idx.length; i++) idx[i] = g.bone(clip.bones().get(i).bone());
        return new Bound(clip, idx);
    }

    /** Names of the tracks of {@code clip} whose bone is missing from the geometry (diagnostics). */
    public static List<String> missingBones(Bound b) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < b.boneIndex().length; i++) if (b.boneIndex()[i] < 0) out.add(b.clip().bones().get(i).bone());
        return out;
    }

    /**
     * Adds one bound clip at clip time {@code t} with {@code weight} into per-bone accumulators (3 floats per bone):
     * rotation and position are added, scale is multiplied by {@code 1 + (s − 1) · weight}.
     */
    public static void accumulate(Bound b, double t, float weight, float[] rot, float[] pos, float[] scale, float[] scratch) {
        if (Double.isNaN(t) || weight <= 0) return;
        List<BoneTrack> tracks = b.clip().bones();
        for (int i = 0; i < tracks.size(); i++) {
            int bone = b.boneIndex()[i];
            if (bone < 0) continue;
            BoneTrack tr = tracks.get(i);
            int k = bone * 3;
            if (tr.rotation() != null) {
                tr.rotation().sample(t, scratch, 0);
                rot[k] += scratch[0] * weight; rot[k + 1] += scratch[1] * weight; rot[k + 2] += scratch[2] * weight;
            }
            if (tr.position() != null) {
                tr.position().sample(t, scratch, 0);
                pos[k] += scratch[0] * weight; pos[k + 1] += scratch[1] * weight; pos[k + 2] += scratch[2] * weight;
            }
            if (tr.scale() != null) {
                tr.scale().sample(t, scratch, 0);
                for (int c = 0; c < 3; c++) scale[k + c] *= 1 + (scratch[c] - 1) * weight;
            }
        }
    }

    /** Readable summary. */
    public static String describe(Clip c) {
        return c.name() + " (" + c.length() + " s, " + c.loop() + ", " + c.bones().size() + " bones"
            + (c.warnings().isEmpty() ? "" : ", " + c.warnings().size() + " warnings") + ")";
    }

    /** Debug form of a channel's keys (tests). */
    static String keys(Channel c) {
        StringBuilder sb = new StringBuilder();
        for (Key k : c.keys()) sb.append(k.time()).append(Arrays.toString(k.post())).append(' ');
        return sb.toString().trim();
    }
}
