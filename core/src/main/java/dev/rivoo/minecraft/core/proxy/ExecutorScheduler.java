package dev.rivoo.minecraft.core.proxy;

import dev.rivoo.minecraft.core.platform.Scheduler;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Proxy não tem "thread do jogo": a do plugin é uma thread só ("Rivoo-fila"), que dá a mesma ordem e
 * exclusão que a thread principal dá no servidor. O resto roda num pool.
 */
public final class ExecutorScheduler implements Scheduler {
    private final ScheduledExecutorService main = Executors.newSingleThreadScheduledExecutor(named("Rivoo-fila", true));
    private final ScheduledExecutorService timers = Executors.newScheduledThreadPool(2, named("Rivoo-timer", true));
    private final ExecutorService pool = Executors.newCachedThreadPool(named("Rivoo-async", true));
    private volatile Thread mainThread;

    public ExecutorScheduler() {
        main.execute(() -> mainThread = Thread.currentThread());
    }

    @Override
    public void sync(Runnable task) {
        if (Thread.currentThread() == mainThread) task.run();
        else main.execute(guard(task));
    }

    @Override
    public void async(Runnable task) {
        pool.execute(guard(task));
    }

    @Override
    public Task repeatSync(Runnable task, Duration every) {
        ScheduledFuture<?> f = main.scheduleWithFixedDelay(guard(task), every.toMillis(), every.toMillis(), TimeUnit.MILLISECONDS);
        return () -> f.cancel(false);
    }

    @Override
    public Task repeatAsync(Runnable task, Duration every) {
        ScheduledFuture<?> f = timers.scheduleWithFixedDelay(() -> pool.execute(guard(task)), every.toMillis(), every.toMillis(), TimeUnit.MILLISECONDS);
        return () -> f.cancel(false);
    }

    /**
     * Para os timers e deixa terminar o que já está rodando (até 5 s) sem interromper: uma interrupção
     * no meio da gravação do acks.json faria um comando já executado rodar de novo depois.
     */
    public void shutdown() {
        timers.shutdownNow();
        main.shutdown();
        pool.shutdown();
        try {
            main.awaitTermination(5, TimeUnit.SECONDS);
            pool.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Uma exceção não pode matar o agendamento repetido. */
    private static Runnable guard(Runnable task) {
        return () -> {
            try {
                task.run();
            } catch (RuntimeException e) {
                java.util.logging.Logger.getLogger("Rivoo").warning("Tarefa falhou: " + e);
            }
        };
    }

    private static ThreadFactory named(String name, boolean daemon) {
        AtomicInteger n = new AtomicInteger();
        return r -> {
            Thread t = new Thread(r, name + "-" + n.incrementAndGet());
            t.setDaemon(daemon);
            return t;
        };
    }
}
