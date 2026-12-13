package app.generator;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;

import app.model.Order;
import app.model.ProcessingResult;
import app.model.Product;
import app.statistics.OrderStatistics;

public class OrderConsumer implements Callable<List<ProcessingResult>> {
    private final BlockingQueue<QueueMessage> queue;
    private final Map<Long, Product> products;
    private final OrderStatistics statistics;

    public OrderConsumer(BlockingQueue<QueueMessage> queue, Map<Long, Product> products,
            OrderStatistics statistics) {
        this.queue = queue;
        this.products = products;
        this.statistics = statistics;
    }

    @Override
    public List<ProcessingResult> call() throws InterruptedException {
        List<ProcessingResult> results = new ArrayList<>();
        while (true) {
            QueueMessage message = queue.take();
            if (message == QueueMessage.Stop.INSTANCE) {
                return results;
            }
            Order order = ((QueueMessage.Work) message).order();
            results.add(new OrderProcessor(order, products.get(order.productId()), statistics).call());
        }
    }
}
