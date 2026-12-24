package dev.calamidade_awakening.terrain;

import dev.calamidade_awakening.api.TerrainPlan;
import dev.calamidade_awakening.api.v1.EffectSource;
import dev.calamidade_awakening.config.ServerConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Protection checks of a planned terrain edit (0.11.1), run once on the server thread when the plan is ready, right
 * after {@code TerrainEditEvent}. Three layers, in order:
 * <ol>
 *   <li><b>Rules of the game:</b> world border for every source; spawn protection (the server's own check, with the
 *   operator bypass, for a player source; the same area without bypass for other sources); a player source that may
 *   not build (adventure, spectator) refuses the whole edit.</li>
 *   <li><b>Explosion events of NeoForge</b> ({@code terrainExplosionEvent}): a synthetic {@link Explosion} at the
 *   origin, with the source entity of the effect, carrying the positions the edit may change; {@code ExplosionEvent.Start}
 *   (cancelled: the edit is refused) and {@code ExplosionEvent.Detonate} (positions the listeners remove are left out of
 *   the commit). The explosion is never run: no damage, particles, sound or drops. Protection mods that already handle
 *   explosions (claims, regions) protect their areas without knowing the Calamidade.</li>
 *   <li>The result is a bit per plan entry (in plan order) that the commit checks before each write.</li>
 * </ol>
 * Positions offered to the listeners are those that would change at this moment: not air, or a fill or structure
 * write. An entry not offered (air then) is skipped by the commit if something was built there before the marker, so
 * nothing is changed without passing the listeners.
 *
 * <p>0.21.x (compute study): the spawn protection answer is resolved once per check instead of once per position
 * ({@link #spawnRule}), the positions kept by the listeners are matched without a hash set when the listeners changed
 * nothing ({@link GuardRules#keptByListeners}), and the result carries the time of each phase for the report.
 */
final class TerrainGuard {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private TerrainGuard() {}

    /**
     * Outcome: {@code refusal} not null when the whole edit is refused; otherwise {@code allowed} (null = every entry)
     * and how many entries each layer left out. 0.21.x: server-thread time of each phase, in nanoseconds: rules and
     * block reads ({@code rulesNanos}), the explosion events with their listeners ({@code listenersNanos}) and the
     * matching of the kept positions ({@code matchNanos}).
     */
    record Result(TerrainWorks.Reason refusal, BitSet allowed, int byRules, int byListeners, int offered,
                  long rulesNanos, long listenersNanos, long matchNanos) {
        static Result refused(TerrainWorks.Reason reason) { return refused(reason, 0, 0, 0); }

        static Result refused(TerrainWorks.Reason reason, long rulesNanos, long listenersNanos, long matchNanos) {
            return new Result(reason, null, 0, 0, 0, rulesNanos, listenersNanos, matchNanos);
        }
    }

    /** Online player behind the source, or null (not a player source, or the player left). */
    static ServerPlayer player(ServerLevel level, EffectSource source, Entity entity) {
        if (entity instanceof ServerPlayer player) return player;
        if (source.kind() == EffectSource.Kind.PLAYER && source.uuid() != null)
            return level.getServer().getPlayerList().getPlayer(source.uuid());
        return null;
    }

    /** A player that may not build (adventure, spectator) cannot start terrain edits. */
    static boolean mayEdit(ServerPlayer player) {
        return player == null || (player.mayBuild() && !player.isSpectator());
    }

    /**
     * Spawn protection: for a player, the server's own check ({@code MinecraftServer.isUnderSpawnProtection}: dedicated
     * server, overworld, operators exist, the player is not an operator, Chebyshev distance to the world spawn up to
     * {@code spawn-protection}); for other sources the same area without the operator bypass (conferred with
     * {@code javap -c} in {@code DedicatedServer.isUnderSpawnProtection}).
     */
    static boolean underSpawnProtection(ServerLevel level, BlockPos pos, Player player) {
        MinecraftServer server = level.getServer();
        if (player != null) return server.isUnderSpawnProtection(level, pos, player);
        if (!server.isDedicatedServer() || level.dimension() != Level.OVERWORLD) return false;
        int radius = server.getSpawnProtectionRadius();
        if (radius <= 0 || server.getPlayerList().getOps().isEmpty()) return false;
        return spawnArea(level.getSharedSpawnPos(), pos, radius);
    }

    /**
     * Spawn protection resolved once for a check (0.21.x, revised after the review of PR #9). Vanilla's answer depends
     * on the position only through the horizontal Chebyshev distance to the world spawn, and its other inputs
     * (operators, dimension, options, the source) do not change while the check runs; asking once per position repeated
     * the operator lookup tens of thousands of times. The square is used only when the rule is proven to be vanilla's
     * code ({@link #vanillaSpawnRule}; always for a non-player source, whose rule is Calamidade's own copy) and the
     * shortcut is not disabled in the config, and then only if the source's answer matches the square at every probe
     * ({@link GuardRules#spawnProbes}: corners, centre, spawn side and both sides of each square edge, at three heights).
     * Null tells the caller to ask for every position, exactly as before 0.21.x.
     */
    static GuardRules.Spawn spawnRule(ServerLevel level, TerrainPlan plan, Player player) {
        boolean proven = ServerConfig.terrainSpawnShortcut()
            && (player == null || vanillaSpawnRule(level.getServer()));
        if (!proven) return null;
        BlockPos spawn = level.getSharedSpawnPos();
        int radius = level.getServer().getSpawnProtectionRadius();
        GuardRules.Spawn candidate = underSpawnProtection(level, spawn, player)
            ? GuardRules.Spawn.of(spawn.getX(), spawn.getZ(), radius) : GuardRules.Spawn.NONE;
        int[] probes = GuardRules.spawnProbes(plan.minX(), plan.minY(), plan.minZ(), plan.maxX(), plan.maxY(), plan.maxZ(),
            spawn.getX(), spawn.getZ(), Math.max(0, radius));
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        return GuardRules.resolveSpawn(candidate, true, probes,
            (x, y, z) -> underSpawnProtection(level, probe.set(x, y, z), player));
    }

    /**
     * Server classes whose {@code isUnderSpawnProtection} is vanilla code, compared by name so the singleplayer server
     * class is never loaded on a dedicated server. The singleplayer one is matched by its simple name inside Minecraft's
     * own packages: this file must not name client packages (ArchitectureCheck), and a name is all that is compared.
     */
    private static final Set<String> VANILLA_SERVERS = Set.of("net.minecraft.server.MinecraftServer",
        "net.minecraft.server.dedicated.DedicatedServer");
    private static final String SINGLEPLAYER_SERVER = "IntegratedServer";

    private static boolean vanillaServerClass(Class<?> type) {
        return VANILLA_SERVERS.contains(type.getName())
            || type.getName().startsWith("net.minecraft.") && type.getSimpleName().equals(SINGLEPLAYER_SERVER);
    }
    /** Mixin selectors that could name the method: its Mojang name (NeoForge runs with Mojang names in 1.21.1). */
    private static final String SPAWN_METHOD = "isUnderSpawnProtection";
    /** Per server class: "" when the rule is proven vanilla, otherwise why not (for /calamidade terrain stats). */
    private static final Map<Class<?>, String> PROVEN = new ConcurrentHashMap<>();

    /**
     * True only when the server's {@code isUnderSpawnProtection} is known to be vanilla's code: the method is declared by
     * a vanilla server class (no subclass override), and no mixin applied to the server class or any of its superclasses
     * names it, overwrites it or selects methods by wildcard or regular expression. Anything that cannot be read (the
     * Mixin API changed, a module refused access) counts as not proven. Cached per server class, since mixins are applied
     * when the class loads. Coremods that rewrite the method without Mixin are not visible here; the probes and the
     * {@code terrainSpawnShortcut} option cover that case.
     */
    static boolean vanillaSpawnRule(MinecraftServer server) {
        return PROVEN.computeIfAbsent(server.getClass(), TerrainGuard::proveVanillaSpawnRule).isEmpty();
    }

    /** One line for the stats: whether the spawn shortcut can be used on this server, and why not. */
    static String spawnShortcutState(MinecraftServer server) {
        if (!ServerConfig.terrainSpawnShortcut()) return "spawn shortcut: off in the config (every position asked)";
        String reason = PROVEN.computeIfAbsent(server.getClass(), TerrainGuard::proveVanillaSpawnRule);
        return reason.isEmpty() ? "spawn shortcut: on (vanilla rule proven, probes at three heights)"
            : "spawn shortcut: off for players, " + reason + " (every position asked)";
    }

    private static String proveVanillaSpawnRule(Class<?> serverClass) {
        try {
            var method = serverClass.getMethod(SPAWN_METHOD, ServerLevel.class, BlockPos.class, Player.class);
            if (!vanillaServerClass(method.getDeclaringClass()))
                return "overridden by " + method.getDeclaringClass().getName();
            Class<?> classInfo = Class.forName("org.spongepowered.asm.mixin.transformer.ClassInfo");
            Class<?> mixinInfo = Class.forName("org.spongepowered.asm.mixin.extensibility.IMixinInfo");
            var forName = classInfo.getMethod("forName", String.class);
            var applied = classInfo.getMethod("getAppliedMixins");
            var classNode = mixinInfo.getMethod("getClassNode", int.class);
            var mixinName = mixinInfo.getMethod("getClassName");
            // Names the server classes really have now (Mojang names on NeoForge, mixin-added members included): a
            // selector naming anything else was written against other mappings and is translated by a reference map,
            // so what it targets cannot be known here.
            Set<String> names = new HashSet<>(Set.of("<init>", "<clinit>"));
            Set<String> owners = new HashSet<>();
            for (Class<?> c = serverClass; c != null; c = c.getSuperclass()) {
                owners.add(c.getName().replace('.', '/'));
                for (var m : c.getDeclaredMethods()) names.add(m.getName());
                for (var f : c.getDeclaredFields()) names.add(f.getName());
            }
            for (var m : serverClass.getMethods()) names.add(m.getName());
            for (Class<?> c = serverClass; c != null && c != Object.class; c = c.getSuperclass()) {
                Object info = forName.invoke(null, c.getName().replace('.', '/'));
                if (info == null) return "no mixin information for " + c.getName();
                for (Object mixin : (Iterable<?>) applied.invoke(info)) {
                    Object node = classNode.invoke(mixin, 0);
                    String why = "mixin " + mixinName.invoke(mixin);
                    for (String field : new String[] {"visibleAnnotations", "invisibleAnnotations"}) {
                        Object annotations = node.getClass().getField(field).get(node);
                        if (GuardRules.mentions(annotations, SPAWN_METHOD)) return why + " may change it";
                    }
                    for (Object m : (Iterable<?>) node.getClass().getField("methods").get(node)) {
                        Object name = m.getClass().getField("name").get(m);
                        if (SPAWN_METHOD.equals(name)) return why + " may change it";
                        for (String field : new String[] {"visibleAnnotations", "invisibleAnnotations"}) {
                            Object annotations = m.getClass().getField(field).get(m);
                            if (GuardRules.mentions(annotations, SPAWN_METHOD)) return why + " may change it";
                            if (GuardRules.unresolved(annotations, names, owners))
                                return why + " targets names of another mapping";
                            if (!names.contains(name) && GuardRules.annotated(annotations, "Lorg/spongepowered/asm/mixin/Overwrite;"))
                                return why + " overwrites a method by another mapping's name";
                        }
                    }
                }
                if (c.getName().equals("net.minecraft.server.MinecraftServer")) break;
            }
            return "";
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unknown) {
            LOGGER.debug("Spawn protection shortcut off: the server's rule could not be proven vanilla ({})", unknown.toString());
            return "rule not readable (" + unknown.getClass().getSimpleName() + ")";
        }
    }

    /** True when {@code pos} is within {@code radius} blocks (Chebyshev, horizontal) of {@code spawn}: vanilla's square. */
    static boolean spawnArea(BlockPos spawn, BlockPos pos, int radius) {
        return Math.max(Math.abs(pos.getX() - spawn.getX()), Math.abs(pos.getZ() - spawn.getZ())) <= radius;
    }

    /** Runs the three layers for a plan (server thread). */
    static Result check(ServerLevel level, TerrainPlan plan, Vec3 origin, EffectSource source, Entity entity,
                        ServerConfig.Terrain rules) {
        Pass pass = Pass.begin(level, plan, origin, source, entity, rules);
        if (pass.early != null) return pass.early;
        pass.step(Long.MAX_VALUE);
        return pass.finish();
    }

    /**
     * 0.22.x: the same check, resumable. The rules and block reads walk the plan section by section and can stop when
     * a tick's time is spent ({@link #step}); the explosion events then see every offered position at once
     * ({@link #finish}), exactly as {@link #check} does. A hero effect planned well before its marker is checked over
     * several ticks this way instead of stalling one tick for a few hundred milliseconds. What a section held is read
     * when its turn comes, as a commit long after the check already accepted.
     */
    static final class Pass {
        private final ServerLevel level;
        private final TerrainPlan plan;
        private final Vec3 origin;
        private final Entity entity;
        private final ServerPlayer player;
        private final boolean events, spawnPerPosition;
        private final GuardRules.Spawn spawnSquare;
        private final WorldBorder border;
        private final BitSet allowed;
        private final List<BlockPos> offered;
        /** Plan entry of each offered position; -1 - k for the k-th probe of a sampled section (0.22.x). */
        private final it.unimi.dsi.fastutil.ints.IntArrayList offeredIndex;
        /**
         * (0.22.x) Sections carved in full of a plan above {@link #SAMPLE_ABOVE} entries are offered to the explosion
         * listeners as {@link #PROBES} probes each (the eight corners and the centre) instead of 4096 positions; the
         * section is allowed only when every probe is kept. Exact for protections that work by chunk or by section
         * (claim mods), conservative for those that cover a probe, and blind to a protected area smaller than a
         * section that touches none of them. Below the threshold every position is offered, as before.
         */
        static final int SAMPLE_ABOVE = 2_000_000, PROBES = 9;
        private final boolean sample;
        private final it.unimi.dsi.fastutil.ints.IntArrayList sampledStart = new it.unimi.dsi.fastutil.ints.IntArrayList();
        private int[] sampledKept;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private int byRules, global, next;
        private long rulesNanos;
        /** Set when the check ended before any block was read (no permission). */
        final Result early;

        private Pass(ServerLevel level, TerrainPlan plan, Vec3 origin, Entity entity, ServerPlayer player,
                     ServerConfig.Terrain rules, Result early) {
            this.level = level;
            this.plan = plan;
            this.origin = origin;
            this.entity = entity;
            this.player = player;
            this.early = early;
            this.events = rules.explosionEvent();
            boolean spawn = rules.spawnProtection();
            this.spawnSquare = spawn && early == null ? spawnRule(level, plan, player) : GuardRules.Spawn.NONE;
            this.spawnPerPosition = spawn && spawnSquare == null;
            this.border = level.getWorldBorder();
            this.allowed = early == null ? new BitSet(plan.total()) : null;
            this.offered = events && early == null ? new ArrayList<>() : null;
            this.offeredIndex = events && early == null ? new it.unimi.dsi.fastutil.ints.IntArrayList() : null;
            this.sample = plan.total() > SAMPLE_ABOVE;
        }

        static Pass begin(ServerLevel level, TerrainPlan plan, Vec3 origin, EffectSource source, Entity entity,
                          ServerConfig.Terrain rules) {
            long start = System.nanoTime();
            ServerPlayer player = player(level, source, entity);
            Result early = mayEdit(player) ? null : Result.refused(TerrainWorks.Reason.PERMISSION);
            Pass pass = new Pass(level, plan, origin, entity, player, rules, early);
            pass.rulesNanos += System.nanoTime() - start;
            return pass;
        }

        /** Sections done so far, of {@link #sections}. */
        int done() { return next; }

        int sections() { return plan.sections().size(); }

        /** Walks sections until {@code budgetNanos} is spent (at least one); true when every section was walked. */
        boolean step(long budgetNanos) {
            long start = System.nanoTime();
            List<TerrainPlan.Section> sections = plan.sections();
            while (next < sections.size()) {
                section(sections.get(next++));
                if (System.nanoTime() - start >= budgetNanos) break;
            }
            rulesNanos += System.nanoTime() - start;
            return next >= sections.size();
        }

        private void section(TerrainPlan.Section s) {
            LevelChunkSection section = events ? sectionNow(level, s) : null;
            // 0.22.x: a section wholly inside the world border and clear of the spawn square passes the rules as a
            // block; without explosion events every entry is allowed at once, and with them an all-air section that
            // builds nothing offers nothing (the per-block loop would skip each of its entries as air).
            int bx = s.x() << 4, bz = s.z() << 4;
            if (!spawnPerPosition && !spawnSquare.coversAny(bx, bz, bx + 15, bz + 15)
                && border.isWithinBounds(bx, bz) && border.isWithinBounds(bx + 15, bz + 15)) {
                if (!events) {
                    allowed.set(global, global + s.size());
                    global += s.size();
                    return;
                }
                if (section != null && section.hasOnlyAir() && !buildsAny(s)) {
                    global += s.size();
                    return;
                }
                if (sample && s.carvedWhole()) {
                    int k = sampledStart.size();
                    sampledStart.add(global);
                    int bx0 = s.x() << 4, by0 = s.y() << 4, bz0 = s.z() << 4;
                    for (int p = 0; p < PROBES; p++) {
                        int px = p == 8 ? 8 : (p & 1) * 15, py = p == 8 ? 8 : ((p >> 1) & 1) * 15, pz = p == 8 ? 8 : ((p >> 2) & 1) * 15;
                        offeredIndex.add(-1 - k);
                        offered.add(new BlockPos(bx0 + px, by0 + py, bz0 + pz));
                    }
                    global += s.size();
                    return;
                }
            }
            for (int i = 0; i < s.size(); i++, global++) {
                int x = s.blockX(i), z = s.blockZ(i);
                pos.set(x, s.blockY(i), z);
                if (!border.isWithinBounds(pos)
                    || (spawnPerPosition ? underSpawnProtection(level, pos, player) : spawnSquare.covers(x, z))) {
                    byRules++;
                    continue;
                }
                if (!events) {
                    allowed.set(global);
                    continue;
                }
                byte action = s.action()[i];
                boolean writes = action == TerrainPlan.FILL || action == TerrainPlan.STRUCTURE;
                if (!writes && section != null) {
                    int index = s.index()[i] & 0xFFFF;
                    BlockState state = section.getBlockState(index & 15, (index >> 8) & 15, (index >> 4) & 15);
                    if (state.isAir()) continue;   // nothing to change now; skipped later if something is built there
                }
                offeredIndex.add(global);
                offered.add(pos.immutable());
            }
        }

        /** Once every section was walked: the explosion events over all offered positions, then the outcome. */
        Result finish() {
            if (early != null) return early;
            if (next < plan.sections().size()) step(Long.MAX_VALUE);
            if (events) {
                long listenersStart = System.nanoTime();
                Explosion explosion = new Explosion(level, entity, origin.x, origin.y, origin.z, radius(plan, origin), false,
                    Explosion.BlockInteraction.DESTROY, offered);
                if (NeoForge.EVENT_BUS.post(new ExplosionEvent.Start(level, explosion)).isCanceled())
                    return Result.refused(TerrainWorks.Reason.EXPLOSION, rulesNanos, System.nanoTime() - listenersStart, 0);
                NeoForge.EVENT_BUS.post(new ExplosionEvent.Detonate(level, explosion, new ArrayList<>()));
                long matchStart = System.nanoTime();
                long listenersNanos = matchStart - listenersStart;
                sampledKept = new int[sampledStart.size()];
                int byListeners = GuardRules.keptByListeners(offered, explosion.getToBlow(), p -> p.asLong(), i -> {
                    int g = offeredIndex.getInt(i);
                    if (g >= 0) allowed.set(g);
                    else sampledKept[-1 - g]++;
                });
                for (int k = 0; k < sampledKept.length; k++)
                    if (sampledKept[k] == PROBES) allowed.set(sampledStart.getInt(k), sampledStart.getInt(k) + 4096);
                long matchNanos = System.nanoTime() - matchStart;
                if (!offered.isEmpty() && byListeners == offered.size())
                    return Result.refused(TerrainWorks.Reason.PROTECTED, rulesNanos, listenersNanos, matchNanos);
                return new Result(null, allowed, byRules, byListeners, offered.size(), rulesNanos, listenersNanos, matchNanos);
            }
            if (byRules == 0) return new Result(null, null, 0, 0, 0, rulesNanos, 0, 0);
            if (byRules == plan.total()) return Result.refused(TerrainWorks.Reason.PROTECTED, rulesNanos, 0, 0);
            return new Result(null, allowed, byRules, 0, 0, rulesNanos, 0, 0);
        }
    }

    /** Whether a plan section places blocks (fill or structure), which the guard offers even where the world is air. */
    private static boolean buildsAny(TerrainPlan.Section s) {
        byte[] actions = s.action();
        for (int i = 0; i < s.size(); i++)
            if (actions[i] == TerrainPlan.FILL || actions[i] == TerrainPlan.STRUCTURE) return true;
        return false;
    }

    /** Section of a plan section if its chunk is loaded and FULL, else null (never loads chunks). */
    private static LevelChunkSection sectionNow(ServerLevel level, TerrainPlan.Section s) {
        LevelChunk chunk = TerrainWriter.fullChunk(level, s.x(), s.z());
        if (chunk == null) return null;
        int index = level.getSectionIndexFromSectionY(s.y());
        return index < 0 || index >= level.getSectionsCount() ? null : chunk.getSection(index);
    }

    /** Radius of the synthetic explosion: distance from the origin to the farthest corner of the planned area. */
    private static float radius(TerrainPlan plan, Vec3 origin) {
        double dx = Math.max(Math.abs(plan.minX() - origin.x), Math.abs(plan.maxX() + 1 - origin.x));
        double dy = Math.max(Math.abs(plan.minY() - origin.y), Math.abs(plan.maxY() + 1 - origin.y));
        double dz = Math.max(Math.abs(plan.minZ() - origin.z), Math.abs(plan.maxZ() + 1 - origin.z));
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
