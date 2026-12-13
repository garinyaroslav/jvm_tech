package app;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

import app.model.Order;
import app.model.Product;
import app.service.Experiment;
import app.service.OrderProcessingService;
import app.statistics.OrderStatistics;

public class Main {
    public static void main(String[] args) {
        try {
            checkBasics();
            Experiment.runAll();
            System.out.println("\nВсе проверки пройдены");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Работа прервана");
            System.exit(1);
        } catch (ExecutionException e) {
            System.err.println("Ошибка рабочего потока: " + e.getCause());
            System.exit(1);
        } catch (IllegalArgumentException | IllegalStateException e) {
            System.err.println("Ошибка: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void checkBasics() throws InterruptedException, ExecutionException {
        Product product = new Product(1, "Товар", 3);
        check(!product.reserve(0), "Нулевое количество недопустимо");
        check(product.reserve(2), "Резервирование товара");
        check(!product.reserve(2) && product.getStock() == 1, "Защита остатка");

        try {
            new Order(1, 1, 0, 10);
            throw new IllegalStateException("Некорректный заказ принят");
        } catch (IllegalArgumentException expected) {
        }

        System.out.println("Входные данные и резервирование: OK");

        OrderProcessingService service = new OrderProcessingService();
        List<Order> orders = List.of(new Order(1, 1, 1, 10));

        try {
            service.processWithQueue(orders, Map.of(),
                    new OrderStatistics(), 2);
            throw new IllegalStateException("Ожидалась ExecutionException");
        } catch (ExecutionException e) {
            check(e.getCause() instanceof IllegalArgumentException, "Причина ошибки");
        }

        Thread.currentThread().interrupt();
        try {
            service.processWithExecutor(orders, Map.of(1L, product),
                    new OrderStatistics(), 2);
            throw new IllegalStateException("Ожидалась InterruptedException");
        } catch (InterruptedException expected) {
            check(Thread.currentThread().isInterrupted(), "Флаг прерывания");
        } finally {
            Thread.interrupted();
        }
        System.out.println("Исключения и прерывания: OK");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
