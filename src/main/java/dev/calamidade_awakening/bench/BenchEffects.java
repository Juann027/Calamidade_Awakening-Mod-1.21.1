package dev.calamidade_awakening.bench;

import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.TerrainEdit;
import dev.calamidade_awakening.api.v1.TerrainShape;
import dev.calamidade_awakening.api.v1.Timeline;
import net.minecraft.resources.ResourceLocation;

/**
 * Invisible effects that carry the terrain edits of {@code /autobenchmark} (0.21.x). Each commits one tick after it
 * starts, so a plan still running at that moment shows the marker wait the benchmark is there to measure. Registered on
 * both sides during mod construction, in their own namespace ({@code calamidade_awakening} is reserved for engine effects).
 */
public final class BenchEffects {
    public static final String NAMESPACE = "calamidade_bench";
    /** Sphere of radius 24 (about 58 000 planned positions, the matrix's "r24 edit"). */
    public static final ResourceLocation SPHERE = ResourceLocation.fromNamespaceAndPath(NAMESPACE, "sphere_r24");
    /** Rough crater of radius 48 and depth 20 (the large plan of computeBaseline section 6). */
    public static final ResourceLocation CRATER = ResourceLocation.fromNamespaceAndPath(NAMESPACE, "crater_r48");
    /** Scale suite: Hyperion-size bowl (S1, S2), full-depth column (S3), largest single edit (S4). */
    public static final ResourceLocation HYPERION = ResourceLocation.fromNamespaceAndPath(NAMESPACE, "scale_r56");
    public static final ResourceLocation COLUMN = ResourceLocation.fromNamespaceAndPath(NAMESPACE, "scale_column");
    public static final ResourceLocation BLOCK = ResourceLocation.fromNamespaceAndPath(NAMESPACE, "scale_block");
    /** (0.22.x) Railgun suite: radius-200 full-height column. */
    public static final ResourceLocation RAILGUN = ResourceLocation.fromNamespaceAndPath(NAMESPACE, "railgun_r200");
    /** Ticks each bench effect lives; the edit commits at tick {@link #MARKER}. */
    static final int TICKS = 40, MARKER = 1;

    private BenchEffects() {}

    public static void register() {
        add(SPHERE, 24, BenchPlan.sphere());
        add(CRATER, 48, BenchPlan.crater());
        add(HYPERION, 56, BenchPlan.hyperion());
        add(COLUMN, 64, BenchPlan.column());
        add(BLOCK, 94, BenchPlan.block());
        add(RAILGUN, 280, BenchPlan.railgun());
    }

    private static void add(ResourceLocation id, double radius, TerrainShape shape) {
        Effects.register(id, new Effects.Definition(TICKS, radius, 0xFF808080, Effects.Shape.NONE, Effects.Material.NONE,
            null, null).withRange(256));
        Effects.timeline(id, Timeline.builder(TICKS).marker("impact", MARKER).build());
        Effects.terrain(id, TerrainEdit.carve(shape).commitAt("impact").build());
    }
}
