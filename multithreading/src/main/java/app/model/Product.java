package app.model;

import java.util.Objects;

public class Product {
    private final long id;
    private final String name;
    private int stock;

    public Product(long id, String name, int stock) {
        if (id <= 0 || stock < 0) {
            throw new IllegalArgumentException("Некорректные данные товара");
        }
        this.id = id;
        this.name = Objects.requireNonNull(name);
        this.stock = stock;
    }

    public long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public synchronized boolean reserve(int quantity) {
        if (quantity <= 0 || stock < quantity) {
            return false;
        }
        stock -= quantity;
        return true;
    }

    public synchronized int getStock() {
        return stock;
    }
}
