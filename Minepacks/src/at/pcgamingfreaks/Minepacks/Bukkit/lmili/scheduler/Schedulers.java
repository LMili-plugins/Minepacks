package at.pcgamingfreaks.Minepacks.Bukkit.lmili.scheduler;

import org.bukkit.plugin.Plugin;

/**
 * Cached access to the platform SchedulerAdapter for this plugin.
 * Detection order is LMili first (it is Folia-based), then Folia, Paper,
 * Bukkit; see PlatformDetector. On LMili every task goes through
 * the unified scheduler and no plugin threads are created.
 */
public final class Schedulers {

    private static volatile Platform platform;
    private static volatile SchedulerAdapter adapter;

    private Schedulers() {
    }

    public static Platform platform() {
        Platform result = platform;
        if (result == null) {
            result = PlatformDetector.detect();
            platform = result;
        }
        return result;
    }

    public static boolean isLMili() {
        return platform() == Platform.LMILI;
    }

    public static SchedulerAdapter get(Plugin plugin) {
        SchedulerAdapter result = adapter;
        if (result == null) {
            synchronized (Schedulers.class) {
                result = adapter;
                if (result == null) {
                    result = PlatformDetector.createAdapter(plugin);
                    adapter = result;
                }
            }
        }
        return result;
    }
}
