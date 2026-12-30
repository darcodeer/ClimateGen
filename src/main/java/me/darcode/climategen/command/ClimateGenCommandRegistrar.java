package me.darcode.climategen.command;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import me.darcode.climategen.ClimateGenPlugin;
import me.darcode.climategen.debug.GLBiomeRegionPreviewService;
import me.darcode.climategen.debug.GLBiomeRenderService;
import me.darcode.climategen.debug.GLIslandPreviewService;
import me.darcode.climategen.island.GLIslandField;
import me.darcode.climategen.island.GLIslandSample;
import me.darcode.climategen.island.GLIslandZone;
import me.darcode.climategen.nms.GLNmsWorldFactory;
import me.darcode.climategen.nms.GLWorldGenStatus;
import me.darcode.climategen.world.GLWorldGenSettings;
import me.darcode.climategen.world.GLWorldService;
import me.darcode.climategen.world.GLWorldBatchService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

public final class ClimateGenCommandRegistrar implements BasicCommand {

    private static final String PERMISSION = "climategen.admin";

    private static final List<String> ROOT_SUGGESTIONS = List.of(
            "create",
            "batch",
            "tp",
            "info",
            "version",
            "status",
            "debug",
            "verify",
            "preview",
            "regions",
            "render"
    );

    private volatile GLWorldService worldService;
    private volatile GLIslandField islandField;
    private volatile GLIslandPreviewService previewService;
    private volatile GLBiomeRegionPreviewService regionPreviewService;
    private volatile GLBiomeRenderService renderService;
    private volatile GLWorldBatchService batchService;
    private volatile String initializationError;

    public void attach(
            GLWorldService worldService,
            GLIslandField islandField,
            GLIslandPreviewService previewService,
            GLBiomeRegionPreviewService regionPreviewService,
            GLBiomeRenderService renderService,
            GLWorldBatchService batchService
    ) {
        this.worldService = worldService;
        this.islandField = islandField;
        this.previewService = previewService;
        this.regionPreviewService = regionPreviewService;
        this.renderService = renderService;
        this.batchService = batchService;
        this.initializationError = null;
    }

    public void failInitialization(Throwable throwable) {
        String message = throwable.getMessage();
        this.initializationError = throwable.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : " - " + message);
    }

    @Override
    public void execute(CommandSourceStack source, String[] args) {
        CommandSender sender = source.getSender();

        if (args.length == 0) {
            showHelp(sender);
            return;
        }

        String subcommand = args[0].toLowerCase(Locale.ROOT);

        if (subcommand.equals("version")) {
            version(sender);
            return;
        }

        if (subcommand.equals("status")) {
            status(sender);
            return;
        }

        if (!sender.hasPermission(PERMISSION)) {
            sender.sendMessage(Component.text("Недостаточно прав", NamedTextColor.RED));
            return;
        }

        if (!runtimeReady()) {
            sendRuntimeUnavailable(sender);
            return;
        }

        switch (subcommand) {
            case "create" -> executeCreate(sender, args);
            case "batch" -> executeBatch(sender, args);
            case "tp" -> executeTeleport(sender, args);
            case "info" -> executeInfo(sender, args);
            case "debug" -> debug(sender);
            case "verify" -> executeVerify(sender, args);
            case "preview" -> executePreview(sender, args);
            case "regions" -> executeRegions(sender, args);
            case "render" -> executeRender(sender, args);
            default -> showHelp(sender);
        }
    }

    @Override
    public Collection<String> suggest(CommandSourceStack source, String[] args) {
        if (args.length <= 1) {
            String input = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return ROOT_SUGGESTIONS.stream()
                    .filter(value -> value.startsWith(input))
                    .toList();
        }

        String subcommand = args[0].toLowerCase(Locale.ROOT);
        if (subcommand.equals("batch") && args.length == 2) {
            String input = args[1].toLowerCase(Locale.ROOT);
            return List.of("1", "3", "5", "10", "status", "cancel").stream()
                    .filter(value -> value.startsWith(input)).toList();
        }
        if (subcommand.equals("render")) {
            if (args.length == 2) {
                String input = args[1].toLowerCase(Locale.ROOT);
                List<String> modes = List.of("vanilla", "result", "climate", "compare");
                return java.util.stream.Stream.concat(
                                modes.stream(),
                                Bukkit.getWorlds().stream().map(World::getName)
                        )
                        .filter(value -> value.toLowerCase(Locale.ROOT).startsWith(input))
                        .distinct()
                        .toList();
            }

            if (args.length == 3) {
                String input = args[2].toLowerCase(Locale.ROOT);
                return Bukkit.getWorlds().stream()
                        .map(World::getName)
                        .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(input))
                        .toList();
            }
        }

        if (args.length == 2 && switch (subcommand) {
            case "tp", "info", "verify", "preview", "regions" -> true;
            default -> false;
        }) {
            String input = args[1].toLowerCase(Locale.ROOT);
            return Bukkit.getWorlds().stream()
                    .map(World::getName)
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(input))
                    .toList();
        }

        return List.of();
    }

    private boolean runtimeReady() {
        return worldService != null
                && islandField != null
                && previewService != null
                && regionPreviewService != null
                && renderService != null
                && batchService != null;
    }

    private void sendRuntimeUnavailable(CommandSender sender) {
        sender.sendMessage(Component.text("ClimateGen runtime не инициализирован", NamedTextColor.RED));

        if (initializationError != null) {
            sender.sendMessage(Component.text(
                    "Ошибка - " + initializationError,
                    NamedTextColor.RED
            ));
        }

        sender.sendMessage(Component.text(
                "Полный stacktrace находится в консоли сервера",
                NamedTextColor.GRAY
        ));
    }

    private void executeCreate(CommandSender sender, String[] args) {
        if (args.length != 3) {
            sender.sendMessage(Component.text(
                    "Использование - /climategen create <world> <seed>",
                    NamedTextColor.RED
            ));
            return;
        }

        long seed;
        try {
            seed = Long.parseLong(args[2]);
        } catch (NumberFormatException exception) {
            sender.sendMessage(Component.text("Seed должен быть целым числом", NamedTextColor.RED));
            return;
        }

        createWorld(sender, args[1], seed);
    }

    private void executeBatch(CommandSender sender, String[] args) {
        if (args.length != 2) {
            sender.sendMessage(Component.text("Использование - /climategen batch <количество|status|cancel>", NamedTextColor.RED));
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "status" -> batchService.status(sender);
            case "cancel" -> batchService.cancel(sender);
            default -> {
                try {
                    batchService.start(sender, Integer.parseInt(args[1]));
                } catch (NumberFormatException exception) {
                    sender.sendMessage(Component.text("Количество миров должно быть положительным целым числом", NamedTextColor.RED));
                }
            }
        }
    }

    private void executeTeleport(CommandSender sender, String[] args) {
        if (args.length != 2) {
            sender.sendMessage(Component.text(
                    "Использование - /climategen tp <world>",
                    NamedTextColor.RED
            ));
            return;
        }

        teleport(sender, args[1]);
    }

    private void executeInfo(CommandSender sender, String[] args) {
        if (args.length == 1) {
            infoCurrentWorld(sender);
            return;
        }

        if (args.length == 2) {
            infoWorld(sender, args[1]);
            return;
        }

        sender.sendMessage(Component.text(
                "Использование - /climategen info [world]",
                NamedTextColor.RED
        ));
    }

    private void executeVerify(CommandSender sender, String[] args) {
        if (args.length == 1) {
            verifyCurrentWorld(sender);
            return;
        }

        if (args.length == 2) {
            verifyWorld(sender, args[1]);
            return;
        }

        sender.sendMessage(Component.text(
                "Использование - /climategen verify [world]",
                NamedTextColor.RED
        ));
    }

    private void executePreview(CommandSender sender, String[] args) {
        if (args.length == 1) {
            previewCurrentWorld(sender);
            return;
        }

        if (args.length == 2) {
            previewWorld(sender, args[1]);
            return;
        }

        sender.sendMessage(Component.text(
                "Использование - /climategen preview [world]",
                NamedTextColor.RED
        ));
    }

    private void executeRegions(CommandSender sender, String[] args) {
        if (args.length == 1) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text(
                        "Укажите мир - /climategen regions <world>",
                        NamedTextColor.RED
                ));
                return;
            }

            createRegionPreview(sender, player.getWorld());
            return;
        }

        if (args.length == 2) {
            World world = worldService.findLoadedWorld(args[1]).orElse(null);
            if (world == null) {
                sender.sendMessage(Component.text("Мир не загружен", NamedTextColor.RED));
                return;
            }

            createRegionPreview(sender, world);
            return;
        }

        sender.sendMessage(Component.text(
                "Использование - /climategen regions [world]",
                NamedTextColor.RED
        ));
    }

    private void createRegionPreview(CommandSender sender, World world) {
        if (!worldService.isClimateGenWorld(world.getName())) {
            sender.sendMessage(Component.text("Это не мир ClimateGen", NamedTextColor.RED));
            return;
        }

        String worldName = world.getName();
        long seed = world.getSeed();

        sender.sendMessage(Component.text(
                "Рендер секций запущен",
                NamedTextColor.YELLOW
        ));

        Bukkit.getScheduler().runTaskAsynchronously(
                ClimateGenPlugin.getPlugin(ClimateGenPlugin.class),
                () -> {
                    try {
                        Path path = regionPreviewService.create(worldName, seed);
                        Bukkit.getScheduler().runTask(
                                ClimateGenPlugin.getPlugin(ClimateGenPlugin.class),
                                () -> {
                                    sender.sendMessage(Component.text(
                                            "Рендер секций создан",
                                            NamedTextColor.GREEN
                                    ));
                                    sender.sendMessage(Component.text(
                                            path.toAbsolutePath().toString(),
                                            NamedTextColor.GRAY
                                    ));
                                }
                        );
                    } catch (IOException exception) {
                        Bukkit.getScheduler().runTask(
                                ClimateGenPlugin.getPlugin(ClimateGenPlugin.class),
                                () -> sender.sendMessage(Component.text(
                                        "Не удалось сохранить рендер секций",
                                        NamedTextColor.RED
                                ))
                        );
                    }
                }
        );
    }

    private void executeRender(CommandSender sender, String[] args) {
        if (args.length == 1) {
            renderCurrentWorld(sender, GLBiomeRenderService.RenderMode.COMPARE);
            return;
        }

        if (args.length == 2) {
            GLBiomeRenderService.RenderMode mode = GLBiomeRenderService.RenderMode.from(args[1]);
            if (mode != null) {
                renderCurrentWorld(sender, mode);
                return;
            }

            renderWorld(sender, args[1], GLBiomeRenderService.RenderMode.COMPARE);
            return;
        }

        if (args.length == 3) {
            GLBiomeRenderService.RenderMode mode = GLBiomeRenderService.RenderMode.from(args[1]);
            if (mode == null) {
                sender.sendMessage(Component.text(
                        "Режим должен быть одним из - vanilla, result, climate, compare",
                        NamedTextColor.RED
                ));
                return;
            }

            renderWorld(sender, args[2], mode);
            return;
        }

        sender.sendMessage(Component.text(
                "Использование - /climategen render [mode] [world]",
                NamedTextColor.RED
        ));
    }

    private void showHelp(CommandSender sender) {
        sender.sendMessage(Component.text("ClimateGen", NamedTextColor.GOLD));
        sender.sendMessage(Component.text("/climategen create <world> <seed>", NamedTextColor.YELLOW));
        sender.sendMessage(Component.text("/climategen batch <количество|status|cancel>", NamedTextColor.YELLOW));
        sender.sendMessage(Component.text("/climategen tp <world>", NamedTextColor.YELLOW));
        sender.sendMessage(Component.text("/climategen info [world]", NamedTextColor.YELLOW));
        sender.sendMessage(Component.text("/climategen version", NamedTextColor.YELLOW));
        sender.sendMessage(Component.text("/climategen status", NamedTextColor.YELLOW));
        sender.sendMessage(Component.text("/climategen debug", NamedTextColor.YELLOW));
        sender.sendMessage(Component.text("/climategen verify [world]", NamedTextColor.YELLOW));
        sender.sendMessage(Component.text("/climategen preview [world]", NamedTextColor.YELLOW));
        sender.sendMessage(Component.text("/climategen regions [world]", NamedTextColor.YELLOW));
        sender.sendMessage(Component.text("/climategen render [mode] [world]", NamedTextColor.YELLOW));
    }

    private void version(CommandSender sender) {
        sender.sendMessage(Component.text(
                "ClimateGen build - " + ClimateGenPlugin.BUILD,
                NamedTextColor.GOLD
        ));
    }

    private void status(CommandSender sender) {
        sender.sendMessage(Component.text("ClimateGen status", NamedTextColor.GOLD));
        sender.sendMessage(Component.text(
                "Build - " + ClimateGenPlugin.BUILD,
                NamedTextColor.GRAY
        ));
        sender.sendMessage(Component.text(
                "Команда - active",
                NamedTextColor.GREEN
        ));

        if (runtimeReady()) {
            sender.sendMessage(Component.text(
                    "Runtime - active",
                    NamedTextColor.GREEN
            ));
            return;
        }

        sender.sendMessage(Component.text(
                "Runtime - inactive",
                NamedTextColor.RED
        ));

        if (initializationError != null) {
            sender.sendMessage(Component.text(
                    "Ошибка - " + initializationError,
                    NamedTextColor.RED
            ));
        }
    }

    private void createWorld(CommandSender sender, String name, long seed) {
        try {
            World world = worldService.createWorld(name, seed);
            sender.sendMessage(Component.text(
                    "Мир " + world.getName() + " создан - seed " + seed,
                    NamedTextColor.GREEN
            ));
            sender.sendMessage(Component.text(
                    "Граница мира - " + format(GLWorldGenSettings.WORLD_SIZE)
                            + " блоков, максимальный диаметр острова - "
                            + format(GLWorldGenSettings.ISLAND_MAX_DIAMETER)
                            + " блоков",
                    NamedTextColor.GRAY
            ));
            sender.sendMessage(Component.text(
                    "ClimateGen build - " + GLNmsWorldFactory.BUILD,
                    NamedTextColor.GRAY
            ));
            sender.sendMessage(Component.text(
                    "NMS self-check - пройден",
                    NamedTextColor.GREEN
            ));
        } catch (IllegalArgumentException | IllegalStateException exception) {
            sender.sendMessage(Component.text(
                    exception.getMessage() == null
                            ? exception.getClass().getSimpleName()
                            : exception.getMessage(),
                    NamedTextColor.RED
            ));
        } catch (LinkageError error) {
            sender.sendMessage(Component.text(
                    "NMS LinkageError - " + error.getClass().getSimpleName(),
                    NamedTextColor.RED
            ));
            sender.sendMessage(Component.text(
                    "Полный stacktrace находится в консоли сервера",
                    NamedTextColor.GRAY
            ));
            error.printStackTrace();
        }
    }

    private void teleport(CommandSender sender, String worldName) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Команда доступна только игроку", NamedTextColor.RED));
            return;
        }

        World world = worldService.findLoadedWorld(worldName).orElse(null);
        if (world == null) {
            sender.sendMessage(Component.text("Мир не загружен", NamedTextColor.RED));
            return;
        }

        player.teleportAsync(world.getSpawnLocation());
        player.sendMessage(Component.text("Телепортация в " + world.getName(), NamedTextColor.GREEN));
    }

    private void infoCurrentWorld(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Укажите мир - /climategen info <world>", NamedTextColor.RED));
            return;
        }

        sendWorldInfo(sender, player.getWorld());
    }

    private void infoWorld(CommandSender sender, String worldName) {
        World world = worldService.findLoadedWorld(worldName).orElse(null);
        if (world == null) {
            sender.sendMessage(Component.text("Мир не загружен", NamedTextColor.RED));
            return;
        }

        sendWorldInfo(sender, world);
    }

    private void sendWorldInfo(CommandSender sender, World world) {
        String generatorName = world.getGenerator() == null
                ? "Vanilla"
                : world.getGenerator().getClass().getSimpleName();

        sender.sendMessage(Component.text("Мир - " + world.getName(), NamedTextColor.GOLD));
        sender.sendMessage(Component.text("Seed - " + world.getSeed(), NamedTextColor.GRAY));
        sender.sendMessage(Component.text("Генератор Bukkit - " + generatorName, NamedTextColor.GRAY));
        sender.sendMessage(Component.text(
                "ClimateGen - " + (worldService.isClimateGenWorld(world.getName()) ? "да" : "нет"),
                NamedTextColor.GRAY
        ));
        sender.sendMessage(Component.text(
                "WorldBorder - " + format(world.getWorldBorder().getSize()) + " блоков",
                NamedTextColor.GRAY
        ));
        sender.sendMessage(Component.text(
                "Максимальный диаметр острова - "
                        + format(GLWorldGenSettings.ISLAND_MAX_DIAMETER)
                        + " блоков",
                NamedTextColor.GRAY
        ));

        worldService.generationStatus(world.getName()).ifPresentOrElse(
                status -> {
                    sender.sendMessage(Component.text(
                            "ClimateGen build - " + status.build(),
                            NamedTextColor.GRAY
                    ));
                    sender.sendMessage(Component.text(
                            "NMS generator - " + (status.generatorAttached() ? "active" : "inactive"),
                            status.generatorAttached() ? NamedTextColor.GREEN : NamedTextColor.RED
                    ));
                    sender.sendMessage(Component.text(
                            "Custom continentalness - "
                                    + (status.continentalnessActive() ? "active" : "inactive"),
                            status.continentalnessActive() ? NamedTextColor.GREEN : NamedTextColor.RED
                    ));
                    sender.sendMessage(Component.text(
                            "Ocean probe " + status.probeX() + " " + status.probeZ()
                                    + " - surface Y " + status.probeSurfaceY()
                                    + " floor Y " + status.probeOceanFloorY(),
                            status.oceanProbePassed() ? NamedTextColor.GREEN : NamedTextColor.RED
                    ));
                },
                () -> sender.sendMessage(Component.text(
                        "NMS status - отсутствует",
                        NamedTextColor.RED
                ))
        );
    }

    private void verifyCurrentWorld(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Укажите мир - /climategen verify <world>", NamedTextColor.RED));
            return;
        }

        verify(sender, player.getWorld());
    }

    private void verifyWorld(CommandSender sender, String worldName) {
        World world = worldService.findLoadedWorld(worldName).orElse(null);
        if (world == null) {
            sender.sendMessage(Component.text("Мир не загружен", NamedTextColor.RED));
            return;
        }

        verify(sender, world);
    }

    private void verify(CommandSender sender, World world) {
        GLWorldGenStatus status = worldService.generationStatus(world.getName()).orElse(null);
        if (status == null) {
            sender.sendMessage(Component.text("NMS status - отсутствует", NamedTextColor.RED));
            return;
        }

        boolean borderOk = Math.abs(
                world.getWorldBorder().getSize() - GLWorldGenSettings.WORLD_SIZE
        ) < 0.01;

        sender.sendMessage(Component.text("ClimateGen verify - " + world.getName(), NamedTextColor.GOLD));
        sender.sendMessage(Component.text("Build - " + status.build(), NamedTextColor.GRAY));
        sender.sendMessage(Component.text(
                "WorldBorder - " + format(world.getWorldBorder().getSize())
                        + " / expected " + format(GLWorldGenSettings.WORLD_SIZE),
                borderOk ? NamedTextColor.GREEN : NamedTextColor.RED
        ));
        sender.sendMessage(Component.text(
                "NMS generator - " + (status.generatorAttached() ? "active" : "inactive"),
                status.generatorAttached() ? NamedTextColor.GREEN : NamedTextColor.RED
        ));
        sender.sendMessage(Component.text(
                "Continentalness calls - " + status.continentalnessCalls(),
                status.continentalnessActive() ? NamedTextColor.GREEN : NamedTextColor.RED
        ));
        sender.sendMessage(Component.text(
                "Ocean probe - X " + status.probeX()
                        + " Z " + status.probeZ()
                        + " surface Y " + status.probeSurfaceY()
                        + " floor Y " + status.probeOceanFloorY(),
                status.oceanProbePassed() ? NamedTextColor.GREEN : NamedTextColor.RED
        ));
        sender.sendMessage(Component.text(
                "Continentalness last - vanilla "
                        + format(status.lastVanillaContinentalness())
                        + " final "
                        + format(status.lastFinalContinentalness()),
                NamedTextColor.GRAY
        ));
        sender.sendMessage(Component.text(
                "Итог - " + (status.healthy() && borderOk ? "OK" : "FAIL"),
                status.healthy() && borderOk ? NamedTextColor.GREEN : NamedTextColor.RED
        ));
    }

    private void debug(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Команда доступна только игроку", NamedTextColor.RED));
            return;
        }

        World world = player.getWorld();
        if (!worldService.isClimateGenWorld(world.getName())) {
            sender.sendMessage(Component.text("Вы должны находиться в мире ClimateGen", NamedTextColor.RED));
            return;
        }

        double x = player.getX();
        double z = player.getZ();
        GLIslandSample sample = islandField.sample(world.getSeed(), x, z);

        sender.sendMessage(Component.text("ClimateGen - остров", NamedTextColor.GOLD));
        sender.sendMessage(Component.text("X/Z - " + format(x) + " / " + format(z), NamedTextColor.GRAY));
        sender.sendMessage(Component.text(
                "Расстояние от центра - " + format(sample.distanceFromCenter()) + " блоков",
                NamedTextColor.GRAY
        ));
        sender.sendMessage(Component.text(
                "Расстояние до линии берега - "
                        + format(Math.abs(sample.signedCoastDistance()))
                        + " блоков",
                NamedTextColor.GRAY
        ));
        sender.sendMessage(Component.text("Зона - " + zoneName(sample.zone()), NamedTextColor.GRAY));
        sender.sendMessage(Component.text(
                "Land factor - " + format(sample.landFactor()),
                NamedTextColor.GRAY
        ));
    }

    private void previewCurrentWorld(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Укажите мир - /climategen preview <world>", NamedTextColor.RED));
            return;
        }

        createPreview(sender, player.getWorld());
    }

    private void previewWorld(CommandSender sender, String worldName) {
        World world = worldService.findLoadedWorld(worldName).orElse(null);
        if (world == null) {
            sender.sendMessage(Component.text("Мир не загружен", NamedTextColor.RED));
            return;
        }

        createPreview(sender, world);
    }

    private void createPreview(CommandSender sender, World world) {
        if (!worldService.isClimateGenWorld(world.getName())) {
            sender.sendMessage(Component.text("Это не мир ClimateGen", NamedTextColor.RED));
            return;
        }

        try {
            Path path = previewService.create(world);
            sender.sendMessage(Component.text("Превью острова создано", NamedTextColor.GREEN));
            sender.sendMessage(Component.text(path.toAbsolutePath().toString(), NamedTextColor.GRAY));
        } catch (IOException exception) {
            sender.sendMessage(Component.text("Не удалось сохранить превью острова", NamedTextColor.RED));
        }
    }

    private void renderCurrentWorld(CommandSender sender, GLBiomeRenderService.RenderMode mode) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Укажите мир - /climategen render [mode] <world>", NamedTextColor.RED));
            return;
        }

        createRender(sender, player.getWorld(), mode);
    }

    private void renderWorld(CommandSender sender, String worldName, GLBiomeRenderService.RenderMode mode) {
        World world = worldService.findLoadedWorld(worldName).orElse(null);
        if (world == null) {
            sender.sendMessage(Component.text("Мир не загружен", NamedTextColor.RED));
            return;
        }

        createRender(sender, world, mode);
    }

    private void createRender(CommandSender sender, World world, GLBiomeRenderService.RenderMode mode) {
        if (!worldService.isClimateGenWorld(world.getName())) {
            sender.sendMessage(Component.text("Это не мир ClimateGen", NamedTextColor.RED));
            return;
        }

        sender.sendMessage(Component.text(
                "Запущен рендер - " + mode.name().toLowerCase(Locale.ROOT),
                NamedTextColor.YELLOW
        ));

        renderService.renderAsync(world, mode).whenComplete((paths, failure) -> {
            var plugin = ClimateGenPlugin.getPlugin(ClimateGenPlugin.class);
            if (!plugin.isEnabled()) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (failure != null) {
                    sender.sendMessage(Component.text("Не удалось создать рендер - " + failure.getMessage(), NamedTextColor.RED));
                    return;
                }
                sender.sendMessage(Component.text("Рендер завершён", NamedTextColor.GREEN));
                for (Path path : paths) sender.sendMessage(Component.text(path.toAbsolutePath().toString(), NamedTextColor.GRAY));
            });
        });
    }

    private String zoneName(GLIslandZone zone) {
        return switch (zone) {
            case LAND -> "суша";
            case COAST -> "берег";
            case OCEAN -> "океан";
            case OUTSIDE_WORLD -> "за границей мира";
        };
    }

    private String format(double value) {
        return String.format(Locale.US, "%.2f", value);
    }
}
