package app.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import app.generator.OrderConsumer;
import app.generator.OrderProcessor;
import app.generator.QueueMessage;
import app.model.Order;
import app.model.ProcessingResult;
import app.model.Product;
import app.statistics.OrderStatistics;

public class OrderProcessingService {
    private static final int QUEUE_CAPACITY = 100;

    public List<ProcessingResult> processSequential(List<Order> orders, Map<Long, Product> products,
            OrderStatistics statistics) throws InterruptedException {
        List<ProcessingResult> results = new ArrayList<>(orders.size());

        for (Order order : orders) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Последовательная обработка прервана");
            }
            results.add(new OrderProcessor(order, products.get(order.productId()), statistics).call());
        }

        return results;
    }

    public List<ProcessingResult> processWithExecutor(List<Order> orders, Map<Long, Product> products,
            OrderStatistics statistics, int workers) throws InterruptedException, ExecutionException {
        ExecutorService executor = Executors.newFixedThreadPool(workers);
        List<Future<ProcessingResult>> futures = new ArrayList<>(orders.size());

        try {
            for (Order order : orders) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException("Постановка заказов прервана");
                }
                futures.add(executor.submit(new OrderProcessor(order, products.get(order.productId()), statistics)));
            }
            List<ProcessingResult> results = new ArrayList<>(orders.size());
            for (Future<ProcessingResult> future : futures) {
                results.add(future.get());
            }
            finish(executor);
            return results;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        } finally {
            if (!executor.isTerminated()) {
                futures.forEach(future -> future.cancel(true));
                executor.shutdownNow();
            }
        }
    }

    public List<ProcessingResult> processWithQueue(List<Order> orders, Map<Long, Product> products,
            OrderStatistics statistics, int workers) throws InterruptedException, ExecutionException {
        if (workers <= 0) {
            throw new IllegalArgumentException("Количество потребителей должно быть положительным");
        }
        BlockingQueue<QueueMessage> queue = new ArrayBlockingQueue<>(QUEUE_CAPACITY);
        ExecutorService executor = Executors.newFixedThreadPool(workers + 1);

        CompletionService<List<ProcessingResult>> completion = new ExecutorCompletionService<>(executor);
        List<Future<List<ProcessingResult>>> tasks = new ArrayList<>();

        try {
            for (int i = 0; i < workers; i++) {
                tasks.add(completion.submit(new OrderConsumer(queue, products, statistics)));
            }
            tasks.add(completion.submit(() -> {
                for (Order order : orders) {
                    queue.put(new QueueMessage.Work(order));
                }
                for (int i = 0; i < workers; i++) {
                    queue.put(QueueMessage.Stop.INSTANCE);
                }
                return List.of();
            }));

            List<ProcessingResult> results = new ArrayList<>(orders.size());
            for (int i = 0; i < workers + 1; i++) {
                results.addAll(completion.take().get());
            }

            finish(executor);
            return results;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        } finally {
            if (!executor.isTerminated()) {
                tasks.forEach(task -> task.cancel(true));
                executor.shutdownNow();
            }
        }
    }

    private static void finish(ExecutorService executor) throws InterruptedException {
        executor.shutdown();
        if (!executor.awaitTermination(1, TimeUnit.MINUTES)) {
            throw new IllegalStateException("Не удалось завершить пул потоков");
        }
    }
}
