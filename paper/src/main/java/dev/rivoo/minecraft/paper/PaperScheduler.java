package dev.rivoo.minecraft.paper;

import dev.rivoo.minecraft.core.platform.Scheduler;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Agendadores do Paper que também valem no Folia: "sync" é a região global (no Paper, a thread
 * principal); o que mexe num jogador vai para a thread dele ({@link #onEntity}).
 */
public final class PaperScheduler implements Scheduler {
    private final Plugin plugin;

    public PaperScheduler(Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void sync(Runnable task) {
        if (Bukkit.isGlobalTickThread()) task.run();
        else Bukkit.getGlobalRegionScheduler().execute(plugin, task);
    }

    @Override
    public void async(Runnable task) {
        Bukkit.getAsyncScheduler().runNow(plugin, t -> task.run());
    }

    @Override
    public Task repeatSync(Runnable task, Duration every) {
        ScheduledTask t = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, x -> task.run(), ticks(every), ticks(every));
        return t::cancel;
    }

    @Override
    public Task repeatAsync(Runnable task, Duration every) {
        ScheduledTask t = Bukkit.getAsyncScheduler().runAtFixedRate(plugin, x -> task.run(), every.toMillis(), every.toMillis(), TimeUnit.MILLISECONDS);
        return t::cancel;
    }

    /** Na thread do jogador (no Paper, a principal), daqui a {@code delayTicks}; nada se ele saiu. */
    public static void onEntity(Plugin plugin, Entity entity, long delayTicks, Runnable task) {
        if (delayTicks <= 0) entity.getScheduler().run(plugin, t -> task.run(), null);
        else entity.getScheduler().runDelayed(plugin, t -> task.run(), null, delayTicks);
    }

    /** Na região global (no Paper, a thread principal). */
    public static void global(Plugin plugin, Runnable task) {
        Bukkit.getGlobalRegionScheduler().execute(plugin, task);
    }

    /** A cada {@code everyTicks} na região global. */
    public static void globalTimer(Plugin plugin, Runnable task, long everyTicks) {
        Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, x -> task.run(), everyTicks, everyTicks);
    }

    /** Fora das threads do jogo. */
    public static void async(Plugin plugin, Runnable task) {
        Bukkit.getAsyncScheduler().runNow(plugin, t -> task.run());
    }

    private static long ticks(Duration d) {
        return Math.max(1, d.toMillis() / 50);
    }
}
