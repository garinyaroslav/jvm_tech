package app.source;

import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongFunction;

public abstract class LimitedSource {
    private final Semaphore permits;
    private final int minDelay;
    private final int maxDelay;
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicInteger active = new AtomicInteger();
    private final AtomicInteger peak = new AtomicInteger();

    protected LimitedSource(int limit, int minDelay, int maxDelay) {
        if (limit <= 0)
            throw new IllegalArgumentException("Лимит должен быть положительным");
        this.permits = new Semaphore(limit, true);
        this.minDelay = minDelay;
        this.maxDelay = maxDelay;
    }

    protected <T> T query(long id, LongFunction<T> result) throws InterruptedException {
        permits.acquire();
        try {
            int current = active.incrementAndGet();
            peak.accumulateAndGet(current, Math::max);
            calls.incrementAndGet();

            Thread.sleep(minDelay + Math.floorMod(id, maxDelay - minDelay + 1));
            return result.apply(id);
        } finally {
            active.decrementAndGet();
            permits.release();
        }
    }

    public int getCalls() {
        return calls.get();
    }

    public int getPeak() {
        return peak.get();
    }
}
