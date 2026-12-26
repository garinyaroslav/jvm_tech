package app;

public record EncryptedDocument(byte[] nonce, byte[] ciphertext) {
    public static final int NONCE_BYTES = 12;
    public static final int TAG_BYTES = 16;

    public EncryptedDocument {
        if (nonce.length != NONCE_BYTES || ciphertext.length < TAG_BYTES) {
            throw new IllegalArgumentException("Неверная длина nonce или шифротекста с тегом GCM");
        }
    }
}
