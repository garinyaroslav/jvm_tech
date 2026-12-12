package app;

import java.lang.reflect.Proxy;
import java.util.Objects;

public final class LoggingProxy {
    private LoggingProxy() {
    }

    public static <T> T createProxy(T target) {
        Objects.requireNonNull(target, "Целевой объект не должен быть null");

        Class<?> targetClass = target.getClass();
        Class<?>[] interfaces = targetClass.getInterfaces();
        if (interfaces.length == 0) {
            throw new IllegalArgumentException("Целевой класс должен реализовывать интерфейс");
        }

        return (T) Proxy.newProxyInstance(
                targetClass.getClassLoader(),
                interfaces,
                new LoggingInvocationHandler(target));
    }
}
