package app;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;

import app.aggregator.ProductAggregator;
import app.cache.ProductCache;
import app.logging.AsyncAuditLogger;
import app.model.ProductDescription;
import app.model.ProductInfo;
import app.model.ProductRequest;
import app.service.CpuExperiment;
import app.service.RequestProcessingService;
import app.service.RequestProcessingService.Metrics;
import app.service.RequestProcessingService.Mode;
import app.source.CatalogService;
import app.source.PriceService;
import app.source.StockService;

public class Main {
    private static final int[] COUNTS = { 100, 500, 1000, 5000 };
    private static final int[] LIMITS = { 5, 20 };

    public static void main(String[] args) {
        try {
            checkTimeoutAndCache();
            AsyncAuditLogger audit = new AsyncAuditLogger(Path.of("audit.log"));
            long expectedAudit = 0;
            try (audit) {
                System.out.println("\nсравнение IO-bound");
                for (int limit : LIMITS) {
                    System.out.println("\nЛимит обращений к каждому источнику: " + limit);
                    for (int count : COUNTS) {
                        List<ProductRequest> input = IntStream.rangeClosed(1, count).mapToObj(ProductRequest::new)
                                .toList();

                        System.out.println("\nКоличество запросов: " + count);
                        for (Mode mode : Mode.values()) {
                            Metrics result;
                            try (var service = new RequestProcessingService(mode, limit, false, audit)) {
                                result = service.run(input, count);
                            }

                            verify(result, count, limit, false);
                            expectedAudit += count;
                            printMetrics(mode.name(), result);
                        }
                    }
                }

                System.out.println("\nкэш: 1000 запросов, 100 товаров, TTL 30 секунд");

                List<ProductRequest> repeated = IntStream.range(0, 1000)
                        .mapToObj(i -> new ProductRequest(i % 100 + 1)).toList();

                for (boolean useCache : new boolean[] { false, true }) {
                    Metrics result;
                    try (var service = new RequestProcessingService(Mode.VIRTUAL, 20, useCache, audit)) {
                        result = service.run(repeated, 100);
                    }
                    verify(result, repeated.size(), 20, useCache);
                    check(result.cacheHits() == (useCache ? 900 : 0), "Неверное число попаданий в кэш");
                    expectedAudit += repeated.size();
                    printMetrics(useCache ? "С кэшем" : "Без кэша", result);
                }

                System.out.println("\ncpu-bound: 100 задач, массив из 200 000 чисел");
                CpuExperiment.Result cpu = CpuExperiment.compare();

                System.out.printf(Locale.ROOT, "Платформенные потоки: %.3f мс%n", cpu.platformMs());
                System.out.printf(Locale.ROOT, "Виртуальные потоки: %.3f мс%n", cpu.virtualMs());
                System.out.println("Контрольная сумма: " + cpu.checksum());
            }

            check(audit.getWritten() == expectedAudit, "Не все события аудита обработаны");
            System.out.println("\nСобытий записано в audit.log: " + audit.getWritten());
            System.out.println("Все проверки пройдены.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Выполнение прервано.");
            System.exit(1);
        } catch (Exception e) {
            System.err.println("Ошибка: " + e);
            System.exit(1);
        }
    }

    private static void printMetrics(String mode, Metrics m) {
        System.out.printf(Locale.ROOT,
                "%s | Успешно: %d | Ошибок: %d | Время: %.3f мс | Средний ответ: %.3f мс" + " | Запросов/с: %.2f%n",
                mode, m.success(), m.errors(), m.totalMs(), m.averageMs(), m.throughput());
        System.out.printf("  Вызовы: каталог=%d, цены=%d, склад=%d | Кэш: %d | Пик обращений: %d%n",
                m.catalogCalls(), m.priceCalls(), m.stockCalls(), m.cacheHits(), m.maxConcurrent());
    }

    private static void verify(Metrics m, int count, int limit, boolean cache) {
        check(m.success() == count && m.errors() == 0, "Потеря запросов или ошибка");
        check(m.maxConcurrent() <= limit, "Превышен лимит Semaphore");
        int expectedCalls = count - m.cacheHits();
        check(m.catalogCalls() == expectedCalls && m.priceCalls() == expectedCalls
                && m.stockCalls() == expectedCalls, "Неверное число обращений к источникам");
        if (!cache)
            check(m.cacheHits() == 0, "Кэш должен быть отключён");
    }

    private static void checkTimeoutAndCache() throws InterruptedException, ExecutionException {
        AtomicLong clock = new AtomicLong();
        ProductCache cache = new ProductCache(Duration.ofSeconds(30), clock::get);
        ProductInfo info = new ProductInfo(1, "Товар 1", 101, 1);
        cache.put(info);
        check(cache.get(1).orElseThrow().equals(info), "Кэш не возвращает запись");
        clock.set(Duration.ofSeconds(30).toNanos());
        check(cache.get(1).isEmpty(), "TTL не работает");

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var timed = new ProductAggregator(new CatalogService(5), new PriceService(5), new StockService(5), executor,
                    null, Duration.ofNanos(1));
            try {
                timed.aggregate(new ProductRequest(1));
                throw new IllegalStateException("Ожидался таймаут");
            } catch (TimeoutException expected) {
                System.out.println("Таймаут и отмена задач: OK");
            }

            CatalogService failingCatalog = new CatalogService(5) {
                @Override
                public ProductDescription getProduct(long id) {
                    throw new IllegalStateException("Имитация ошибки каталога");
                }
            };
            var failing = new ProductAggregator(failingCatalog, new PriceService(5),
                    new StockService(5), executor, null, Duration.ofSeconds(2));
            try {
                failing.aggregate(new ProductRequest(1));
                throw new IllegalStateException("Ожидалась ошибка источника");
            } catch (ExecutionException expected) {
                check(expected.getCause() instanceof IllegalStateException, "Потеря причины ошибки");
                System.out.println("Обработка ExecutionException: OK");
            } catch (TimeoutException e) {
                throw new IllegalStateException("Неожиданный таймаут", e);
            }
        }
        Thread.currentThread().interrupt();
        try {
            new CatalogService(5).getProduct(1);
            throw new IllegalStateException("Ожидалось прерывание");
        } catch (InterruptedException expected) {
            Thread.interrupted();
            System.out.println("Обработка InterruptedException: OK");
        }
        System.out.println("Истечение TTL: OK");
    }

    private static void check(boolean condition, String message) {
        if (!condition)
            throw new IllegalStateException(message);
    }
}
