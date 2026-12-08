package dev.intrapersonal.seedmath;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.intrapersonal.seedmath.crack.SeedHash;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;

public final class SeedBook {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path DIR = FabricLoader.getInstance().getConfigDir();
    private static final Path FILE = DIR.resolve("seedmath.json");
    private static final Path OLD_FILE = DIR.resolve("imuslander.json");

    public enum Corner {
        TOP_LEFT("top left"),
        TOP_RIGHT("top right"),
        BOTTOM_RIGHT("bottom right"),
        BOTTOM_LEFT("bottom left");

        public final String label;

        Corner(String label) {
            this.label = label;
        }

        public Corner next() {
            return values()[(ordinal() + 1) % values().length];
        }

        public boolean left() {
            return this == TOP_LEFT || this == BOTTOM_LEFT;
        }

        public boolean top() {
            return this == TOP_LEFT || this == TOP_RIGHT;
        }
    }

    public record Entry(String seed, String server) {
    }

    private static final class Saved {
        Map<String, Entry> seeds = new LinkedHashMap<>();
        Set<String> hidden = new LinkedHashSet<>();
        Corner corner = Corner.TOP_LEFT;
    }

    private Saved saved = new Saved();

    public static SeedBook load() {
        SeedBook book = new SeedBook();
        try {
            if (Files.isRegularFile(FILE)) {
                Saved read = GSON.fromJson(Files.readString(FILE), Saved.class);
                if (read != null) {
                    book.saved = read;
                }
            } else if (Files.isRegularFile(OLD_FILE)) {
                Map<String, Entry> old = GSON.fromJson(Files.readString(OLD_FILE), new TypeToken<Map<String, Entry>>() {}.getType());
                if (old != null) {
                    book.saved.seeds.putAll(old);
                    book.save();
                }
            }
        } catch (IOException | RuntimeException e) {
            SeedMath.LOGGER.warn("couldn't read {}", FILE, e);
        }
        if (book.saved.seeds == null) {
            book.saved.seeds = new LinkedHashMap<>();
        }
        if (book.saved.hidden == null) {
            book.saved.hidden = new LinkedHashSet<>();
        }
        if (book.saved.corner == null) {
            book.saved.corner = Corner.TOP_LEFT;
        }
        return book;
    }

    public OptionalLong find(long hashedSeed) {
        Entry entry = saved.seeds.get(Long.toString(hashedSeed));
        if (entry == null) {
            return OptionalLong.empty();
        }
        try {
            long seed = Long.parseLong(entry.seed());
            return SeedHash.of(seed) == hashedSeed ? OptionalLong.of(seed) : OptionalLong.empty();
        } catch (NumberFormatException e) {
            return OptionalLong.empty();
        }
    }

    public void put(long hashedSeed, long seed, String server) {
        saved.seeds.put(Long.toString(hashedSeed), new Entry(Long.toString(seed), server));
        save();
    }

    public boolean isHidden(long hashedSeed) {
        return saved.hidden.contains(Long.toString(hashedSeed));
    }

    public boolean toggleHidden(long hashedSeed) {
        String key = Long.toString(hashedSeed);
        boolean hidden = saved.hidden.add(key);
        if (!hidden) {
            saved.hidden.remove(key);
        }
        save();
        return hidden;
    }

    public Corner corner() {
        return saved.corner;
    }

    public Corner moveCorner() {
        saved.corner = saved.corner.next();
        save();
        return saved.corner;
    }

    private void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(saved));
        } catch (IOException e) {
            SeedMath.LOGGER.warn("couldn't save {}", FILE, e);
        }
    }
}
