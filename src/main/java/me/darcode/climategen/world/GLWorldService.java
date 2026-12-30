package me.darcode.climategen.world;

import me.darcode.climategen.ClimateGenPlugin;
import me.darcode.climategen.nms.GLNmsWorldFactory;
import me.darcode.climategen.nms.GLWorldGenStatus;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.concurrent.ThreadLocalRandom;

public final class GLWorldService {

    private static final Pattern WORLD_NAME_PATTERN = Pattern.compile("[a-zA-Z0-9_-]{1,48}");
    private static final double BORDER_EPSILON = 0.01;

    private final ClimateGenPlugin plugin;
    private final GLNmsWorldFactory worldFactory;

    public GLWorldService(
            ClimateGenPlugin plugin,
            GLNmsWorldFactory worldFactory
    ) {
        this.plugin = plugin;
        this.worldFactory = worldFactory;
    }

    public World createWorld(String name, long seed) {
        validateNewWorldName(name);

        GLWorldDefinition definition = new GLWorldDefinition(name, seed);
        World world = createOrLoad(definition);
        saveDefinition(definition);
        return world;
    }

    public World createRandomWorld() {
        for (int attempt = 0; attempt < 100; attempt++) {
            long seed = ThreadLocalRandom.current().nextLong();
            String name = Long.toString(seed);
            if (Bukkit.getWorld(name) != null || new File(Bukkit.getWorldContainer(), name).exists()
                    || isClimateGenWorld(name)) continue;
            return createWorld(name, seed);
        }
        throw new IllegalStateException("Не удалось выбрать свободный сид для нового мира");
    }

    public void loadConfiguredWorlds() {
        for (GLWorldDefinition definition : configuredWorlds()) {
            if (Bukkit.getWorld(definition.name()) != null) {
                continue;
            }

            try {
                createOrLoad(definition);
                plugin.getLogger().info("Loaded ClimateGen world " + definition.name());
            } catch (RuntimeException exception) {
                plugin.getLogger().severe(
                        "Failed to load ClimateGen world " + definition.name() + ": " + exception.getMessage()
                );
            }
        }
    }

    public Optional<World> findLoadedWorld(String name) {
        return Optional.ofNullable(Bukkit.getWorld(name));
    }

    public Optional<GLWorldGenStatus> generationStatus(String worldName) {
        return worldFactory.status(worldName);
    }

    public boolean isClimateGenWorld(String name) {
        return plugin.getConfig().isConfigurationSection("worlds." + name);
    }

    public List<String> configuredWorldNames() {
        return configuredWorlds().stream()
                .map(GLWorldDefinition::name)
                .toList();
    }

    private World createOrLoad(GLWorldDefinition definition) {
        World world = worldFactory.createOrLoad(definition.name(), definition.seed());
        world.getWorldBorder().setCenter(GLWorldGenSettings.CENTER_X, GLWorldGenSettings.CENTER_Z);
        world.getWorldBorder().setSize(GLWorldGenSettings.WORLD_SIZE);

        double actualBorder = world.getWorldBorder().getSize();
        if (Math.abs(actualBorder - GLWorldGenSettings.WORLD_SIZE) > BORDER_EPSILON) {
            throw new IllegalStateException(
                    "WorldBorder не применился - ожидалось "
                            + GLWorldGenSettings.WORLD_SIZE
                            + " получено "
                            + actualBorder
            );
        }

        return world;
    }

    private void validateNewWorldName(String name) {
        if (!WORLD_NAME_PATTERN.matcher(name).matches()) {
            throw new IllegalArgumentException(
                    "Имя мира может содержать только латинские буквы, цифры, _ и -"
            );
        }

        if (Bukkit.getWorld(name) != null) {
            throw new IllegalArgumentException("Мир уже загружен");
        }

        File worldDirectory = new File(Bukkit.getWorldContainer(), name);
        if (worldDirectory.exists()) {
            throw new IllegalArgumentException("Папка мира уже существует");
        }

        String normalized = name.toLowerCase(Locale.ROOT);
        if (configuredWorldNames().stream()
                .map(value -> value.toLowerCase(Locale.ROOT))
                .anyMatch(normalized::equals)) {
            throw new IllegalArgumentException("Мир уже зарегистрирован в ClimateGen");
        }
    }

    private void saveDefinition(GLWorldDefinition definition) {
        String path = "worlds." + definition.name();
        plugin.getConfig().set(path + ".seed", definition.seed());
        plugin.saveConfig();
    }

    private List<GLWorldDefinition> configuredWorlds() {
        ConfigurationSection worlds = plugin.getConfig().getConfigurationSection("worlds");
        if (worlds == null) {
            return List.of();
        }

        List<GLWorldDefinition> definitions = new ArrayList<>();
        for (String name : worlds.getKeys(false)) {
            definitions.add(new GLWorldDefinition(name, worlds.getLong(name + ".seed")));
        }
        return List.copyOf(definitions);
    }
}
