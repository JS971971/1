package forge.ai.simulation;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** The threads that play Monte Carlo samples side by side. Started on first use, and gone again after a minute of rest. */
final class RolloutPool {
    /** Rollouts nest deeply (state based effects, triggers, the heuristics asking about a cost about a target...). */
    private static final long STACK_BYTES = 32L << 20;
    private static final int MAX_WORKERS_DESKTOP = 12;
    private static final int MAX_WORKERS_MOBILE = 3;
    private static final int MAX_WORKERS_MOBILE_STRONG = 6;

    private static ThreadPoolExecutor pool;

    private RolloutPool() {
    }

    /**
     * How many samples to play at the same time.
     *
     * @param setting the profile's setting: 0 = decide by the device, 1 = no extra threads
     */
    static int workers(final int setting, final boolean smallDevice) {
        final int cores = Runtime.getRuntime().availableProcessors();
        final int limit = smallDevice ? MAX_WORKERS_MOBILE : MAX_WORKERS_DESKTOP;
        if (setting > 0) {
            return Math.min(setting, Math.max(limit, cores));
        }
        // leave something for the screen and the rest of the system
        return Math.max(1, Math.min(limit, smallDevice ? cores / 2 : cores - 2));
    }

    /** For a fast phone: everything but two cores, and never fewer than it would get anyway. */
    static int strongPhoneWorkers(final int setting) {
        if (setting > 0) {
            return workers(setting, true);
        }
        return Math.max(workers(0, true), Math.min(MAX_WORKERS_MOBILE_STRONG, Runtime.getRuntime().availableProcessors() - 2));
    }

    static synchronized ExecutorService get(final int workers) {
        if (pool == null) {
            final AtomicInteger number = new AtomicInteger();
            pool = new ThreadPoolExecutor(workers, workers, 60, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
                // the name matters: the engine tells game threads from the screen's thread by it
                final Thread t = new Thread(null, r, "Game AI Rollout-" + number.getAndIncrement(), STACK_BYTES);
                t.setDaemon(true);
                t.setPriority(Thread.NORM_PRIORITY - 1);
                return t;
            });
            pool.allowCoreThreadTimeOut(true);
        } else if (workers > pool.getMaximumPoolSize()) {
            pool.setMaximumPoolSize(workers);
            pool.setCorePoolSize(workers);
        }
        return pool;
    }
}
