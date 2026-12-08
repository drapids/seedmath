package dev.intrapersonal.seedmath;

import dev.intrapersonal.seedmath.crack.Clue;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class StructureWatcher {
    private static final long BUDGET_NANOS = 2_000_000;
    private static final Set<Block> ANCHORS = TemplateMatcher.anchors();
    private static final Predicate<BlockState> IS_ANCHOR = state -> ANCHORS.contains(state.getBlock());

    private final Set<Long> pending = new LinkedHashSet<>();
    private final Set<Long> done = new HashSet<>();
    private int scanned;

    public void queue(ChunkPos pos) {
        long packed = pos.pack();
        if (!done.contains(packed)) {
            pending.add(packed);
        }
    }

    public void sweep(ClientLevel level, ChunkPos center, int radius) {
        for (int x = center.x() - radius; x <= center.x() + radius; x++) {
            for (int z = center.z() - radius; z <= center.z() + radius; z++) {
                long packed = ChunkPos.pack(x, z);
                if (!done.contains(packed) && level.getChunkSource().hasChunk(x, z)) {
                    pending.add(packed);
                }
            }
        }
    }

    public void clear() {
        pending.clear();
        done.clear();
        scanned = 0;
    }

    public int scanned() {
        return scanned;
    }

    public List<Clue> tick(ClientLevel level) {
        List<Clue> found = new ArrayList<>();
        long deadline = System.nanoTime() + BUDGET_NANOS;
        Iterator<Long> it = pending.iterator();
        while (it.hasNext() && System.nanoTime() < deadline) {
            long packed = it.next();
            int x = ChunkPos.getX(packed);
            int z = ChunkPos.getZ(packed);
            if (!level.getChunkSource().hasChunk(x, z)) {
                it.remove();
                continue;
            }
            if (!neighboursLoaded(level, x, z)) {
                continue;
            }
            it.remove();
            done.add(packed);
            scanned++;
            LevelChunk chunk = level.getChunk(x, z);
            found.addAll(ClueScanner.scan(chunk));
            found.addAll(scan(level, chunk));
        }
        return found;
    }

    private static boolean neighboursLoaded(ClientLevel level, int x, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!level.getChunkSource().hasChunk(x + dx, z + dz)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static List<Clue> scan(ClientLevel level, LevelChunk chunk) {
        TemplateMatcher.World world = pos -> level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
            ? level.getBlockState(pos)
            : null;
        List<Clue> found = new ArrayList<>();
        ChunkPos pos = chunk.getPos();
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section.hasOnlyAir() || !section.maybeHas(IS_ANCHOR)) {
                continue;
            }
            int baseY = chunk.getSectionYFromSectionIndex(i) << 4;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (IS_ANCHOR.test(state)) {
                            BlockPos at = new BlockPos(pos.getMinBlockX() + x, baseY + y, pos.getMinBlockZ() + z);
                            found.addAll(TemplateMatcher.match(at, state.getBlock(), world));
                        }
                    }
                }
            }
        }
        return found;
    }
}
