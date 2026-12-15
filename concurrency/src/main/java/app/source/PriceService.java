package app.source;

import app.model.ProductPrice;

public class PriceService extends LimitedSource {
    public PriceService(int limit) {
        super(limit, 2, 3);
    }

    public ProductPrice getPrice(long id) throws InterruptedException {
        return query(id, n -> new ProductPrice(n, 100.0 + n % 900));
    }
}
