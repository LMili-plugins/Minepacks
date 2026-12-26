package at.pcgamingfreaks.Minepacks.Bukkit;

import at.pcgamingfreaks.Minepacks.Bukkit.lmili.scheduler.Cancellable;
import at.pcgamingfreaks.Minepacks.Bukkit.lmili.scheduler.MinepacksScheduler;

public abstract class CancellableRunnable {
    protected Cancellable task = null;

    public abstract void run();
    public abstract void schedule();

    public void cancel() {
        if (task != null) {
            task.cancel();
        }
    }

    protected MinepacksScheduler getScheduler() {
        return Minepacks.getScheduler();
    }
}
