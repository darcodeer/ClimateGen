package me.darcode.climategen.world;

import org.bukkit.World;
import org.bukkit.command.CommandSender;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class GLWorldBatchRegression {
    private static int checks;

    public static void main(String[] args) {
        sequentialCompletion();
        cancellationAndRestart();
        failures();
        System.out.println("Passed batch checks: " + checks);
    }

    private static void sequentialCompletion() {
        GLFixture f = new GLFixture();
        f.service.start(f.sender, 0);
        check(f.queue.isEmpty(), "zero worlds rejected");
        f.service.start(f.sender, -1);
        check(f.queue.isEmpty(), "negative worlds rejected");
        f.service.start(f.sender, 3);
        f.service.start(f.sender, 5);
        check(f.queue.size() == 1, "only one batch can start");
        f.next();
        check(f.created.get() == 1 && f.renders.size() == 1 && f.queue.isEmpty(), "first render blocks the next creation");
        f.service.status(f.sender);
        f.renders.getFirst().complete(List.of(Path.of("1-result-biomes.png")));
        check(f.created.get() == 1, "render completion schedules server work without creating a world off-thread");
        f.next(); f.next();
        check(f.created.get() == 2 && f.renders.size() == 2, "second world starts after the first render");
        f.renders.get(1).complete(List.of(Path.of("2-result-biomes.png")));
        f.next(); f.next();
        f.renders.get(2).complete(List.of(Path.of("3-result-biomes.png")));
        f.next(); f.next();
        check(f.created.get() == 3 && f.queue.isEmpty(), "exactly the requested number of worlds rendered");
        f.service.start(f.sender, 1);
        check(f.queue.size() == 1, "another batch can start after completion");
    }

    private static void cancellationAndRestart() {
        GLFixture f = new GLFixture();
        f.service.start(f.sender, 3);
        f.next();
        f.service.cancel(f.sender);
        check(!f.renders.getFirst().isCancelled(), "cancellation preserves the current render");
        f.renders.getFirst().complete(List.of(Path.of("result.png")));
        f.next(); f.next();
        check(f.created.get() == 1 && f.queue.isEmpty(), "cancellation prevents the next world");
        f.service.start(f.sender, 2);
        f.service.cancel(f.sender);
        f.next();
        check(f.created.get() == 1, "a pending batch can be cancelled before creating a world");
        f.service.start(f.sender, 2);
        f.next();
        f.service.close();
        f.renders.getLast().complete(List.of(Path.of("last.png")));
        while (!f.queue.isEmpty()) f.next();
        check(f.created.get() == 2, "plugin shutdown prevents further world creation");
    }

    private static void failures() {
        GLFixture f = new GLFixture();
        f.service.start(f.sender, 3);
        f.next();
        f.renders.getFirst().completeExceptionally(new IllegalStateException("expected test failure"));
        f.next();
        check(f.created.get() == 1 && f.queue.isEmpty(), "render errors stop the queue");
        f.service.start(f.sender, 1);
        check(f.queue.size() == 1, "render errors release the batch lock");
        f.service.close();
        f.next();
        check(f.created.get() == 1, "stale queued callbacks cannot restart a closed batch");
        GLFixture failedCreation = new GLFixture();
        failedCreation.creationFails.set(true);
        failedCreation.service.start(failedCreation.sender, 2);
        failedCreation.next();
        check(failedCreation.queue.isEmpty() && failedCreation.renders.isEmpty(), "creation failure stops before rendering");
        failedCreation.creationFails.set(false);
        failedCreation.service.start(failedCreation.sender, 1);
        failedCreation.next();
        check(failedCreation.created.get() == 1, "creation failure releases the batch lock");
    }

    private static final class GLFixture {
        private final ArrayDeque<Runnable> queue = new ArrayDeque<>();
        private final AtomicInteger created = new AtomicInteger();
        private final AtomicBoolean creationFails = new AtomicBoolean();
        private final List<CompletableFuture<List<Path>>> renders = new ArrayList<>();
        private final CommandSender sender = (CommandSender) Proxy.newProxyInstance(CommandSender.class.getClassLoader(),
                new Class<?>[]{CommandSender.class}, (p, method, args) -> {
                    if (method.getName().equals("sendMessage")) return null;
                    throw new AssertionError(method);
                });
        private final GLWorldBatchService service = new GLWorldBatchService(() -> {
            if (creationFails.get()) throw new IllegalStateException("expected creation failure");
            String name = Integer.toString(created.incrementAndGet());
            return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class}, (p, method, args) -> {
                if (method.getName().equals("getName")) return name;
                throw new AssertionError(method);
            });
        }, world -> {
            var future = new CompletableFuture<List<Path>>();
            renders.add(future);
            return future;
        }, queue::add, () -> true, quietLogger());

        private void next() { queue.removeFirst().run(); }
    }

    private static Logger quietLogger() {
        Logger logger = Logger.getAnonymousLogger();
        logger.setLevel(Level.OFF);
        return logger;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
