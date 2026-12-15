package app.source;

import app.model.ProductDescription;

public class CatalogService extends LimitedSource {
    public CatalogService(int limit) {
        super(limit, 1, 2);
    }

    public ProductDescription getProduct(long id) throws InterruptedException {
        return query(id, n -> new ProductDescription(n, "Товар " + n));
    }
}
