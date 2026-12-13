package app.model;

public record Order(long id, long productId, int quantity, double unitPrice) {
    public Order {
        if (id <= 0 || productId <= 0 || quantity <= 0
                || !Double.isFinite(unitPrice) || unitPrice <= 0
                || !Double.isFinite(quantity * unitPrice)) {
            throw new IllegalArgumentException("Некорректные данные заказа");
        }
    }

    public double totalPrice() {
        return quantity * unitPrice;
    }
}
