package app.counter;

public class VolatileCounter implements Counter {
    private volatile int value;

    public void increment() {
        value++;
    }

    public int getValue() {
        return value;
    }
}
