package app.aggregator;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import app.cache.ProductCache;
import app.model.ProductDescription;
import app.model.ProductInfo;
import app.model.ProductPrice;
import app.model.ProductRequest;
import app.source.CatalogService;
import app.source.PriceService;
import app.source.StockService;

public class ProductAggregator {
    public record Result(ProductInfo info, boolean cacheHit) {
    }

    private final CatalogService catalog;
    private final PriceService prices;
    private final StockService stock;
    private final ExecutorService executor;
    private final ProductCache cache;
    private final long timeoutNanos;

    public ProductAggregator(CatalogService catalog, PriceService prices, StockService stock, ExecutorService executor,
            ProductCache cache, Duration timeout) {
        this.catalog = catalog;
        this.prices = prices;
        this.stock = stock;
        this.executor = executor;
        this.cache = cache;
        this.timeoutNanos = timeout.toNanos();
    }

    public Result aggregate(ProductRequest request)
            throws InterruptedException, ExecutionException, TimeoutException {
        long id = request.productId();
        if (cache != null) {
            var cached = cache.get(id);
            if (cached.isPresent())
                return new Result(cached.get(), true);
        }

        long deadline = System.nanoTime() + timeoutNanos;
        ProductInfo info;
        if (executor == null) {
            ProductDescription description = catalog.getProduct(id);
            checkDeadline(deadline);
            ProductPrice price = prices.getPrice(id);
            checkDeadline(deadline);
            int available = stock.getStock(id);
            checkDeadline(deadline);
            info = new ProductInfo(id, description.name(), price.value(), available);
        } else {
            info = aggregateParallel(id, deadline);
        }

        if (cache != null)
            cache.put(info);
        return new Result(info, false);
    }

    private ProductInfo aggregateParallel(long id, long deadline)
            throws InterruptedException, ExecutionException, TimeoutException {
        List<Future<?>> tasks = new ArrayList<>(3);

        try {
            Future<ProductDescription> nameFuture = executor.submit(() -> catalog.getProduct(id));
            tasks.add(nameFuture);
            Future<ProductPrice> priceFuture = executor.submit(() -> prices.getPrice(id));
            tasks.add(priceFuture);
            Future<Integer> stockFuture = executor.submit(() -> stock.getStock(id));
            tasks.add(stockFuture);

            return new ProductInfo(id, await(nameFuture, deadline).name(), await(priceFuture, deadline).value(),
                    await(stockFuture, deadline));
        } finally {
            for (Future<?> task : tasks) {
                if (!task.isDone())
                    task.cancel(true);
            }
        }
    }

    private static <T> T await(Future<T> future, long deadline)
            throws InterruptedException, ExecutionException, TimeoutException {
        return future.get(checkDeadline(deadline), TimeUnit.NANOSECONDS);
    }

    private static long checkDeadline(long deadline) throws TimeoutException {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0)
            throw new TimeoutException("Таймаут запроса");
        return remaining;
    }
}
