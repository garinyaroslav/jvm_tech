package app.source;

public class StockService extends LimitedSource {
    public StockService(int limit) {
        super(limit, 3, 4);
    }

    public int getStock(long id) throws InterruptedException {
        return query(id, n -> (int) (n % 100));
    }
}
