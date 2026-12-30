package me.darcode.climategen.world;

import me.darcode.climategen.ClimateGenPlugin;
import me.darcode.climategen.debug.GLBiomeRenderService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;

import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.function.Supplier;
import java.util.function.Function;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;
import java.util.concurrent.CompletableFuture;
import java.nio.file.Path;
import java.util.List;

/** One world is created on the server thread, then rendered off-thread before the next world. */
public final class GLWorldBatchService {
    private final Supplier<World> createWorld;
    private final Function<World, CompletableFuture<List<Path>>> render;
    private final Consumer<Runnable> runSync;
    private final BooleanSupplier enabled;
    private final Logger logger;
    private GLBatch active;
    private boolean closed;

    public GLWorldBatchService(ClimateGenPlugin plugin, GLWorldService worlds, GLBiomeRenderService renderer) {
        this(worlds::createRandomWorld, world -> renderer.renderAsync(world, GLBiomeRenderService.RenderMode.RESULT),
                task -> Bukkit.getScheduler().runTask(plugin, task), plugin::isEnabled, plugin.getLogger());
    }

    GLWorldBatchService(Supplier<World> createWorld, Function<World, CompletableFuture<List<Path>>> render,
                        Consumer<Runnable> runSync, BooleanSupplier enabled, Logger logger) {
        this.createWorld = createWorld;
        this.render = render;
        this.runSync = runSync;
        this.enabled = enabled;
        this.logger = logger;
    }

    public void start(CommandSender sender, int count) {
        if (count < 1) {
            send(sender, "Количество миров должно быть положительным целым числом", NamedTextColor.RED);
            return;
        }
        if (closed || active != null) {
            send(sender, "Пакетная генерация уже запущена или плагин отключается", NamedTextColor.RED);
            return;
        }
        GLBatch batch = new GLBatch(sender, count);
        active = batch;
        send(sender, "Запущена генерация " + count + " миров - каждый мир получит имя своего сида и итоговый PNG", NamedTextColor.YELLOW);
        runSync.accept(() -> next(batch));
    }

    public void status(CommandSender sender) {
        GLBatch batch = active;
        send(sender, batch == null ? "Пакетная генерация не запущена"
                : "Готово " + batch.completed + "/" + batch.total + " - текущий мир " + batch.world
                + (batch.cancelled ? " - остановка после текущего рендера" : ""), NamedTextColor.YELLOW);
    }

    public void cancel(CommandSender sender) {
        if (active == null) {
            send(sender, "Пакетная генерация не запущена", NamedTextColor.RED);
            return;
        }
        active.cancelled = true;
        send(sender, "Генерация остановится после сохранения текущего рендера", NamedTextColor.YELLOW);
    }

    public void close() {
        closed = true;
        if (active != null) active.cancelled = true;
        active = null;
    }

    private void next(GLBatch batch) {
        if (closed || active != batch) return;
        if (batch.cancelled || batch.completed == batch.total) {
            finish(batch, batch.cancelled ? "Генерация остановлена" : "Генерация завершена", NamedTextColor.GREEN);
            return;
        }
        try {
            World world = createWorld.get();
            batch.world = world.getName();
            send(batch.sender, "Мир " + (batch.completed + 1) + "/" + batch.total + " создан - "
                    + world.getName() + " - рендер острова", NamedTextColor.YELLOW);
            render.apply(world).whenComplete((paths, failure) -> {
                if (!enabled.getAsBoolean()) return;
                runSync.accept(() -> {
                    if (closed || active != batch) return;
                    if (failure != null) {
                        logger.log(Level.SEVERE, "Batch render failed for " + batch.world, failure);
                        finish(batch, "Не удалось создать рендер мира " + batch.world, NamedTextColor.RED);
                        return;
                    }
                    batch.completed++;
                    for (var path : paths) send(batch.sender, path.toAbsolutePath().toString(), NamedTextColor.GRAY);
                    runSync.accept(() -> next(batch));
                });
            });
        } catch (RuntimeException exception) {
            logger.log(Level.SEVERE, "Batch world creation failed", exception);
            finish(batch, "Не удалось создать мир - " + exception.getMessage(), NamedTextColor.RED);
        }
    }

    private void finish(GLBatch batch, String message, NamedTextColor color) {
        active = null;
        send(batch.sender, message + " - готово " + batch.completed + "/" + batch.total, color);
    }

    private static void send(CommandSender sender, String text, NamedTextColor color) {
        sender.sendMessage(Component.text(text, color));
    }

    private static final class GLBatch {
        private final CommandSender sender;
        private final int total;
        private int completed;
        private String world = "ожидание";
        private boolean cancelled;

        private GLBatch(CommandSender sender, int total) {
            this.sender = sender;
            this.total = total;
        }
    }
}
