package app.model;

public record ProductRequest(long productId) {
    public ProductRequest {
        if (productId <= 0) {
            throw new IllegalArgumentException("Идентификатор товара должен быть положительным");
        }
    }
}
