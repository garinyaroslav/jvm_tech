package app.statistics;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import app.model.Order;

public class OrderStatistics {
    private final ConcurrentHashMap<Long, Long> quantities = new ConcurrentHashMap<>();

    public void add(Order order) {
        quantities.merge(order.productId(), (long) order.quantity(), Long::sum);
    }

    public Map<Long, Long> snapshot() {
        return Map.copyOf(quantities);
    }
}
