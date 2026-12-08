package dev.intrapersonal.seedmath;

import dev.intrapersonal.seedmath.SeedBook.Corner;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;

public final class SeedOverlay implements HudElement {
    private static final int GREEN = 0x6BD46B;
    private static final int WHITE = 0xFFFFFF;
    private static final int GRAY = 0xA8A8A8;
    private static final int GOLD = 0xE8C35A;
    private static final int BACKGROUND = 0x90000000;
    private static final int BAR_BACK = 0xFF2A2A2A;
    private static final int PAD = 4;
    private static final int LINE = 10;
    private static final int BAR = 3;

    private boolean failed;

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        if (failed) {
            return;
        }
        try {
            draw(graphics);
        } catch (RuntimeException e) {
            failed = true;
            SeedMath.LOGGER.error("overlay broke, turning it off", e);
        }
    }

    private void draw(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.getDebugOverlay().showDebugScreen() || !SeedMath.overlayVisible()) {
            return;
        }

        List<Component> lines = new ArrayList<>();
        double progress = -1;
        CrackSession session = SeedMath.session();
        if (SeedMath.broken()) {
            lines.add(title("turned off after an error"));
            lines.add(line("check latest.log, /goaway hides this", GRAY));
        } else if (session == null) {
            return;
        } else {
            String found = session.found();
            switch (session.phase()) {
                case FOUND -> {
                    lines.add(title("seed found"));
                    lines.add(line("/seed to copy it, /goaway to hide this", GRAY));
                }
                case CRACKING -> {
                    progress = overall(session);
                    lines.add(title(String.format("cracking %.0f%%", progress * 100)));
                    lines.add(line("got enough, just keep playing", GRAY));
                }
                case NEED_FASTER -> {
                    lines.add(title("almost there"));
                    lines.add(line("found " + found, GRAY));
                    lines.add(line("a shipwreck or temple would finish it", GOLD));
                }
                case NEED_ANOTHER -> {
                    lines.add(title("needs one more structure"));
                    lines.add(line("found " + found, GRAY));
                    lines.add(line(hint(mc), GOLD));
                }
                case SEARCHING -> {
                    progress = session.bits() / CrackSession.neededBits();
                    lines.add(title(String.format("finding seed %.0f%%", progress * 100)));
                    lines.add(line(found.isEmpty()
                        ? "nothing yet, " + session.chunksChecked() + " chunks checked"
                        : "found " + found, GRAY));
                    lines.add(line(hint(mc), GOLD));
                }
            }
        }

        Font font = mc.font;
        int width = 0;
        for (Component line : lines) {
            width = Math.max(width, font.width(line));
        }
        int height = lines.size() * LINE - 1 + (progress >= 0 ? BAR + 2 : 0);
        int boxWidth = width + PAD * 2 + 1;
        int boxHeight = height + PAD * 2;

        int guiScale = mc.getWindow().getGuiScale();
        float scale = Math.max(1, Math.round(guiScale * 0.75f)) / (float) guiScale;
        int screenWidth = (int) (graphics.guiWidth() / scale);
        int screenHeight = (int) (graphics.guiHeight() / scale);
        Corner corner = SeedMath.corner();
        int x = corner.left() ? 2 : screenWidth - boxWidth - 2;
        int y = corner.top() ? 2 : screenHeight - boxHeight - 2;

        graphics.pose().pushMatrix();
        graphics.pose().scale(scale, scale);
        graphics.fill(x, y, x + boxWidth, y + boxHeight, BACKGROUND);
        graphics.fill(x, y, x + 1, y + boxHeight, 0xFF000000 | GREEN);

        int textX = x + PAD + 1;
        int textY = y + PAD;
        for (int i = 0; i < lines.size(); i++) {
            graphics.text(font, lines.get(i), textX, textY, 0xFF000000 | WHITE, true);
            textY += LINE;
            if (i == 0 && progress >= 0) {
                int filled = (int) Math.round(width * Math.min(1, progress));
                graphics.fill(textX, textY, textX + width, textY + BAR, BAR_BACK);
                graphics.fill(textX, textY, textX + filled, textY + BAR, 0xFF000000 | GREEN);
                textY += BAR + 2;
            }
        }
        graphics.pose().popMatrix();
    }

    private static Component title(String text) {
        return Component.literal("seedmath ").withColor(GREEN).append(Component.literal(text).withColor(WHITE));
    }

    private static Component line(String text, int color) {
        return Component.literal(text).withColor(color);
    }

    private static double overall(CrackSession session) {
        double progress = session.crackProgress();
        return switch (session.crackStage()) {
            case "searching" -> progress * 0.5;
            case "checking hash" -> 0.5 + progress * 0.5;
            default -> 0;
        };
    }

    private static String hint(Minecraft mc) {
        if (mc.level.dimension() != Level.OVERWORLD) {
            return "head back to the overworld to keep looking";
        }
        String biome = mc.level.getBiome(mc.player.blockPosition()).unwrapKey()
            .map(key -> key.identifier().getPath())
            .orElse("");
        if (biome.contains("ocean") || biome.contains("beach")) {
            return "shipwrecks are common out here";
        }
        if (biome.contains("desert")) {
            return "look for desert temples and villages";
        }
        if (biome.contains("jungle")) {
            return "look for jungle temples";
        }
        if (biome.contains("swamp")) {
            return "look for swamp huts";
        }
        if (biome.contains("plains") || biome.contains("savanna") || biome.contains("taiga") || biome.contains("meadow")) {
            return "look for villages and pillager outposts";
        }
        return "explore, villages, shipwrecks and portals all count";
    }
}
