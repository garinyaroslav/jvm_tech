package app;

public class Demo {
    public static void main(String[] args) {
        Calculator calculator = new CalculatorImpl();
        System.out.println("Прямой вызов: getSquare(5) = " + calculator.getSquare(5));

        Calculator loggedCalculator = LoggingProxy.createProxy(calculator);

        System.out.println("getSquare(6) = " + loggedCalculator.getSquare(6));
        System.out.println("getSum(5, 7) = " + loggedCalculator.getSum(5, 7));
        System.out.println("getSum(5, 7, 9) = " + loggedCalculator.getSum(5, 7, 9));
        System.out.println("getMultiplication(6, 7) = " + loggedCalculator.getMultiplication(6, 7));
        System.out.println("getDivision(12, 3) = " + loggedCalculator.getDivision(12, 3));

        try {
            loggedCalculator.getDivision(12, 0);
        } catch (ArithmeticException e) {
            System.out.println("Получено исходное исключение: "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }
}
