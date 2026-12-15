package app.cache;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

import app.model.ProductInfo;

public class ProductCache {
    private record Entry(ProductInfo value, long createdAt) {
    }

    private final ConcurrentHashMap<Long, Entry> data = new ConcurrentHashMap<>();
    private final long ttlNanos;
    private final LongSupplier nanoTime;

    public ProductCache(Duration ttl) {
        this(ttl, System::nanoTime);
    }

    public ProductCache(Duration ttl, LongSupplier nanoTime) {
        if (ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("TTL должен быть положительным");
        }
        this.ttlNanos = ttl.toNanos();
        this.nanoTime = nanoTime;
    }

    public Optional<ProductInfo> get(long id) {
        Entry entry = data.get(id);
        if (entry == null)
            return Optional.empty();

        if (nanoTime.getAsLong() - entry.createdAt() >= ttlNanos) {
            data.remove(id, entry);
            return Optional.empty();
        }
        return Optional.of(entry.value());
    }

    public void put(ProductInfo info) {
        data.put(info.productId(), new Entry(info, nanoTime.getAsLong()));
    }
}
