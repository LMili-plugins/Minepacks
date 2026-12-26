/*
 *   Copyright (C) 2025 GeorgH93
 *
 *   This program is free software: you can redistribute it and/or modify
 *   it under the terms of the GNU General Public License as published by
 *   the Free Software Foundation, either version 3 of the License, or
 *   (at your option) any later version.
 *
 *   LMili adaptation: central scheduling facade replacing direct FoliaLib
 *   use. On LMili every task goes through the unified scheduler (via
 *   SchedulerAdapter, no plugin threads); on Folia/Bukkit it delegates to
 *   the upstream FoliaLib PlatformScheduler unchanged.
 */

package at.pcgamingfreaks.Minepacks.Bukkit.lmili.scheduler;

import at.pcgf.libs.com.tcoded.folialib.impl.PlatformScheduler;
import at.pcgf.libs.com.tcoded.folialib.wrapper.task.WrappedTask;

import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The subset of the FoliaLib {@code PlatformScheduler} API Minepacks uses,
 * with {@link Cancellable} handles instead of {@code WrappedTask}.
 */
public final class MinepacksScheduler
{
	private final Plugin plugin;
	private final PlatformScheduler foliaLibScheduler;
	private final boolean lmili;
	private final Set<Cancellable> lmiliTasks = ConcurrentHashMap.newKeySet();

	public MinepacksScheduler(Plugin plugin, PlatformScheduler foliaLibScheduler)
	{
		this.plugin = plugin;
		this.foliaLibScheduler = foliaLibScheduler;
		this.lmili = Schedulers.isLMili();
	}

	private SchedulerAdapter adapter()
	{
		return Schedulers.get(plugin);
	}

	private Cancellable track(Cancellable task)
	{
		lmiliTasks.add(task);
		return task;
	}

	public Cancellable runNextTick(Consumer<Cancellable> task)
	{
		if(!lmili) return foliaConsumer(task, c -> foliaLibScheduler.runNextTick(c));
		return lmiliConsumer(task, r -> adapter().runDelayed(r, 1L));
	}

	public Cancellable runLater(Runnable task, long delayTicks)
	{
		if(!lmili) return wrap(foliaLibScheduler.runLater(task, delayTicks));
		return track(adapter().runDelayed(task, delayTicks));
	}

	public Cancellable runTimer(Runnable task, long delayTicks, long periodTicks)
	{
		if(!lmili) return wrap(foliaLibScheduler.runTimer(task, delayTicks, periodTicks));
		return track(adapter().runRepeating(task, delayTicks, periodTicks));
	}

	public Cancellable runAsync(Consumer<Cancellable> task)
	{
		if(!lmili) return foliaConsumer(task, c -> foliaLibScheduler.runAsync(c));
		return lmiliConsumer(task, r -> adapter().runAsync(r));
	}

	public Cancellable runAtEntity(Entity entity, Consumer<Cancellable> task)
	{
		if(!lmili) return foliaConsumer(task, c -> foliaLibScheduler.runAtEntity(entity, c));
		// Delay 0 on the unified scheduler, then hop to the entity thread.
		return lmiliConsumer(task, r -> adapter().runDelayed(() -> adapter().runForEntity(entity, r), 0L));
	}

	public Cancellable runAtEntityLater(Entity entity, Runnable task, long delayTicks)
	{
		if(!lmili) return wrap(foliaLibScheduler.runAtEntityLater(entity, task, delayTicks));
		return track(adapter().runDelayed(() -> adapter().runForEntity(entity, task), delayTicks));
	}

	public Cancellable runAtEntityLater(Entity entity, Consumer<Cancellable> task, long delayTicks)
	{
		if(!lmili) return foliaConsumer(task, c -> foliaLibScheduler.runAtEntityLater(entity, c, delayTicks));
		return lmiliConsumer(task, r -> adapter().runDelayed(() -> adapter().runForEntity(entity, r), delayTicks));
	}

	public void cancelTask(Cancellable task)
	{
		if(task != null) task.cancel();
	}

	public void cancelAllTasks()
	{
		if(!lmili)
		{
			foliaLibScheduler.cancelAllTasks();
			return;
		}
		for(Cancellable task : lmiliTasks) task.cancel();
		lmiliTasks.clear();
	}

	/**
	 * FoliaLib Consumer variants return CompletableFuture, not the
	 * WrappedTask; capture the task when it runs so the returned handle
	 * can cancel it. Cancelling before it runs marks it cancelled and
	 * the task is cancelled instead of executed when it fires.
	 */
	private Cancellable foliaConsumer(Consumer<Cancellable> task, Consumer<Consumer<WrappedTask>> schedule)
	{
		AtomicReference<WrappedTask> ref = new AtomicReference<>();
		AtomicBoolean cancelled = new AtomicBoolean();
		Cancellable handle = new Cancellable()
		{
			@Override
			public void cancel()
			{
				cancelled.set(true);
				WrappedTask wt = ref.get();
				if(wt != null) wt.cancel();
			}

			@Override
			public boolean isCancelled()
			{
				WrappedTask wt = ref.get();
				return cancelled.get() || (wt != null && wt.isCancelled());
			}
		};
		schedule.accept(wt ->
		{
			ref.set(wt);
			if(cancelled.get()) wt.cancel();
			else task.accept(handle);
		});
		return handle;
	}

	/**
	 * Schedules a Consumer task on LMili, handing it its own handle. The
	 * handle is set right after scheduling; a task that fires before that
	 * (only possible for immediate async work) receives null. Existing
	 * call sites ignore the parameter.
	 */
	private Cancellable lmiliConsumer(Consumer<Cancellable> task, Function<Runnable, Cancellable> schedule)
	{
		AtomicReference<Cancellable> self = new AtomicReference<>();
		Cancellable handle = schedule.apply(() -> task.accept(self.get()));
		self.set(handle);
		return track(handle);
	}

	private static Cancellable wrap(WrappedTask task)
	{
		return new Cancellable()
		{
			@Override
			public void cancel()
			{
				if(task != null) task.cancel();
			}

			@Override
			public boolean isCancelled()
			{
				return task == null || task.isCancelled();
			}
		};
	}
}
