package app.service;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;

import app.counter.AtomicCounter;
import app.counter.BrokenCounter;
import app.counter.Counter;
import app.counter.CounterExperiment;
import app.counter.SynchronizedCounter;
import app.counter.VolatileCounter;
import app.generator.OrderGenerator;
import app.model.Order;
import app.model.ProcessingResult;
import app.model.Product;
import app.statistics.OrderStatistics;

public class Experiment {
    public enum Mode {
        SEQUENTIAL, EXECUTOR, QUEUE
    }

    public record Summary(int received, int accepted, int rejected, long reserved,
            long remaining, double revenue, double millis) {
    }

    private static final int[] THREADS = { 1, 2, 4, 8 };
    private static final int[] VOLUMES = { 10_000, 50_000, 100_000 };
    private static final int REPEATS = 5;
    private static final int INCREMENTS = 100_000;
    private static final long SEED = 42L;

    public static Map<Long, Integer> initialStock(List<Order> orders) {
        Map<Long, Integer> demand = new HashMap<>();
        for (Order order : orders) {
            demand.merge(order.productId(), order.quantity(), Math::addExact);
        }
        Map<Long, Integer> stock = new HashMap<>();
        demand.forEach((id, quantity) -> stock.put(id, (int) (quantity * 3L / 5)));
        return Map.copyOf(stock);
    }

    public static Summary runOrders(List<Order> orders, Map<Long, Integer> initialStock, Mode mode, int workers)
            throws InterruptedException, ExecutionException {
        Map<Long, Product> mutableProducts = new HashMap<>();
        initialStock.forEach((id, stock) -> mutableProducts.put(id, new Product(id, "Товар " + id, stock)));
        Map<Long, Product> products = Map.copyOf(mutableProducts);
        OrderStatistics statistics = new OrderStatistics();
        OrderProcessingService service = new OrderProcessingService();

        long begin = System.nanoTime();
        List<ProcessingResult> results = switch (mode) {
            case SEQUENTIAL -> service.processSequential(orders, products, statistics);
            case EXECUTOR -> service.processWithExecutor(orders, products, statistics, workers);
            case QUEUE -> service.processWithQueue(orders, products, statistics, workers);
        };
        double millis = (System.nanoTime() - begin) / 1_000_000.0;

        Map<Long, Order> byId = new HashMap<>();
        for (Order order : orders) {
            check(byId.put(order.id(), order) == null, "Дублирующийся id заказа");
        }
        Map<Long, Long> expectedStatistics = new HashMap<>();
        int accepted = 0;
        double revenue = 0.0;
        for (ProcessingResult result : results) {
            Order order = byId.remove(result.orderId());
            check(order != null, "Неизвестный или повторный результат");
            if (result.accepted()) {
                accepted++;
                expectedStatistics.merge(order.productId(), (long) order.quantity(), Long::sum);
                check(Double.compare(order.totalPrice(), result.revenue()) == 0,
                        "Неверная стоимость принятого заказа");
                revenue += result.revenue();
            } else {
                check(result.revenue() == 0.0, "Отклонённый заказ не должен приносить выручку");
            }
        }
        int rejected = results.size() - accepted;
        check(byId.isEmpty() && accepted + rejected == orders.size(), "Потеря заказов");
        check(statistics.snapshot().equals(expectedStatistics), "Несоответствие статистики");

        long reserved = 0;
        long remaining = 0;
        for (Map.Entry<Long, Product> entry : products.entrySet()) {
            long id = entry.getKey();
            int stock = entry.getValue().getStock();
            long quantity = expectedStatistics.getOrDefault(id, 0L);
            check(stock >= 0, "Отрицательный остаток");
            check(initialStock.get(id) - stock == quantity, "Неверное резервирование");
            reserved += quantity;
            remaining += stock;
        }
        return new Summary(orders.size(), accepted, rejected, reserved, remaining, revenue, millis);
    }

    public static void runAll() throws InterruptedException, ExecutionException {
        Map<String, Supplier<Counter>> counters = new LinkedHashMap<>();
        counters.put("broken", BrokenCounter::new);
        counters.put("volatile", VolatileCounter::new);
        counters.put("synchronized", SynchronizedCounter::new);
        counters.put("atomic", AtomicCounter::new);

        // warmup
        for (Supplier<Counter> counter : counters.values()) {
            CounterExperiment.run(counter.get(), 4, 10_000);
        }
        List<Order> warmup = new OrderGenerator().generate(10_000, SEED);
        for (Mode mode : Mode.values()) {
            runOrders(warmup, initialStock(warmup), mode, 4);
        }

        for (int workers : THREADS) {
            System.out.println("\nКоличество потоков: " + workers);

            for (int repeat = 1; repeat <= REPEATS; repeat++) {
                System.out.println("\nЭксперимент № " + repeat);

                for (var entry : counters.entrySet()) {
                    var result = CounterExperiment.run(
                            entry.getValue().get(), workers, INCREMENTS);

                    if (entry.getKey().equals("synchronized")
                            || entry.getKey().equals("atomic")) {
                        check(result.actual() == result.expected(),
                                "Потеря атомарных инкрементов");
                    }

                    System.out.printf("%-12s | Ожидалось: %d | Получено: %d | " + "Потеряно: %d | Время: %.3f мс%n",
                            entry.getKey(), result.expected(), result.actual(), result.expected() - result.actual(),
                            result.millis());
                }
            }
        }

        System.out.println("\nОбработка заказов");

        for (int size : VOLUMES) {
            List<Order> orders = new OrderGenerator().generate(size, SEED);
            Map<Long, Integer> stock = initialStock(orders);

            System.out.println("\nКоличество заказов: " + size);

            for (int workers : THREADS) {
                System.out.println("\nКоличество потоков: " + workers);

                for (int repeat = 1; repeat <= REPEATS; repeat++) {
                    System.out.println("\nЭксперимент № " + repeat);

                    for (Mode mode : Mode.values()) {
                        if (mode == Mode.SEQUENTIAL && workers != 1)
                            continue;

                        Summary result = runOrders(orders, stock, mode, workers);

                        System.out.println("Режим: " + mode);
                        System.out.println("Принято: " + result.accepted());
                        System.out.println("Отклонено: " + result.rejected());
                        System.out.println("Зарезервировано: " + result.reserved());
                        System.out.println("Остаток: " + result.remaining());
                        System.out.printf("Выручка: %.2f%n", result.revenue());
                        System.out.printf("Время: %.3f мс%n\n", result.millis());
                    }
                }
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition)
            throw new IllegalStateException(message);
    }
}
