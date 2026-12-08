package dev.intrapersonal.seedmath;

import dev.intrapersonal.seedmath.crack.Clue;
import dev.intrapersonal.seedmath.crack.SpreadClue;
import dev.intrapersonal.seedmath.crack.TreasureClue;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class ClueScanner {
    private static final Block BLUE = Blocks.DYED_TERRACOTTA.blue();
    private static final Block ORANGE = Blocks.DYED_TERRACOTTA.orange();
    private static final Predicate<BlockState> INTERESTING = state -> state.is(BLUE)
        || state.is(Blocks.CHEST)
        || state.is(Blocks.CAULDRON)
        || state.is(Blocks.STICKY_PISTON);

    private final LevelChunk chunk;
    private final ChunkPos pos;

    private ClueScanner(LevelChunk chunk) {
        this.chunk = chunk;
        this.pos = chunk.getPos();
    }

    public static List<Clue> scan(LevelChunk chunk) {
        return new ClueScanner(chunk).run();
    }

    private List<Clue> run() {
        List<Clue> found = new ArrayList<>();
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section.hasOnlyAir() || !section.maybeHas(INTERESTING)) {
                continue;
            }
            int baseY = chunk.getSectionYFromSectionIndex(i) << 4;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (INTERESTING.test(state)) {
                            check(state, x, baseY + y, z, found);
                        }
                    }
                }
            }
        }
        return found;
    }

    private void check(BlockState state, int x, int y, int z, List<Clue> found) {
        if (state.is(BLUE) && isPyramidCenter(x, y, z)) {
            found.add(SpreadClue.desertPyramid(pos.x(), pos.z()));
        } else if (state.is(Blocks.CHEST) && isTreasure(x, y, z)) {
            found.add(new TreasureClue(pos.x(), pos.z()));
        } else if (state.is(Blocks.CAULDRON) && isSwampHut(x, y, z)) {
            found.add(SpreadClue.swampHut(pos.x(), pos.z()));
        } else if (state.is(Blocks.STICKY_PISTON) && isJungleTemple(x, y, z)) {
            found.add(SpreadClue.jungleTemple(pos.x(), pos.z()));
        }
    }

    private boolean isPyramidCenter(int x, int y, int z) {
        return x == 10 && z == 10
            && at(8, y, 10).is(ORANGE)
            && at(12, y, 10).is(ORANGE)
            && at(10, y, 8).is(ORANGE)
            && at(10, y, 12).is(ORANGE);
    }

    private boolean isTreasure(int x, int y, int z) {
        if (x != 9 || z != 9) {
            return false;
        }
        BlockState below = at(x, y - 1, z);
        boolean restsOnRock = below.is(Blocks.SANDSTONE) || below.is(Blocks.STONE) || below.is(Blocks.ANDESITE)
            || below.is(Blocks.GRANITE) || below.is(Blocks.DIORITE);
        return restsOnRock
            && isSolid(at(x, y + 1, z))
            && isSolid(at(x + 1, y, z))
            && isSolid(at(x - 1, y, z))
            && isSolid(at(x, y, z + 1))
            && isSolid(at(x, y, z - 1));
    }

    private boolean isSwampHut(int x, int y, int z) {
        if (x > 8 || z > 8) {
            return false;
        }
        boolean table = at(x + 1, y, z).is(Blocks.CRAFTING_TABLE) || at(x - 1, y, z).is(Blocks.CRAFTING_TABLE)
            || at(x, y, z + 1).is(Blocks.CRAFTING_TABLE) || at(x, y, z - 1).is(Blocks.CRAFTING_TABLE);
        return table && near(x, y, z, 4, Blocks.POTTED_RED_MUSHROOM);
    }

    private boolean isJungleTemple(int x, int y, int z) {
        if (x > 14 || z > 14) {
            return false;
        }
        boolean pair = at(x + 1, y, z).is(Blocks.STICKY_PISTON) || at(x - 1, y, z).is(Blocks.STICKY_PISTON)
            || at(x, y + 1, z).is(Blocks.STICKY_PISTON) || at(x, y - 1, z).is(Blocks.STICKY_PISTON)
            || at(x, y, z + 1).is(Blocks.STICKY_PISTON) || at(x, y, z - 1).is(Blocks.STICKY_PISTON);
        return pair && near(x, y, z, 3, Blocks.LEVER);
    }

    private boolean near(int x, int y, int z, int radius, Block block) {
        for (int dy = -radius; dy <= radius; dy++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dx = -radius; dx <= radius; dx++) {
                    if (at(x + dx, y + dy, z + dz).is(block)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isSolid(BlockState state) {
        return !state.isAir() && !state.liquid();
    }

    private BlockState at(int x, int y, int z) {
        if (x < 0 || x > 15 || z < 0 || z > 15 || y < chunk.getMinY() || y > chunk.getMaxY()) {
            return Blocks.AIR.defaultBlockState();
        }
        return chunk.getBlockState(new BlockPos(pos.getMinBlockX() + x, y, pos.getMinBlockZ() + z));
    }
}
