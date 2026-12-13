package app.model;

public record ProcessingResult(long orderId, boolean accepted, double revenue) {
}
