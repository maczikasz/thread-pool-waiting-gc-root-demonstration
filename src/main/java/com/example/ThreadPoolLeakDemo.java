package com.example;

import java.lang.ref.WeakReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Demonstration of ThreadPoolExecutor Garbage Collection behavior.
 *
 * This class proves that a ThreadPoolExecutor cannot be GC'd while its threads
 * are alive (waiting), even if the main reference is set to null.
 *
 * Conversely, it demonstrates that allowing threads to time out permits the pool
 * to be GC'd.
 */
public class ThreadPoolLeakDemo {

    private static final int POOL_SIZE = 1;
    private static final long KEEP_ALIVE_MS = 100;
    private static final long WAIT_TIME_MS = 2000;
    private static final long GC_SLEEP_MS = 1000;

    public static void main(String[] args) {
        System.out.println("ThreadPool Garbage Collection Demonstration");
        System.out.println("==============================================");
        System.out.println();

        // Run both scenarios
        scenario1_StandardPool();
        System.out.println();
        scenario2_PoolWithCoreThreadTimeout();
    }

    /**
     * Scenario 1: Standard Thread Pool - Demonstrates the "Leak"
     *
     * A standard ThreadPoolExecutor with alive threads cannot be GC'd even when
     * the strong reference is nulled.
     */
    private static void scenario1_StandardPool() {
        System.out.println("=== TEST 1: Standard Pool (Potential Leak) ===");

        // Step 1: Create a standard ThreadPoolExecutor
        ThreadPoolExecutor pool = new ThreadPoolExecutor(
                POOL_SIZE,
                POOL_SIZE,
                0L,
                TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>());

        // Step 2: Wrap it in a WeakReference
        WeakReference<ExecutorService> weakRef = new WeakReference<>(pool);

        // Submit a task to ensure the thread is created and alive
        pool.execute(() -> {
            try {
                // Keep the thread alive but idle (waiting)
                Thread.sleep(Long.MAX_VALUE);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        // Ensure thread is started
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        System.out.println("[1] Pool created and wrapped in WeakReference.");
        System.out.println("    Pool state: active threads = " + pool.getActiveCount());

        // Step 3: Set the strong reference to null
        pool = null;

        // Step 4: Trigger GC and sleep
        System.out.println("[2] Pool reference nulled. Triggering GC...");
        System.gc();

        try {
            Thread.sleep(GC_SLEEP_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        // Step 5: Check if pool still exists
        ExecutorService retrievedPool = weakRef.get();
        boolean isAlive = (retrievedPool != null);

        System.out.println("[3] Result: Pool is still alive? " + (isAlive ? "YES" : "NO") + " (Expected)");
        if (isAlive) {
            System.out.println("    -> Explanation: Alive threads hold implicit references to the pool.");
        } else {
            System.out.println("    -> UNEXPECTED: Pool was collected despite alive threads!");
        }

        // Cleanup: Restore reference and shut down the pool
        if (retrievedPool != null) {
            System.out.println();
            System.out.println("... cleaning up ...");
            retrievedPool.shutdownNow();
            try {
                if (!retrievedPool.awaitTermination(2, TimeUnit.SECONDS)) {
                    System.err.println("Warning: Pool did not terminate cleanly");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            System.out.println("... cleanup complete ...");
        }
    }

    /**
     * Scenario 2: Pool with allowCoreThreadTimeOut(true) - Demonstrates the Fix
     *
     * By allowing core threads to timeout and die, the ThreadPoolExecutor can
     * be GC'd after threads terminate.
     */
    private static void scenario2_PoolWithCoreThreadTimeout() {
        System.out.println("=== TEST 2: Pool with allowCoreThreadTimeOut(true) ===");

        // Step 1: Create a ThreadPoolExecutor
        ThreadPoolExecutor pool = new ThreadPoolExecutor(
                POOL_SIZE,
                POOL_SIZE,
                KEEP_ALIVE_MS,
                TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>());

        // Step 2: Configure allowCoreThreadTimeOut
        pool.allowCoreThreadTimeOut(true);

        System.out.println("[1] Pool created with " + KEEP_ALIVE_MS + "ms keep-alive.");
        System.out.println("    allowCoreThreadTimeOut set to: true");

        // Wrap it in a WeakReference
        WeakReference<ExecutorService> weakRef = new WeakReference<>(pool);

        // Submit a task briefly to ensure thread creation, then let it finish
        pool.execute(() -> {
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        // Ensure task completes
        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        System.out.println("    Initial pool state: active threads = " + pool.getActiveCount());

        // Step 3: Set the strong reference to null
        pool = null;

        // Step 4: Wait for keep-alive time to pass (threads should die)
        System.out.println("[2] Pool reference nulled. Waiting for threads to die...");

        try {
            Thread.sleep(WAIT_TIME_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        System.out.println("[3] Threads should be dead. Triggering GC...");

        // Step 5: Trigger GC
        System.gc();

        try {
            Thread.sleep(GC_SLEEP_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        // Step 6: Check if pool was collected
        ExecutorService retrievedPool = weakRef.get();
        boolean isAlive = (retrievedPool != null);

        System.out.println("[4] Result: Pool is still alive? " + (isAlive ? "NO" : "YES") + " (Expected)");
        if (!isAlive) {
            System.out.println("    -> Explanation: Threads died, breaking the GC root chain.");
        } else {
            System.out.println("    -> UNEXPECTED: Pool was NOT collected even though threads should have died!");
            System.out.println("    -> Attempting cleanup...");
            if (retrievedPool != null) {
                retrievedPool.shutdownNow();
                try {
                    if (!retrievedPool.awaitTermination(2, TimeUnit.SECONDS)) {
                        System.err.println("Warning: Pool did not terminate cleanly");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        System.out.println();
        System.out.println("=== Demonstration Complete ===");
    }
}
