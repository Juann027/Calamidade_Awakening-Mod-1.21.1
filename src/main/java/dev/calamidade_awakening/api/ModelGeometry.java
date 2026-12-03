package dev.calamidade_awakening.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Model geometry of the 0.17.0 model infrastructure (pure, no Minecraft): the parser of Bedrock / GeckoLib style
 * {@code .geo.json} files exported by Blockbench, and the baked mesh built from them. Placement-independent: the same
 * geometry and mesh serve the sky ({@link dev.calamidade_awakening.api.v1.SkyModel}) today and are meant for synthetic
 * cinematic and near-world spaces later.
 *
 * <p><b>Model space.</b> Blockbench pixels (16 per block), Blockbench/Java axes: y up, north is −z, east is +x. Bedrock
 * files mirror x, so the parser converts like Blockbench and GeckoLib do: positions, pivots and origins have x negated
 * (a cube's min corner becomes {@code -(origin.x + size.x)}), Euler rotations have x and y negated. Rotations are
 * degrees applied in Z, Y, X order (matrix {@code Rz · Ry · Rx}).
 *
 * <p><b>Supported subset.</b> {@code format_version} 1.12.0 and later ({@code minecraft:geometry} array) and the legacy
 * 1.8.0 / 1.10.0 shape ({@code "geometry.name": {...}}); bones with name, parent, pivot, rotation, mirror, inflate,
 * cubes and locators; cubes with origin, size, inflate, mirror, rotation, pivot and either box UV ({@code "uv": [u, v]})
 * or per-face UV ({@code "uv": {"north": {"uv": [u, v], "uv_size": [w, h]}, ...}}). Ignored with a warning:
 * {@code poly_mesh}, {@code texture_meshes}, {@code bone binding}, per-face {@code material_instance}. Limits below
 * keep parsing and geometry bounded.
 */
public final class ModelGeometry {
    private ModelGeometry() {}

    /** Most bones per geometry. */
    public static final int MAX_BONES = 256;
    /** Most cubes per geometry. */
    public static final int MAX_CUBES = 4096;
    /** Most locators per geometry. */
    public static final int MAX_LOCATORS = 64;
    /** Largest file accepted, characters. */
    public static final int MAX_CHARS = 4 << 20;
    /** Face order of a cube: north (−z), east (+x), south (+z), west (−x), up (+y), down (−y). */
    public static final String[] FACES = {"north", "east", "south", "west", "up", "down"};

    /** A face's texture rectangle in texture pixels: (u0, v0) is the top left as the face is seen from outside. */
    public record Face(float u0, float v0, float u1, float v1) {}

    /**
     * A cube in model space: inflated min and max corners, its own rotation (degrees, Z·Y·X) about its pivot, and its
     * six faces (null = no face, e.g. a zero-area side).
     */
    public record Cube(float[] min, float[] max, float[] pivot, float[] rotation, Face[] faces) {}

    /** A named attachment point of a bone (a Bedrock locator): offset in model space and rotation in degrees. */
    public record Locator(String name, float[] offset, float[] rotation) {}

    /** A bone: name, parent index (−1 = root), pivot (model space), rest rotation (degrees), cubes and locators. */
    public record Bone(String name, int parent, float[] pivot, float[] rotation, List<Cube> cubes, List<Locator> locators) {}

    /**
     * A parsed geometry: identifier, texture size in pixels, bones (parents always before children), the rest-pose
     * bounds (model space) and the warnings of the subset (ignored features), in file order.
     */
    public record Geometry(String identifier, String formatVersion, int textureWidth, int textureHeight, List<Bone> bones,
                           float[] boundsMin, float[] boundsMax, List<String> warnings) {
        /** Bone index by name, or −1. */
        public int bone(String name) {
            for (int i = 0; i < bones.size(); i++) if (bones.get(i).name().equals(name)) return i;
            return -1;
        }

        /** Number of cubes. */
        public int cubes() {
            int n = 0;
            for (Bone b : bones) n += b.cubes().size();
            return n;
        }

        /** Center of the rest-pose bounds, model space. */
        public float[] center() {
            return new float[] {(boundsMin[0] + boundsMax[0]) / 2, (boundsMin[1] + boundsMax[1]) / 2, (boundsMin[2] + boundsMax[2]) / 2};
        }
    }

    /** Raised for a file outside the supported subset; the message says what and where. */
    public static final class FormatException extends RuntimeException {
        public FormatException(String message) { super(message); }
    }

    // ------------------------------------------------------------------------------------------------ parsing

    /**
     * Parses a {@code .geo.json} document. {@code identifier} picks one geometry of a multi-geometry file (with or
     * without the {@code geometry.} prefix); null takes the first. Throws {@link FormatException} on anything outside
     * the supported subset that cannot be skipped safely.
     */
    public static Geometry parse(String json, String identifier) {
        if (json == null) throw new FormatException("empty file");
        if (json.length() > MAX_CHARS) throw new FormatException("file larger than " + MAX_CHARS + " characters");
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (RuntimeException bad) {
            throw new FormatException("not valid JSON: " + bad.getMessage());
        }
        if (!root.isJsonObject()) throw new FormatException("the root must be an object");
        JsonObject top = root.getAsJsonObject();
        String version = top.has("format_version") ? top.get("format_version").getAsString() : "?";
        List<String> warnings = new ArrayList<>();
        JsonObject chosen = null;
        String id = null;
        int tw = 0, th = 0;
        if (top.has("minecraft:geometry")) {
            JsonArray list = top.getAsJsonArray("minecraft:geometry");
            for (JsonElement e : list) {
                JsonObject g = e.getAsJsonObject();
                JsonObject d = g.has("description") ? g.getAsJsonObject("description") : new JsonObject();
                String gid = d.has("identifier") ? d.get("identifier").getAsString() : "geometry.unknown";
                if (identifier == null || matches(gid, identifier)) {
                    chosen = g;
                    id = gid;
                    tw = d.has("texture_width") ? d.get("texture_width").getAsInt() : 64;
                    th = d.has("texture_height") ? d.get("texture_height").getAsInt() : 64;
                    break;
                }
            }
        } else {
            // Legacy 1.8.0 / 1.10.0: "geometry.name" (or "geometry.name:parent") objects at the root.
            for (Map.Entry<String, JsonElement> e : top.entrySet()) {
                if (!e.getKey().startsWith("geometry.")) continue;
                String gid = e.getKey().contains(":") ? e.getKey().substring(0, e.getKey().indexOf(':')) : e.getKey();
                if (e.getKey().contains(":")) warnings.add("legacy geometry inheritance '" + e.getKey() + "' is ignored");
                if (identifier == null || matches(gid, identifier)) {
                    chosen = e.getValue().getAsJsonObject();
                    id = gid;
                    tw = chosen.has("texturewidth") ? chosen.get("texturewidth").getAsInt() : 64;
                    th = chosen.has("textureheight") ? chosen.get("textureheight").getAsInt() : 64;
                    break;
                }
            }
        }
        if (chosen == null)
            throw new FormatException(identifier == null ? "no geometry found (expected minecraft:geometry or geometry.*)"
                : "geometry '" + identifier + "' not found");
        if (tw <= 0 || th <= 0 || tw > 8192 || th > 8192) throw new FormatException("texture size must be 1..8192, got " + tw + " × " + th);
        if (chosen.has("texture_meshes")) warnings.add("texture_meshes are not supported and are ignored");
        List<Bone> bones = new ArrayList<>();
        Map<String, Integer> index = new HashMap<>();
        List<JsonObject> raw = new ArrayList<>();
        if (chosen.has("bones")) for (JsonElement e : chosen.getAsJsonArray("bones")) raw.add(e.getAsJsonObject());
        if (raw.size() > MAX_BONES) throw new FormatException("more than " + MAX_BONES + " bones");
        // Parents before children (files usually are; sort when they are not), cycles and unknown parents rejected.
        List<JsonObject> ordered = order(raw);
        int cubes = 0, locators = 0;
        for (JsonObject b : ordered) {
            String name = b.has("name") ? b.get("name").getAsString() : "bone" + bones.size();
            if (index.containsKey(name)) throw new FormatException("duplicate bone name '" + name + "'");
            int parent = -1;
            if (b.has("parent")) {
                Integer p = index.get(b.get("parent").getAsString());
                if (p == null) throw new FormatException("bone '" + name + "' has an unknown parent '" + b.get("parent").getAsString() + "'");
                parent = p;
            }
            float[] pivot = mirrorX(vec(b, "pivot", 0));
            float[] rotation = mirrorRotation(vec(b, "rotation", 0));
            boolean boneMirror = b.has("mirror") && b.get("mirror").getAsBoolean();
            float boneInflate = b.has("inflate") ? b.get("inflate").getAsFloat() : 0;
            if (b.has("poly_mesh")) warnings.add("bone '" + name + "': poly_mesh is not supported and is ignored");
            if (b.has("binding")) warnings.add("bone '" + name + "': binding is ignored");
            List<Cube> list = new ArrayList<>();
            if (b.has("cubes")) for (JsonElement ce : b.getAsJsonArray("cubes")) {
                if (++cubes > MAX_CUBES) throw new FormatException("more than " + MAX_CUBES + " cubes");
                list.add(cube(ce.getAsJsonObject(), name, boneMirror, boneInflate, tw, th, warnings));
            }
            List<Locator> locs = new ArrayList<>();
            if (b.has("locators")) for (Map.Entry<String, JsonElement> le : b.getAsJsonObject("locators").entrySet()) {
                if (++locators > MAX_LOCATORS) throw new FormatException("more than " + MAX_LOCATORS + " locators");
                JsonElement v = le.getValue();
                float[] offset, rot = new float[3];
                if (v.isJsonArray()) offset = mirrorX(array(v.getAsJsonArray(), le.getKey()));
                else {
                    JsonObject o = v.getAsJsonObject();
                    offset = mirrorX(vec(o, "offset", 0));
                    rot = mirrorRotation(vec(o, "rotation", 0));
                }
                locs.add(new Locator(le.getKey(), offset, rot));
            }
            index.put(name, bones.size());
            bones.add(new Bone(name, parent, pivot, rotation, List.copyOf(list), List.copyOf(locs)));
        }
        if (bones.isEmpty()) throw new FormatException("the geometry has no bones");
        float[][] bounds = restBounds(bones);
        return new Geometry(id, version, tw, th, Collections.unmodifiableList(bones), bounds[0], bounds[1], List.copyOf(warnings));
    }

    private static boolean matches(String gid, String wanted) {
        return gid.equals(wanted) || gid.equals("geometry." + wanted);
    }

    private static List<JsonObject> order(List<JsonObject> raw) {
        Map<String, JsonObject> byName = new HashMap<>();
        for (JsonObject b : raw) if (b.has("name")) byName.put(b.get("name").getAsString(), b);
        List<JsonObject> out = new ArrayList<>(raw.size());
        java.util.Set<JsonObject> done = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (JsonObject b : raw) visit(b, byName, done, out, 0);
        return out;
    }

    private static void visit(JsonObject b, Map<String, JsonObject> byName, java.util.Set<JsonObject> done, List<JsonObject> out, int depth) {
        if (done.contains(b)) return;
        if (depth > MAX_BONES) throw new FormatException("bone parents form a cycle");
        if (b.has("parent")) {
            JsonObject p = byName.get(b.get("parent").getAsString());
            if (p != null) visit(p, byName, done, out, depth + 1);
        }
        if (done.add(b)) out.add(b);
    }

    private static Cube cube(JsonObject c, String bone, boolean boneMirror, float boneInflate, int tw, int th, List<String> warnings) {
        float[] origin = vec(c, "origin", 0), size = vec(c, "size", 0);
        for (float s : size) if (s < 0 || s > 4096) throw new FormatException("bone '" + bone + "': cube size must be 0..4096");
        float inflate = c.has("inflate") ? c.get("inflate").getAsFloat() : boneInflate;
        boolean mirror = c.has("mirror") ? c.get("mirror").getAsBoolean() : boneMirror;
        // Bedrock → model space: x mirrored.
        float[] min = {-(origin[0] + size[0]) - inflate, origin[1] - inflate, origin[2] - inflate};
        float[] max = {-origin[0] + inflate, origin[1] + size[1] + inflate, origin[2] + size[2] + inflate};
        float[] pivot = c.has("pivot") ? mirrorX(vec(c, "pivot", 0)) : new float[] {(min[0] + max[0]) / 2, (min[1] + max[1]) / 2, (min[2] + max[2]) / 2};
        float[] rotation = mirrorRotation(vec(c, "rotation", 0));
        Face[] faces = new Face[6];
        JsonElement uv = c.get("uv");
        float w = size[0], h = size[1], d = size[2];
        if (uv == null || uv.isJsonArray()) {
            float[] o = uv == null ? new float[2] : array2(uv.getAsJsonArray());
            boxUv(faces, o[0], o[1], w, h, d, mirror);
        } else {
            JsonObject per = uv.getAsJsonObject();
            for (int f = 0; f < 6; f++) {
                if (!per.has(FACES[f])) continue;
                JsonObject face = per.getAsJsonObject(FACES[f]);
                if (face.has("material_instance")) warnings.add("bone '" + bone + "': per-face material_instance is ignored");
                float[] at = face.has("uv") ? array2(face.getAsJsonArray("uv")) : new float[2];
                float[] span = face.has("uv_size") ? array2(face.getAsJsonArray("uv_size")) : new float[2];
                // Bedrock applies mirror to box UV only; per-face rectangles are taken as written.
                faces[f] = new Face(at[0], at[1], at[0] + span[0], at[1] + span[1]);
            }
        }
        // Zero-area sides are dropped (a plane keeps its two faces).
        float[] ext = {max[0] - min[0], max[1] - min[1], max[2] - min[2]};
        if (ext[0] <= 1e-6f || ext[1] <= 1e-6f) { faces[0] = null; faces[2] = null; }
        if (ext[2] <= 1e-6f || ext[1] <= 1e-6f) { faces[1] = null; faces[3] = null; }
        if (ext[0] <= 1e-6f || ext[2] <= 1e-6f) { faces[4] = null; faces[5] = null; }
        return new Cube(min, max, pivot, rotation, faces);
    }

    /**
     * The standard box UV layout (Java {@code ModelPart} and Bedrock), in texture pixels: the top row holds up
     * ({@code u+d}) and down ({@code u+d+w}), the side row at {@code v+d} holds east, north, west and south. Mirror
     * flips every face horizontally and swaps east and west.
     */
    static void boxUv(Face[] faces, float u, float v, float w, float h, float d, boolean mirror) {
        Face north = new Face(u + d, v + d, u + d + w, v + d + h);
        Face east = new Face(u, v + d, u + d, v + d + h);
        Face south = new Face(u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h);
        Face west = new Face(u + d + w, v + d, u + 2 * d + w, v + d + h);
        // Up and down as the per-face convention: (u0, v0) at (x min, z min), (u1, v1) at (x max, z max).
        Face up = new Face(u + d + w, v + d, u + d, v);
        Face down = new Face(u + d + 2 * w, v + d, u + d + w, v);
        if (mirror) {
            Face e = east;
            east = flip(west);
            west = flip(e);
            north = flip(north);
            south = flip(south);
            up = flip(up);
            down = flip(down);
        }
        faces[0] = north; faces[1] = east; faces[2] = south; faces[3] = west; faces[4] = up; faces[5] = down;
    }

    private static Face flip(Face f) { return new Face(f.u1, f.v0, f.u0, f.v1); }

    private static float[] vec(JsonObject o, String key, float otherwise) {
        if (!o.has(key)) return new float[] {otherwise, otherwise, otherwise};
        JsonElement e = o.get(key);
        if (e.isJsonPrimitive()) {
            float v = number(e, key);
            return new float[] {v, v, v};
        }
        return array(e.getAsJsonArray(), key);
    }

    private static float[] array(JsonArray a, String key) {
        if (a.size() != 3) throw new FormatException("'" + key + "' must have 3 numbers");
        return new float[] {number(a.get(0), key), number(a.get(1), key), number(a.get(2), key)};
    }

    private static float[] array2(JsonArray a) {
        if (a.size() < 2) throw new FormatException("a UV needs 2 numbers");
        return new float[] {number(a.get(0), "uv"), number(a.get(1), "uv")};
    }

    private static float number(JsonElement e, String key) {
        try {
            float v = e.getAsFloat();
            if (!Float.isFinite(v)) throw new FormatException("'" + key + "' is not finite");
            return v;
        } catch (RuntimeException bad) {
            if (bad instanceof FormatException f) throw f;
            throw new FormatException("'" + key + "' must be a number, got " + e);
        }
    }

    static float[] mirrorX(float[] v) { return new float[] {-v[0], v[1], v[2]}; }

    static float[] mirrorRotation(float[] r) { return new float[] {-r[0], -r[1], r[2]}; }

    // ------------------------------------------------------------------------------------------------ mesh

    /**
     * A baked mesh: four vertices per quad, quads sorted by material group (group {@code g} owns quads
     * {@code groupStart[g] .. groupStart[g] + groupQuads[g] - 1}). Positions are in model space (rest pose, cube
     * rotations applied, bone transforms not), UVs normalized 0..1, normals unit, {@code bones} the bone of each vertex.
     */
    public record Mesh(float[] positions, float[] uvs, float[] normals, int[] bones, int quads, int[] groupStart, int[] groupQuads) {
        /** Number of vertices. */
        public int vertices() { return quads * 4; }
    }

    /**
     * Bakes the geometry: every face of every cube becomes a quad of its bone, assigned to {@code groupOf[bone]}
     * (0..groups−1). Vertex order per quad: top left, top right, bottom right, bottom left of the texture rectangle.
     */
    public static Mesh bake(Geometry g, int[] groupOf, int groups) {
        int total = 0;
        for (Bone b : g.bones()) for (Cube c : b.cubes()) for (Face f : c.faces()) if (f != null) total++;
        float[] pos = new float[total * 12], uv = new float[total * 8], nor = new float[total * 12];
        int[] bones = new int[total * 4];
        int[] start = new int[groups], count = new int[groups];
        for (int bi = 0; bi < g.bones().size(); bi++) {
            int grp = Math.clamp(groupOf[bi], 0, groups - 1);
            for (Cube c : g.bones().get(bi).cubes()) for (Face f : c.faces()) if (f != null) count[grp]++;
        }
        for (int i = 1; i < groups; i++) start[i] = start[i - 1] + count[i - 1];
        int[] at = start.clone();
        float tw = g.textureWidth(), th = g.textureHeight();
        for (int bi = 0; bi < g.bones().size(); bi++) {
            int grp = Math.clamp(groupOf[bi], 0, groups - 1);
            for (Cube c : g.bones().get(bi).cubes()) {
                double[] rot = ModelMath.euler(c.rotation()[0], c.rotation()[1], c.rotation()[2]);
                for (int f = 0; f < 6; f++) {
                    Face face = c.faces()[f];
                    if (face == null) continue;
                    int q = at[grp]++;
                    float[][] corners = corners(c, f);
                    float[] n = NORMALS[f];
                    double[] rn = ModelMath.rotate(rot, n[0], n[1], n[2]);
                    float[][] uvs = {{face.u0, face.v0}, {face.u1, face.v0}, {face.u1, face.v1}, {face.u0, face.v1}};
                    for (int k = 0; k < 4; k++) {
                        float[] p = corners[k];
                        double[] r = ModelMath.rotate(rot, p[0] - c.pivot()[0], p[1] - c.pivot()[1], p[2] - c.pivot()[2]);
                        int vi = q * 4 + k;
                        pos[vi * 3] = (float) r[0] + c.pivot()[0];
                        pos[vi * 3 + 1] = (float) r[1] + c.pivot()[1];
                        pos[vi * 3 + 2] = (float) r[2] + c.pivot()[2];
                        uv[vi * 2] = uvs[k][0] / tw;
                        uv[vi * 2 + 1] = uvs[k][1] / th;
                        nor[vi * 3] = (float) rn[0]; nor[vi * 3 + 1] = (float) rn[1]; nor[vi * 3 + 2] = (float) rn[2];
                        bones[vi] = bi;
                    }
                }
            }
        }
        return new Mesh(pos, uv, nor, bones, total, start, count);
    }

    private static final float[][] NORMALS = {{0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

    /**
     * Corners of face {@code f} in the order of its texture rectangle (top left, top right, bottom right, bottom left
     * as seen from outside; up and down: (x min, z min), (x max, z min), (x max, z max), (x min, z max)).
     */
    static float[][] corners(Cube c, int f) {
        float x0 = c.min()[0], y0 = c.min()[1], z0 = c.min()[2], x1 = c.max()[0], y1 = c.max()[1], z1 = c.max()[2];
        return switch (f) {
            case 0 -> new float[][] {{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}};   // north: right is −x
            case 1 -> new float[][] {{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}};   // east: right is −z
            case 2 -> new float[][] {{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}};   // south: right is +x
            case 3 -> new float[][] {{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}};   // west: right is +z
            case 4 -> new float[][] {{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}};   // up
            default -> new float[][] {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}};  // down
        };
    }

    /** Rest-pose bounds of every cube corner, model space ({min, max}); a model without cubes uses its pivots. */
    static float[][] restBounds(List<Bone> bones) {
        float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        float[][] rest = ModelMath.restPose(bones);
        boolean any = false;
        for (int bi = 0; bi < bones.size(); bi++) {
            for (Cube c : bones.get(bi).cubes()) {
                double[] rot = ModelMath.euler(c.rotation()[0], c.rotation()[1], c.rotation()[2]);
                for (int k = 0; k < 8; k++) {
                    float x = (k & 1) == 0 ? c.min()[0] : c.max()[0], y = (k & 2) == 0 ? c.min()[1] : c.max()[1],
                        z = (k & 4) == 0 ? c.min()[2] : c.max()[2];
                    double[] r = ModelMath.rotate(rot, x - c.pivot()[0], y - c.pivot()[1], z - c.pivot()[2]);
                    float[] p = ModelMath.transform(rest[bi], (float) r[0] + c.pivot()[0], (float) r[1] + c.pivot()[1], (float) r[2] + c.pivot()[2]);
                    for (int a = 0; a < 3; a++) { min[a] = Math.min(min[a], p[a]); max[a] = Math.max(max[a], p[a]); }
                    any = true;
                }
            }
        }
        if (!any) for (Bone b : bones) for (int a = 0; a < 3; a++) {
            min[a] = Math.min(min[a], b.pivot()[a] - .5f);
            max[a] = Math.max(max[a], b.pivot()[a] + .5f);
        }
        return new float[][] {min, max};
    }

    /** Readable summary for logs and diagnostics. */
    public static String describe(Geometry g) {
        return String.format(Locale.ROOT, "%s (format %s, %d bones, %d cubes, texture %d × %d)", g.identifier(), g.formatVersion(),
            g.bones().size(), g.cubes(), g.textureWidth(), g.textureHeight());
    }
}
