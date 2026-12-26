package at.pcgamingfreaks.Minepacks.Bukkit.lmili.scheduler;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Folia implementation via reflection: GlobalRegionScheduler for global
 * work, RegionScheduler / EntityScheduler for world state, AsyncScheduler
 * for off-tick work.
 *
 * <p>Reflection (instead of direct Folia API types) because this plugin
 * compiles against an old Spigot/Bukkit API that does not declare the
 * Folia scheduler types; adding a Folia/Paper API dependency would put
 * duplicate {@code org.bukkit} classes on the compile classpath. Only
 * loaded after {@link PlatformDetector} confirms Folia, so the reflected
 * types are present at runtime.</p>
 */
public final class FoliaSchedulerAdapter implements SchedulerAdapter {

    private final Plugin plugin;
    private final Object globalScheduler;
    private final Object asyncScheduler;
    private final Object regionScheduler;
    private final Method globalExecute;
    private final Method globalRunDelayed;
    private final Method globalRunAtFixedRate;
    private final Method regionExecute;
    private final Method entityGetScheduler;
    private final Method entityRun;
    private final Method asyncRunNow;
    private final Method asyncRunDelayed;
    private final Method asyncRunAtFixedRate;
    private final Method taskCancel;
    private final Method taskIsCancelled;

    public FoliaSchedulerAdapter(Plugin plugin) {
        this.plugin = plugin;
        try {
            Class<?> globalType = Class.forName("io.papermc.paper.threadedregions.scheduler.GlobalRegionScheduler");
            Class<?> asyncType = Class.forName("io.papermc.paper.threadedregions.scheduler.AsyncScheduler");
            Class<?> regionType = Class.forName("io.papermc.paper.threadedregions.scheduler.RegionScheduler");
            Class<?> entityType = Class.forName("io.papermc.paper.threadedregions.scheduler.EntityScheduler");
            Class<?> taskType = Class.forName("io.papermc.paper.threadedregions.scheduler.ScheduledTask");
            this.globalScheduler = Bukkit.class.getMethod("getGlobalRegionScheduler").invoke(null);
            this.asyncScheduler = Bukkit.class.getMethod("getAsyncScheduler").invoke(null);
            this.regionScheduler = Bukkit.class.getMethod("getRegionScheduler").invoke(null);
            this.globalExecute = globalType.getMethod("execute", Plugin.class, Runnable.class);
            this.globalRunDelayed = globalType.getMethod("runDelayed", Plugin.class, Consumer.class, long.class);
            this.globalRunAtFixedRate = globalType.getMethod("runAtFixedRate", Plugin.class, Consumer.class, long.class, long.class);
            this.regionExecute = regionType.getMethod("execute", Plugin.class, Location.class, Runnable.class);
            this.entityGetScheduler = Entity.class.getMethod("getScheduler");
            this.entityRun = entityType.getMethod("run", Plugin.class, Consumer.class, Runnable.class);
            this.asyncRunNow = asyncType.getMethod("runNow", Plugin.class, Consumer.class);
            this.asyncRunDelayed = asyncType.getMethod("runDelayed", Plugin.class, Consumer.class, long.class, TimeUnit.class);
            this.asyncRunAtFixedRate = asyncType.getMethod("runAtFixedRate", Plugin.class, Consumer.class, long.class, long.class, TimeUnit.class);
            this.taskCancel = taskType.getMethod("cancel");
            this.taskIsCancelled = taskType.getMethod("isCancelled");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Folia scheduler API is not available on this server.", e);
        }
    }

    @Override
    public Platform platform() {
        return Platform.FOLIA;
    }

    @Override
    public void runGlobal(Runnable task) {
        invoke(globalExecute, globalScheduler, plugin, task);
    }

    @Override
    public Cancellable runDelayed(Runnable task, long delayTicks) {
        return wrap(invoke(globalRunDelayed, globalScheduler, plugin, consume(task), Math.max(1L, delayTicks)));
    }

    @Override
    public Cancellable runRepeating(Runnable task, long delayTicks, long periodTicks) {
        return wrap(invoke(globalRunAtFixedRate, globalScheduler, plugin, consume(task),
                Math.max(1L, delayTicks), Math.max(1L, periodTicks)));
    }

    @Override
    public void runAt(Location location, Runnable task) {
        invoke(regionExecute, regionScheduler, plugin, location, task);
    }

    @Override
    public void runForEntity(Entity entity, Runnable task) {
        Object scheduler;
        try {
            scheduler = entityGetScheduler.invoke(entity);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to obtain the entity scheduler.", e);
        }
        invoke(entityRun, scheduler, plugin, consume(task), null);
    }

    @Override
    public Cancellable runAsync(Runnable task) {
        return wrap(invoke(asyncRunNow, asyncScheduler, plugin, consume(task)));
    }

    @Override
    public Cancellable runAsyncDelayed(Runnable task, long delayTicks) {
        return wrap(invoke(asyncRunDelayed, asyncScheduler, plugin, consume(task),
                Math.max(1L, delayTicks) * 50L, TimeUnit.MILLISECONDS));
    }

    @Override
    public Cancellable runAsyncRepeating(Runnable task, long delayTicks, long periodTicks) {
        return wrap(invoke(asyncRunAtFixedRate, asyncScheduler, plugin, consume(task),
                Math.max(1L, delayTicks) * 50L, Math.max(1L, periodTicks) * 50L, TimeUnit.MILLISECONDS));
    }

    private static Consumer<Object> consume(Runnable task) {
        return scheduledTask -> task.run();
    }

    private static Object invoke(Method method, Object target, Object... args) {
        try {
            return method.invoke(target, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to schedule a task through Folia.", e);
        }
    }

    private Cancellable wrap(final Object scheduledTask) {
        return new Cancellable() {
            private volatile boolean cancelled = scheduledTask == null;

            @Override
            public void cancel() {
                cancelled = true;
                if (scheduledTask != null) {
                    invoke(taskCancel, scheduledTask);
                }
            }

            @Override
            public boolean isCancelled() {
                if (cancelled || scheduledTask == null) {
                    return true;
                }
                try {
                    return Boolean.TRUE.equals(taskIsCancelled.invoke(scheduledTask));
                } catch (ReflectiveOperationException e) {
                    return cancelled;
                }
            }
        };
    }
}
