package app.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

import app.aggregator.ProductAggregator;
import app.cache.ProductCache;
import app.logging.AsyncAuditLogger;
import app.logging.AuditEvent;
import app.model.ProductInfo;
import app.model.ProductRequest;
import app.source.CatalogService;
import app.source.PriceService;
import app.source.StockService;

public class RequestProcessingService implements AutoCloseable {
    public enum Mode {
        SEQUENTIAL, PLATFORM, VIRTUAL
    }

    public record Metrics(int success, int errors, int cacheHits, double totalMs, double averageMs,
            int catalogCalls, int priceCalls, int stockCalls, int maxConcurrent) {
        public double throughput() {
            return (success + errors) * 1000.0 / totalMs;
        }
    }

    private record Outcome(boolean success, boolean hit, double responseMs) {
    }

    private static final AtomicLong REQUEST_IDS = new AtomicLong();
    private static final int PLATFORM_THREADS = 64;

    private final Mode mode;
    private final CatalogService catalog;
    private final PriceService prices;
    private final StockService stock;
    private final AsyncAuditLogger logger;
    private final ProductAggregator aggregator;
    private final ExecutorService requests;
    private final ExecutorService sources;

    public RequestProcessingService(Mode mode, int limit, boolean useCache, AsyncAuditLogger logger) {
        this.mode = mode;
        this.logger = logger;
        catalog = new CatalogService(limit);
        prices = new PriceService(limit);
        stock = new StockService(limit);

        requests = createExecutor(mode);
        sources = createExecutor(mode);
        ProductCache cache = useCache ? new ProductCache(Duration.ofSeconds(30)) : null;
        aggregator = new ProductAggregator(catalog, prices, stock, sources, cache, Duration.ofSeconds(30));
    }

    private static ExecutorService createExecutor(Mode mode) {
        return switch (mode) {
            case SEQUENTIAL -> null;
            case PLATFORM -> Executors.newFixedThreadPool(PLATFORM_THREADS);
            case VIRTUAL -> Executors.newVirtualThreadPerTaskExecutor();
        };
    }

    public Metrics run(List<ProductRequest> input, int waveSize) throws InterruptedException, ExecutionException {
        if (input.isEmpty() || waveSize <= 0)
            throw new IllegalArgumentException("Пустая серия");
        long start = System.nanoTime();
        List<Outcome> results = new ArrayList<>(input.size());

        for (int from = 0; from < input.size(); from += waveSize) {
            int to = Math.min(input.size(), from + waveSize);
            long submitted = System.nanoTime();
            if (requests == null) {
                for (ProductRequest request : input.subList(from, to)) {
                    results.add(handle(request, submitted));
                }
            } else {
                List<Future<Outcome>> futures = new ArrayList<>(to - from);
                try {
                    for (ProductRequest request : input.subList(from, to)) {
                        futures.add(requests.submit(() -> handle(request, submitted)));
                    }
                    for (Future<Outcome> future : futures)
                        results.add(future.get());
                } finally {
                    for (Future<?> future : futures) {
                        if (!future.isDone())
                            future.cancel(true);
                    }
                }
            }
        }

        double totalMs = (System.nanoTime() - start) / 1_000_000.0;
        int success = 0;
        int hits = 0;
        double responseSum = 0;
        for (Outcome result : results) {
            if (result.success())
                success++;
            if (result.hit())
                hits++;
            responseSum += result.responseMs();
        }
        return new Metrics(success, results.size() - success, hits, totalMs,
                responseSum / results.size(), catalog.getCalls(), prices.getCalls(), stock.getCalls(),
                Math.max(catalog.getPeak(), Math.max(prices.getPeak(), stock.getPeak())));
    }

    private Outcome handle(ProductRequest request, long submitted) throws InterruptedException {
        long requestId = REQUEST_IDS.incrementAndGet();
        try {
            ProductAggregator.Result result = aggregator.aggregate(request);
            ProductInfo info = result.info();
            long id = request.productId();

            if (info.productId() != id || !info.name().equals("Товар " + id) || info.price() != 100.0 + id % 900
                    || info.availableStock() != id % 100) {
                throw new IllegalStateException("Неверные данные товара " + id);
            }
            logger.log(new AuditEvent(requestId, Instant.now(), "OK",
                    mode + " product=" + id + (result.cacheHit() ? " cache=hit" : " cache=miss")));
            return new Outcome(true, result.cacheHit(), elapsed(submitted));
        } catch (TimeoutException | ExecutionException e) {
            logger.log(new AuditEvent(requestId, Instant.now(), "ERROR",
                    mode + " product=" + request.productId() + " " + e));
            return new Outcome(false, false, elapsed(submitted));
        }
    }

    private static double elapsed(long start) {
        return (System.nanoTime() - start) / 1_000_000.0;
    }

    @Override
    public void close() {
        if (requests != null)
            requests.close();
        if (sources != null)
            sources.close();
    }
}
