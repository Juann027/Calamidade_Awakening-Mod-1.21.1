package dev.calamidade_awakening.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Trail textures (0.16.0): one shared entry per PNG, loaded through the game's texture manager (so resource packs and
 * reloads behave like any other texture). A PNG that does not exist falls back to the engine's soft ribbon and is
 * logged once. Indices are stable until {@link #clear} (resource reload, logout).
 */
final class TrailTextures {
    private static final Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private final Map<String, Integer> indices = new HashMap<>();
    private final List<String> names = new ArrayList<>();
    private final Map<String, AbstractTexture> loaded = new HashMap<>();
    private final java.util.Set<String> missing = new java.util.HashSet<>();

    /** Stable index of a texture name. */
    int index(String name) {
        Integer i = indices.get(name);
        if (i != null) return i;
        names.add(name);
        indices.put(name, names.size() - 1);
        return names.size() - 1;
    }

    /** Name of an index. */
    String name(int index) { return names.get(index); }

    /** The texture of {@code name}, or of {@code fallback} when that PNG is missing (logged once). */
    AbstractTexture resolve(String name, String fallback) {
        AbstractTexture t = loaded.get(name);
        if (t != null) return t;
        if (!missing.contains(name)) {
            ResourceLocation id = ResourceLocation.parse(name);
            Minecraft mc = Minecraft.getInstance();
            if (mc.getResourceManager().getResource(id).isPresent()) {
                t = mc.getTextureManager().getTexture(id);
                loaded.put(name, t);
                return t;
            }
            missing.add(name);
            LOGGER.warn("Trail texture {} not found; using the engine's soft ribbon", name);
        }
        return name.equals(fallback) ? Minecraft.getInstance().getTextureManager().getTexture(
            net.minecraft.client.renderer.texture.MissingTextureAtlasSprite.getLocation()) : resolve(fallback, fallback);
    }

    /** Distinct textures resolved so far. */
    int size() { return loaded.size(); }

    /** Missing PNGs reported so far. */
    int missing() { return missing.size(); }

    /** Forgets every entry (the texture manager owns the GPU textures and reloads them itself). */
    void clear() {
        indices.clear();
        names.clear();
        loaded.clear();
        missing.clear();
    }
}
