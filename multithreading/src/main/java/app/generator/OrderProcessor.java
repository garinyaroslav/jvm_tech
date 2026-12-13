package app.generator;

import java.util.concurrent.Callable;

import app.model.Order;
import app.model.ProcessingResult;
import app.model.Product;
import app.statistics.OrderStatistics;

public class OrderProcessor implements Callable<ProcessingResult> {
    private final Order order;
    private final Product product;
    private final OrderStatistics statistics;

    public OrderProcessor(Order order, Product product, OrderStatistics statistics) {
        if (product == null || order.productId() != product.getId()) {
            throw new IllegalArgumentException("Товар заказа не найден");
        }
        this.order = order;
        this.product = product;
        this.statistics = statistics;
    }

    @Override
    public ProcessingResult call() {
        boolean accepted = product.reserve(order.quantity());
        if (accepted) {
            statistics.add(order);
        }
        return new ProcessingResult(order.id(), accepted, accepted ? order.totalPrice() : 0.0);
    }
}
