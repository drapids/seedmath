package dev.intrapersonal.seedmath;

import dev.intrapersonal.seedmath.mixin.BiomeManagerAccessor;
import dev.intrapersonal.seedmath.mixin.DebugScreenEntriesInvoker;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SeedMath implements ClientModInitializer {
    public static final String MOD_ID = "seedmath";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    public static final Identifier DEBUG_ENTRY = Identifier.fromNamespaceAndPath(MOD_ID, "seed");

    private static SeedBook book;
    private static boolean broken;
    private static Long hashed;
    private static CrackSession session;
    private static final StructureWatcher watcher = new StructureWatcher();

    @Override
    public void onInitializeClient() {
        book = SeedBook.load();
        DebugScreenEntriesInvoker.register(DEBUG_ENTRY, new SeedDebugEntry());
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "overlay"), new SeedOverlay());
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> mc.execute(() -> safely(() -> join(mc))));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
            leave();
            hashed = null;
        });
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> safely(() -> onChunk(level, chunk)));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> safely(() -> onTick(mc)));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
            dispatcher.register(ClientCommands.literal("seed").executes(SeedMath::showSeed));
            dispatcher.register(ClientCommands.literal("goaway").executes(SeedMath::toggleOverlay));
            dispatcher.register(ClientCommands.literal("seedmath")
                .executes(SeedMath::showSeed)
                .then(ClientCommands.literal("corner").executes(SeedMath::moveOverlay)));
        });
    }

    private static int toggleOverlay(CommandContext<FabricClientCommandSource> context) {
        FabricClientCommandSource source = context.getSource();
        Long world = hashed;
        if (world == null) {
            source.sendError(Component.literal("[seedmath] join a world first"));
            return 0;
        }
        boolean hidden = book.toggleHidden(world);
        source.sendFeedback(prefix().append(Component.literal(hidden
            ? "overlay hidden for this world, /goaway again to bring it back"
            : "overlay is back").withStyle(ChatFormatting.GRAY)));
        return 1;
    }

    private static int moveOverlay(CommandContext<FabricClientCommandSource> context) {
        SeedBook.Corner corner = book.moveCorner();
        context.getSource().sendFeedback(prefix().append(Component.literal("overlay moved to the " + corner.label
            + ", run it again to keep moving it").withStyle(ChatFormatting.GRAY)));
        return 1;
    }

    private static MutableComponent prefix() {
        return Component.literal("[seedmath] ").withStyle(ChatFormatting.GOLD);
    }

    public static boolean broken() {
        return broken;
    }

    public static boolean overlayVisible() {
        Long world = hashed;
        return world != null && !book.isHidden(world);
    }

    public static SeedBook.Corner corner() {
        return book.corner();
    }

    private static int showSeed(CommandContext<FabricClientCommandSource> context) {
        FabricClientCommandSource source = context.getSource();
        CrackSession current = session;
        if (broken) {
            source.sendError(Component.literal("[seedmath] turned itself off after an error, check latest.log"));
            return 0;
        }
        if (current == null) {
            source.sendError(Component.literal("[seedmath] not running right now"));
            return 0;
        }
        if (current.seed().isPresent()) {
            source.sendFeedback(seedMessage(current.seed().getAsLong()));
            return 1;
        }
        source.sendFeedback(prefix().append(Component.literal("still working on it").withStyle(ChatFormatting.GRAY)));
        for (String line : current.status()) {
            source.sendFeedback(Component.literal(line).withStyle(ChatFormatting.GRAY));
        }
        source.sendFeedback(Component.literal("looks for villages, shipwrecks, ruined portals, pillager outposts, "
            + "desert and jungle temples, swamp huts and buried treasure").withStyle(ChatFormatting.DARK_GRAY));
        return 1;
    }

    private static void safely(Runnable task) {
        if (broken) {
            return;
        }
        try {
            task.run();
        } catch (RuntimeException e) {
            broken = true;
            LOGGER.error("SeedMath hit an error and turned itself off for this session", e);
            leave();
        }
    }

    public static CrackSession session() {
        return session;
    }

    private static void join(Minecraft mc) {
        leave();
        if (mc.level == null) {
            return;
        }
        CrackSession.runInBackground(TemplateMatcher::preload);
        long world = ((BiomeManagerAccessor) mc.level.getBiomeManager()).seedmath$hashedSeed();
        hashed = world;
        session = new CrackSession(world, seed -> mc.execute(() -> announce(mc, world, seed)));

        if (mc.getSingleplayerServer() != null) {
            long seed = mc.getSingleplayerServer().overworld().getSeed();
            session.markFound(seed);
            if (book.find(world).isEmpty()) {
                announce(mc, world, seed);
            }
            return;
        }
        book.find(world).ifPresent(session::markFound);
    }

    private static void leave() {
        watcher.clear();
        if (session != null) {
            session.stop();
            session = null;
        }
    }

    private static void onChunk(ClientLevel level, LevelChunk chunk) {
        CrackSession current = session;
        if (current == null || current.seed().isPresent() || level.dimension() != Level.OVERWORLD) {
            return;
        }
        watcher.queue(chunk.getPos());
    }

    private static void onTick(Minecraft mc) {
        CrackSession current = session;
        if (current == null || mc.level == null || current.seed().isPresent() || mc.level.dimension() != Level.OVERWORLD) {
            watcher.clear();
            return;
        }
        if (mc.player != null && mc.level.getGameTime() % 20 == 0) {
            watcher.sweep(mc.level, mc.player.chunkPosition(), mc.options.getEffectiveRenderDistance());
        }
        var clues = watcher.tick(mc.level);
        current.chunksChecked(watcher.scanned());
        if (!clues.isEmpty()) {
            current.addClues(clues);
        }
    }

    private static void announce(Minecraft mc, long world, long seed) {
        CrackSession current = session;
        if (current == null || current.hashedSeed() != world) {
            return;
        }
        current.markFound(seed);
        book.put(world, seed, serverName(mc));

        mc.gui.hud.getChat().addClientSystemMessage(seedMessage(seed));
    }

    private static Component seedMessage(long seed) {
        String text = Long.toString(seed);
        Style copy = Style.EMPTY
            .withColor(ChatFormatting.GREEN)
            .withUnderlined(true)
            .withClickEvent(new ClickEvent.CopyToClipboard(text))
            .withHoverEvent(new HoverEvent.ShowText(Component.literal("click to copy")));
        return prefix()
            .append(Component.literal("seed: ").withStyle(ChatFormatting.GRAY))
            .append(Component.literal(text).withStyle(copy))
            .append(Component.literal(" (/seed or f3)").withStyle(ChatFormatting.DARK_GRAY));
    }

    private static String serverName(Minecraft mc) {
        if (mc.getSingleplayerServer() != null) {
            return "singleplayer: " + mc.getSingleplayerServer().getWorldData().getLevelName();
        }
        ServerData server = mc.getCurrentServer();
        if (server == null) {
            return "unknown";
        }
        return server.isRealm() ? "realm: " + server.name : server.ip;
    }
}
