package dev.intrapersonal.seedmath;

import dev.intrapersonal.seedmath.crack.Clue;
import dev.intrapersonal.seedmath.crack.SpreadClue;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

public final class TemplateMatcher {

    public interface World {
        BlockState get(BlockPos pos);
    }

    public enum Kind {
        SHIPWRECK(Set.of(Blocks.CHEST), 0.85, 30, SpreadClue::shipwreck, List.of(BlockPos.ZERO)),
        RUINED_PORTAL(Set.of(Blocks.OBSIDIAN, Blocks.CRYING_OBSIDIAN), 0.7, 7, SpreadClue::ruinedPortal, List.of(BlockPos.ZERO)),
        VILLAGE(Set.of(Blocks.BELL), 0.6, 15, SpreadClue::village, List.of(BlockPos.ZERO)),
        OUTPOST(Set.of(Blocks.CHEST, Blocks.WALL_BANNER.white()), 0.8, 30, SpreadClue::outpost,
            List.of(BlockPos.ZERO, new BlockPos(1, 0, 0)));

        final Set<Block> anchors;
        final double threshold;
        final int minChecked;
        final BiFunction<Integer, Integer, SpreadClue> clue;
        final List<BlockPos> hooks;

        Kind(Set<Block> anchors, double threshold, int minChecked, BiFunction<Integer, Integer, SpreadClue> clue, List<BlockPos> hooks) {
            this.anchors = anchors;
            this.threshold = threshold;
            this.minChecked = minChecked;
            this.clue = clue;
            this.hooks = hooks;
        }
    }

    private record Entry(BlockPos pos, Set<Block> allowed) {
    }

    private record Shape(String name, Kind kind, BlockPos pivot, List<Entry> strict, List<Entry> loose, List<Entry> anchors) {
    }

    private record Score(int checked, int matched) {
        double ratio() {
            return checked == 0 ? 0 : (double) matched / checked;
        }
    }

    private static final String[] SHIPWRECKS = {
        "with_mast", "with_mast_degraded",
        "upsidedown_full", "upsidedown_fronthalf", "upsidedown_backhalf",
        "upsidedown_full_degraded", "upsidedown_fronthalf_degraded", "upsidedown_backhalf_degraded",
        "sideways_full", "sideways_fronthalf", "sideways_backhalf",
        "sideways_full_degraded", "sideways_fronthalf_degraded", "sideways_backhalf_degraded",
        "rightsideup_full", "rightsideup_fronthalf", "rightsideup_backhalf",
        "rightsideup_full_degraded", "rightsideup_fronthalf_degraded", "rightsideup_backhalf_degraded"
    };

    private static final String[] PORTALS = {
        "portal_1", "portal_2", "portal_3", "portal_4", "portal_5", "portal_6", "portal_7", "portal_8", "portal_9",
        "portal_10", "giant_portal_1", "giant_portal_2", "giant_portal_3"
    };

    private static final String[] VILLAGES = {
        "desert/town_centers/desert_meeting_point_1", "desert/town_centers/desert_meeting_point_2",
        "desert/town_centers/desert_meeting_point_3", "desert/zombie/town_centers/desert_meeting_point_1",
        "desert/zombie/town_centers/desert_meeting_point_2", "desert/zombie/town_centers/desert_meeting_point_3",
        "plains/town_centers/plains_fountain_01", "plains/town_centers/plains_meeting_point_1",
        "plains/town_centers/plains_meeting_point_2", "plains/town_centers/plains_meeting_point_3",
        "plains/zombie/town_centers/plains_fountain_01", "plains/zombie/town_centers/plains_meeting_point_1",
        "plains/zombie/town_centers/plains_meeting_point_2", "plains/zombie/town_centers/plains_meeting_point_3",
        "savanna/town_centers/savanna_meeting_point_1", "savanna/town_centers/savanna_meeting_point_2",
        "savanna/town_centers/savanna_meeting_point_3", "savanna/town_centers/savanna_meeting_point_4",
        "savanna/zombie/town_centers/savanna_meeting_point_1", "savanna/zombie/town_centers/savanna_meeting_point_2",
        "savanna/zombie/town_centers/savanna_meeting_point_3", "savanna/zombie/town_centers/savanna_meeting_point_4",
        "snowy/town_centers/snowy_meeting_point_1", "snowy/town_centers/snowy_meeting_point_2",
        "snowy/town_centers/snowy_meeting_point_3", "snowy/zombie/town_centers/snowy_meeting_point_1",
        "snowy/zombie/town_centers/snowy_meeting_point_2", "snowy/zombie/town_centers/snowy_meeting_point_3",
        "taiga/town_centers/taiga_meeting_point_1", "taiga/town_centers/taiga_meeting_point_2",
        "taiga/zombie/town_centers/taiga_meeting_point_1"
    };

    private static final Set<Block> PORTAL_FRAME = Set.of(Blocks.OBSIDIAN, Blocks.CRYING_OBSIDIAN);
    private static final Set<Block> SKIPPED = Set.of(
        Blocks.AIR, Blocks.CAVE_AIR, Blocks.STRUCTURE_VOID, Blocks.STRUCTURE_BLOCK, Blocks.JIGSAW
    );

    private static final Set<Long> reported = new HashSet<>();
    private static List<Shape> shapes;

    private TemplateMatcher() {
    }

    public static void preload() {
        shapes();
    }

    public static Set<Block> anchors() {
        Set<Block> all = new HashSet<>();
        for (Kind kind : Kind.values()) {
            all.addAll(kind.anchors);
        }
        return Set.copyOf(all);
    }

    private static synchronized List<Shape> shapes() {
        if (shapes == null) {
            List<Shape> loaded = new ArrayList<>();
            for (String name : SHIPWRECKS) {
                load("shipwreck/" + name, Kind.SHIPWRECK, loaded);
            }
            for (String name : PORTALS) {
                load("ruined_portal/" + name, Kind.RUINED_PORTAL, loaded);
            }
            for (String name : VILLAGES) {
                load("village/" + name, Kind.VILLAGE, loaded);
            }
            load("pillager_outpost/watchtower", Kind.OUTPOST, loaded);
            shapes = loaded;
            SeedMath.LOGGER.info("loaded {} structure templates", loaded.size());
        }
        return shapes;
    }

    public static List<Clue> match(BlockPos anchorPos, Block anchorBlock, World world) {
        Set<Clue> found = new LinkedHashSet<>();
        Shape closest = null;
        BlockPos closestCorner = null;
        double closestRatio = 0;
        for (Shape shape : shapes()) {
            Kind kind = shape.kind();
            if (!kind.anchors.contains(anchorBlock)) {
                continue;
            }
            Mirror[] mirrors = kind == Kind.RUINED_PORTAL ? new Mirror[]{Mirror.NONE, Mirror.FRONT_BACK} : new Mirror[]{Mirror.NONE};
            for (Mirror mirror : mirrors) {
                for (Rotation rotation : Rotation.values()) {
                    for (Entry anchor : shape.anchors()) {
                        if (!anchor.allowed().contains(anchorBlock)) {
                            continue;
                        }
                        BlockPos origin = anchorPos.subtract(place(anchor.pos(), mirror, rotation, shape.pivot()));
                        for (BlockPos hook : kind.hooks) {
                            BlockPos corner = origin.subtract(place(hook, Mirror.NONE, rotation, BlockPos.ZERO));
                            if ((corner.getX() & 15) != 0 || (corner.getZ() & 15) != 0) {
                                continue;
                            }
                            Score score = strictScore(shape, origin, mirror, rotation, world);
                            if (fits(shape, score, origin, mirror, rotation, world)) {
                                found.add(kind.clue.apply(corner.getX() >> 4, corner.getZ() >> 4));
                            } else if (kind != Kind.RUINED_PORTAL && score.checked() >= kind.minChecked && score.ratio() > closestRatio) {
                                closest = shape;
                                closestCorner = corner;
                                closestRatio = score.ratio();
                            }
                        }
                    }
                }
            }
        }
        if (found.isEmpty() && closest != null && closestRatio >= 0.5
            && reported.add(BlockPos.asLong(closestCorner.getX(), 0, closestCorner.getZ()))) {
            SeedMath.LOGGER.info("almost matched {} at chunk {}, {} ({}% of blocks)", closest.name(),
                closestCorner.getX() >> 4, closestCorner.getZ() >> 4, Math.round(closestRatio * 100));
        }
        return new ArrayList<>(found);
    }

    private static Score strictScore(Shape shape, BlockPos origin, Mirror mirror, Rotation rotation, World world) {
        int checked = 0;
        int matched = 0;
        for (Entry entry : shape.strict()) {
            BlockState state = world.get(origin.offset(place(entry.pos(), mirror, rotation, shape.pivot())));
            if (state == null) {
                continue;
            }
            checked++;
            if (entry.allowed().contains(state.getBlock())) {
                matched++;
            }
        }
        return new Score(checked, matched);
    }

    private static boolean fits(Shape shape, Score score, BlockPos origin, Mirror mirror, Rotation rotation, World world) {
        if (score.checked() < shape.kind().minChecked || score.matched() < score.checked() * shape.kind().threshold) {
            return false;
        }

        int looseChecked = 0;
        int looseMatched = 0;
        for (Entry entry : shape.loose()) {
            BlockState state = world.get(origin.offset(place(entry.pos(), mirror, rotation, shape.pivot())));
            if (state == null) {
                continue;
            }
            looseChecked++;
            if (entry.allowed().contains(state.getBlock())) {
                looseMatched++;
            }
        }
        if (looseMatched < Math.min(5, shape.loose().size()) || looseMatched < looseChecked * 0.7) {
            return false;
        }
        return shape.kind() != Kind.RUINED_PORTAL || noStrayObsidian(shape, origin, mirror, rotation, world);
    }

    private static boolean noStrayObsidian(Shape shape, BlockPos origin, Mirror mirror, Rotation rotation, World world) {
        Set<BlockPos> frame = new HashSet<>();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Entry entry : shape.strict()) {
            BlockPos pos = origin.offset(place(entry.pos(), mirror, rotation, shape.pivot()));
            frame.add(pos);
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxY = Math.max(maxY, pos.getY());
            maxZ = Math.max(maxZ, pos.getZ());
        }
        int stray = 0;
        for (BlockPos pos : BlockPos.betweenClosed(minX - 1, minY - 1, minZ - 1, maxX + 1, maxY + 1, maxZ + 1)) {
            if (frame.contains(pos)) {
                continue;
            }
            BlockState state = world.get(pos);
            if (state != null && PORTAL_FRAME.contains(state.getBlock()) && ++stray > 1) {
                return false;
            }
        }
        return true;
    }

    private static BlockPos place(BlockPos pos, Mirror mirror, Rotation rotation, BlockPos pivot) {
        return StructureTemplate.transform(pos, mirror, rotation, pivot);
    }

    private static void load(String path, Kind kind, List<Shape> out) {
        String resource = "data/minecraft/structure/" + path + ".nbt";
        try (InputStream in = open(resource)) {
            if (in == null) {
                SeedMath.LOGGER.warn("missing template {}", resource);
                return;
            }
            out.add(parse(path, NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap()), kind));
        } catch (IOException | RuntimeException e) {
            SeedMath.LOGGER.warn("couldn't read template {}", resource, e);
        }
    }

    private static InputStream open(String resource) {
        InputStream in = Blocks.class.getResourceAsStream("/" + resource);
        return in != null ? in : TemplateMatcher.class.getClassLoader().getResourceAsStream(resource);
    }

    private static Shape parse(String name, CompoundTag tag, Kind kind) {
        List<List<Block>> palettes = new ArrayList<>();
        if (tag.contains("palettes")) {
            ListTag all = tag.getListOrEmpty("palettes");
            for (int i = 0; i < all.size(); i++) {
                palettes.add(readPalette(all.getListOrEmpty(i)));
            }
        } else {
            palettes.add(readPalette(tag.getListOrEmpty("palette")));
        }

        ListTag size = tag.getListOrEmpty("size");
        BlockPos pivot = switch (kind) {
            case SHIPWRECK -> new BlockPos(4, 0, 15);
            case RUINED_PORTAL -> new BlockPos(size.getIntOr(0, 0) / 2, 0, size.getIntOr(2, 0) / 2);
            case VILLAGE, OUTPOST -> BlockPos.ZERO;
        };

        List<Entry> strict = new ArrayList<>();
        List<Entry> loose = new ArrayList<>();
        List<Entry> anchors = new ArrayList<>();
        ListTag blocks = tag.getListOrEmpty("blocks");
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag block = blocks.getCompoundOrEmpty(i);
            ListTag p = block.getListOrEmpty("pos");
            BlockPos pos = new BlockPos(p.getIntOr(0, 0), p.getIntOr(1, 0), p.getIntOr(2, 0));
            int state = block.getIntOr("state", 0);

            Set<Block> allowed = new HashSet<>();
            for (List<Block> palette : palettes) {
                if (state < palette.size()) {
                    allowed.add(palette.get(state));
                }
            }
            allowed.removeAll(SKIPPED);
            if (allowed.isEmpty()) {
                continue;
            }

            if (kind == Kind.RUINED_PORTAL) {
                if (allowed.contains(Blocks.OBSIDIAN)) {
                    Entry frame = new Entry(pos, PORTAL_FRAME);
                    strict.add(frame);
                    anchors.add(frame);
                } else if (!allowed.contains(Blocks.LAVA) && !allowed.contains(Blocks.GOLD_BLOCK)) {
                    loose.add(new Entry(pos, aged(allowed)));
                }
                continue;
            }

            if (kind == Kind.VILLAGE || kind == Kind.OUTPOST) {
                widen(allowed);
            }
            Entry entry = new Entry(pos, allowed);
            strict.add(entry);
            if (allowed.stream().anyMatch(kind.anchors::contains)) {
                anchors.add(entry);
            }
        }
        return new Shape(name, kind, pivot, List.copyOf(strict), List.copyOf(loose), List.copyOf(anchors));
    }

    private static Set<Block> aged(Set<Block> allowed) {
        Set<Block> out = new HashSet<>(allowed);
        for (Block block : allowed) {
            if (block == Blocks.STONE_BRICKS || block == Blocks.STONE || block == Blocks.CHISELED_STONE_BRICKS) {
                out.addAll(List.of(Blocks.CRACKED_STONE_BRICKS, Blocks.STONE_BRICK_STAIRS, Blocks.MOSSY_STONE_BRICKS, Blocks.MOSSY_STONE_BRICK_STAIRS));
            } else if (block instanceof StairBlock) {
                out.addAll(List.of(Blocks.MOSSY_STONE_BRICK_STAIRS, Blocks.MOSSY_STONE_BRICK_SLAB, Blocks.STONE_SLAB, Blocks.STONE_BRICK_SLAB));
            } else if (block instanceof SlabBlock) {
                out.add(Blocks.MOSSY_STONE_BRICK_SLAB);
            } else if (block instanceof WallBlock) {
                out.add(Blocks.MOSSY_STONE_BRICK_WALL);
            } else if (block == Blocks.NETHERRACK) {
                out.add(Blocks.MAGMA_BLOCK);
            }
        }
        return out;
    }

    private static void widen(Set<Block> allowed) {
        if (allowed.contains(Blocks.COBBLESTONE)) {
            allowed.add(Blocks.MOSSY_COBBLESTONE);
        }
        if (allowed.contains(Blocks.COBBLESTONE_STAIRS)) {
            allowed.add(Blocks.MOSSY_COBBLESTONE_STAIRS);
        }
        if (allowed.contains(Blocks.COBBLESTONE_SLAB)) {
            allowed.add(Blocks.MOSSY_COBBLESTONE_SLAB);
        }
        if (allowed.contains(Blocks.COBBLESTONE_WALL)) {
            allowed.add(Blocks.MOSSY_COBBLESTONE_WALL);
        }
        if (allowed.contains(Blocks.DIRT_PATH)) {
            allowed.add(Blocks.GRASS_BLOCK);
            allowed.add(Blocks.DIRT);
        }
    }

    private static List<Block> readPalette(ListTag list) {
        List<Block> palette = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompoundOrEmpty(i);
            String name = entry.getStringOr("id", entry.getStringOr("Name", "minecraft:air"));
            Identifier id = Identifier.tryParse(name);
            palette.add(id == null ? Blocks.AIR : BuiltInRegistries.BLOCK.getValue(id));
        }
        return palette;
    }
}
