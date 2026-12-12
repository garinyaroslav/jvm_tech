package app;

public class CalculatorImpl implements Calculator {
    @Override
    @Log
    public int getSquare(int number) {
        return number * number;
    }

    @Override
    public int getSum(int first, int second) {
        return first + second;
    }

    @Override
    @Log
    public int getSum(int first, int second, int third) {
        return first + second + third;
    }

    @Override
    @Log
    public int getMultiplication(int first, int second) {
        return first * second;
    }

    @Override
    @Log
    public int getDivision(int dividend, int divisor) {
        return dividend / divisor;
    }
}
