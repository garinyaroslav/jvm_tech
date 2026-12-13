package app.generator;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import app.model.Order;

public class OrderGenerator {
    public List<Order> generate(int count, long seed) {
        if (count <= 0) {
            throw new IllegalArgumentException("Количество заказов должно быть положительным");
        }
        Random random = new Random(seed);
        List<Order> orders = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            orders.add(new Order(i, random.nextLong(1, 4),
                    random.nextInt(1, 4), random.nextInt(10_000, 200_001) / 100.0));
        }
        return List.copyOf(orders);
    }
}
