package app.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class CpuExperiment {
    public record Result(double platformMs, double virtualMs, long checksum) {
    }

    private static long calculateChecksum(int[] values) {
        long checksum = 0;
        for (int value : values)
            checksum = checksum * 31 + value;
        return checksum;
    }

    public static Result compare() throws InterruptedException, ExecutionException {
        int[] values = new Random(42).ints(200_000).toArray();
        long expected = calculateChecksum(values);

        for (int i = 0; i < 10; i++)
            calculateChecksum(values);
        int tasks = 100;
        double platform;
        double virtual;

        try (ExecutorService executor = Executors.newFixedThreadPool(
                Runtime.getRuntime().availableProcessors())) {
            platform = measure(executor, tasks, values, expected);
        }

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            virtual = measure(executor, tasks, values, expected);
        }
        return new Result(platform, virtual, expected);
    }

    private static double measure(ExecutorService executor, int tasks, int[] values, long expected)
            throws InterruptedException, ExecutionException {
        List<Future<Long>> futures = new ArrayList<>();
        long start = System.nanoTime();
        try {
            for (int i = 0; i < tasks; i++) {
                futures.add(executor.submit(() -> calculateChecksum(values)));
            }
            for (Future<Long> future : futures) {
                if (future.get() != expected)
                    throw new IllegalStateException("Неверная контрольная сумма");
            }
            return (System.nanoTime() - start) / 1_000_000.0;
        } finally {
            for (Future<?> future : futures) {
                if (!future.isDone())
                    future.cancel(true);
            }
        }
    }
}
