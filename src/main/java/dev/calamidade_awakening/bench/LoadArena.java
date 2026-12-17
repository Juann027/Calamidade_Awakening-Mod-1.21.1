package dev.calamidade_awakening.bench;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Vanilla server load for {@code /autobenchmark} (0.21.x), rows S2 to S4 of the in-game matrix: 1000 zombies or 500
 * villagers in a closed stone and glass pen (roofed, so no mob burns or escapes), or 512 hoppers in chains moving
 * cobblestone into chests. Built in the air behind the player, only where every block of the box is air, so taking it
 * down is setting the box back to air. Every mob carries the tag {@link #TAG} and is removed without drops; containers
 * are emptied before their blocks go, so nothing drops. Chunks are force-loaded while the load runs and released after,
 * except those that were force-loaded before. Server thread only.
 */
final class LoadArena {
    static final String TAG = "cce_bench";
    private static final int HEIGHT = 5;   // floor, three layers of wall, roof

    private final ServerLevel level;
    private final BenchPlan.Load load;
    private final BlockPos min;
    private final BlockPos max;
    private final List<Long> forced = new ArrayList<>();
    private boolean built;

    private LoadArena(ServerLevel level, BenchPlan.Load load, BlockPos min, BlockPos max) {
        this.level = level;
        this.load = load;
        this.min = min;
        this.max = max;
    }

    /** Inner side of the pen: about four blocks of floor per mob; hoppers use rows of 64. */
    static int side(BenchPlan.Load load) {
        if (load == BenchPlan.Load.HOPPERS) return 64;
        int side = 1;
        while (side * side < load.count * 4) side++;
        return side;
    }

    /** The box centred on {@code center} (its floor at {@code center.y}); not built yet. */
    static LoadArena at(ServerLevel level, BenchPlan.Load load, Vec3 center) {
        int side = side(load);
        int depth = load == BenchPlan.Load.HOPPERS ? (load.count + 63) / 64 * 2 : side;
        int x0 = (int) Math.floor(center.x) - (side + 2) / 2, z0 = (int) Math.floor(center.z) - (depth + 2) / 2;
        int y0 = (int) Math.floor(center.y);
        return new LoadArena(level, load, new BlockPos(x0, y0, z0), new BlockPos(x0 + side + 1, y0 + HEIGHT - 1, z0 + depth + 1));
    }

    /** Builds the load; null when done, else why not (the box is left untouched then). */
    String build() {
        if (load == BenchPlan.Load.ZOMBIES && level.getDifficulty() == Difficulty.PEACEFUL)
            return "load arena " + load.id + " skipped: zombies vanish on Peaceful (set the difficulty to Easy or above)";
        if (min.getY() < level.getMinBuildHeight() + 1 || max.getY() >= level.getMaxBuildHeight() - 1)
            return "load arena " + load.id + " would leave the build height";
        for (int cx = min.getX() >> 4; cx <= max.getX() >> 4; cx++)
            for (int cz = min.getZ() >> 4; cz <= max.getZ() >> 4; cz++) {
                long key = ChunkPos.asLong(cx, cz);
                if (!level.getForcedChunks().contains(key) && level.setChunkForced(cx, cz, true)) forced.add(key);
            }
        for (BlockPos pos : BlockPos.betweenClosed(min, max))
            if (!level.getBlockState(pos).isAir()) {
                release();
                return "load arena " + load.id + " skipped: the box at " + min.toShortString() + " is not empty air";
            }
        built = true;
        if (load == BenchPlan.Load.HOPPERS) hoppers();
        else pen(load == BenchPlan.Load.ZOMBIES ? EntityType.ZOMBIE : EntityType.VILLAGER);
        return null;
    }

    private void set(BlockPos pos, BlockState state) { level.setBlock(pos, state, Block.UPDATE_CLIENTS); }

    private void pen(EntityType<? extends Mob> type) {
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            boolean floor = pos.getY() == min.getY(), roof = pos.getY() == max.getY();
            boolean wall = pos.getX() == min.getX() || pos.getX() == max.getX() || pos.getZ() == min.getZ() || pos.getZ() == max.getZ();
            if (floor || roof) set(pos, Blocks.STONE.defaultBlockState());
            else if (wall) set(pos, Blocks.GLASS.defaultBlockState());
        }
        int side = max.getX() - min.getX() - 1;
        int step = Math.max(1, side * side / load.count), placed = 0;
        for (int i = 0; i < side * side && placed < load.count; i += step) {
            Mob mob = type.create(level);
            if (mob == null) break;
            mob.moveTo(min.getX() + 1.5 + i % side, min.getY() + 1, min.getZ() + 1.5 + i / side, 0, 0);
            mob.addTag(TAG);
            mob.setPersistenceRequired();
            if (level.addFreshEntity(mob)) placed++;
        }
    }

    private void hoppers() {
        int rows = (load.count + 63) / 64, y = min.getY() + 1;
        for (int r = 0; r < rows; r++) {
            int z = min.getZ() + 1 + r * 2, n = Math.min(64, load.count - r * 64);
            for (int i = 0; i <= n; i++) set(new BlockPos(min.getX() + i, min.getY(), z), Blocks.STONE.defaultBlockState());
            for (int i = 0; i < n; i++)
                set(new BlockPos(min.getX() + i, y, z), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.EAST));
            set(new BlockPos(min.getX() + n, y, z), Blocks.CHEST.defaultBlockState());
            if (level.getBlockEntity(new BlockPos(min.getX(), y, z)) instanceof Container first)
                first.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        }
    }

    /** Takes everything down: tagged mobs removed, containers emptied, the box set back to air, chunks released. */
    void clear() {
        for (Entity e : level.getEntities(EntityTypeTest.forClass(Entity.class), e -> e.getTags().contains(TAG)))
            e.discard();
        if (built) {
            for (BlockPos pos : BlockPos.betweenClosed(min, max))
                if (level.getBlockEntity(pos) instanceof Container c) c.clearContent();
            for (BlockPos pos : BlockPos.betweenClosed(min, max))
                if (!level.getBlockState(pos).isAir()) set(pos, Blocks.AIR.defaultBlockState());
            AABB box = new AABB(min.getX(), min.getY(), min.getZ(), max.getX() + 1, max.getY() + 1, max.getZ() + 1);
            for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, box)) item.discard();
            built = false;
        }
        release();
    }

    private void release() {
        for (long key : forced) level.setChunkForced(ChunkPos.getX(key), ChunkPos.getZ(key), false);
        forced.clear();
    }

    BlockPos min() { return min; }
}
