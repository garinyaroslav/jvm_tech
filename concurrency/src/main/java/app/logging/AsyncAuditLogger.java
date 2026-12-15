package app.logging;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public class AsyncAuditLogger implements AutoCloseable {
    private static final AuditEvent STOP = new AuditEvent(-1, Instant.EPOCH, "STOP", "");
    private final BlockingQueue<AuditEvent> queue = new ArrayBlockingQueue<>(1000);
    private final AtomicLong written = new AtomicLong();
    private final BufferedWriter writer;
    private final Thread consumer;
    private volatile Throwable failure;

    public AsyncAuditLogger(Path path) throws IOException {
        writer = Files.newBufferedWriter(path);
        consumer = Thread.ofPlatform().name("audit-logger").start(this::consume);
    }

    public void log(AuditEvent event) throws InterruptedException {
        while (true) {
            checkFailure();
            if (queue.offer(event, 100, TimeUnit.MILLISECONDS))
                return;
        }
    }

    private void consume() {
        try (writer) {
            while (true) {
                AuditEvent event = queue.take();
                if (event == STOP)
                    break;
                writer.write(event.time() + " | request=" + event.requestId() + " | " + event.status() + " | "
                        + event.details());
                writer.newLine();
                written.incrementAndGet();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            failure = e;
        } catch (IOException e) {
            failure = e;
        }
    }

    public long getWritten() {
        return written.get();
    }

    private void checkFailure() {
        if (failure != null)
            throw new IllegalStateException("Ошибка аудита", failure);
    }

    @Override
    public void close() throws InterruptedException {
        boolean interrupted = false;
        try {
            while (true) {
                try {
                    log(STOP);
                    break;
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        } finally {
            while (consumer.isAlive()) {
                try {
                    consumer.join();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            if (interrupted)
                Thread.currentThread().interrupt();
        }
        checkFailure();
        if (interrupted)
            throw new InterruptedException("Закрытие аудита прервано");
    }
}
