package app.generator;

import app.model.Order;

public sealed interface QueueMessage permits QueueMessage.Work, QueueMessage.Stop {
    record Work(Order order) implements QueueMessage {
    }

    enum Stop implements QueueMessage {
        INSTANCE
    }
}
