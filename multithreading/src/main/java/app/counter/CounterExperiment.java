package app.counter;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

public class CounterExperiment {
    public record Result(int expected, int actual, double millis) {
    }

    public static Result run(Counter counter, int workers, int increments)
            throws InterruptedException, ExecutionException {
        int expected = Math.multiplyExact(workers, increments);
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        CountDownLatch ready = new CountDownLatch(workers);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Void>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < workers; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    for (int j = 0; j < increments; j++) {
                        if ((j & 4095) == 0 && Thread.currentThread().isInterrupted()) {
                            throw new InterruptedException("Эксперимент прерван");
                        }
                        counter.increment();
                    }
                    return null;
                }));
            }

            ready.await();
            long begin = System.nanoTime();
            start.countDown();

            for (Future<Void> future : futures) {
                future.get();
            }

            double millis = (System.nanoTime() - begin) / 1_000_000.0;
            pool.shutdown();
            if (!pool.awaitTermination(1, TimeUnit.MINUTES)) {
                throw new IllegalStateException("Пул счётчика не завершился");
            }

            return new Result(expected, counter.getValue(), millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        } finally {
            if (!pool.isTerminated()) {
                futures.forEach(future -> future.cancel(true));
                pool.shutdownNow();
            }
        }
    }
}
