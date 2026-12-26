package app;

import java.security.KeyPair;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;
import javax.crypto.SecretKey;

public class PerformanceExperiment {
    private static final int[] SIZES = { 1024, 1_048_576, 10_485_760 };
    private static final int WARMUP = 5;
    private static final int OPERATIONS = 20;
    private static final int REPEATS = 3;
    private static volatile Object sink;

    @FunctionalInterface
    private interface Operation {
        Object run() throws Exception;
    }

    private static double measure(Operation operation) throws Exception {
        for (int i = 0; i < WARMUP; i++) {
            sink = operation.run();
        }
        long start = System.nanoTime();
        for (int i = 0; i < OPERATIONS; i++) {
            sink = operation.run();
        }
        return (System.nanoTime() - start) / (double) OPERATIONS / 1_000_000;
    }

    public void run(HashService hash, EncryptionService encryption, SignatureService signature,
            MacService mac, SecretKey aesKey, SecretKey macKey, KeyPair pair)
            throws Exception {
        String[] names = { "SHA-256", "AES-GCM: шифрование", "AES-GCM: расшифрование",
                "HMAC-SHA256", "RSA: подпись", "RSA: проверка" };
        double[][] medians = new double[names.length][SIZES.length];

        for (int column = 0; column < SIZES.length; column++) {
            byte[] data = new byte[SIZES[column]];

            new Random(42).nextBytes(data);
            EncryptedDocument encrypted = encryption.encrypt(data, aesKey);
            byte[] signed = signature.sign(data, pair.getPrivate());
            byte[] tag = mac.compute(data, macKey);
            byte[] expectedHash = MessageDigest.getInstance("SHA-256").digest(data);
            if (!MessageDigest.isEqual(expectedHash, hash.hash(data))
                    || !Arrays.equals(data, encryption.decrypt(encrypted, aesKey))
                    || !mac.verify(data, tag, macKey)
                    || !signature.verify(data, signed, pair.getPublic())) {
                throw new IllegalStateException("Проверка данных перед замером не пройдена");
            }

            Operation[] operations = {
                    () -> hash.hash(data),
                    () -> encryption.encrypt(data, aesKey),
                    () -> encryption.decrypt(encrypted, aesKey),
                    () -> mac.compute(data, macKey),
                    () -> signature.sign(data, pair.getPrivate()),
                    () -> signature.verify(data, signed, pair.getPublic())
            };
            for (int row = 0; row < operations.length; row++) {
                double[] means = new double[REPEATS];
                for (int repeat = 0; repeat < REPEATS; repeat++) {
                    means[repeat] = measure(operations[row]);
                }
                Arrays.sort(means);
                medians[row][column] = means[REPEATS / 2];
            }
        }

        System.out.println("\nОпыт 5. Медиана средних времён, мс на операцию");
        System.out.printf("%-25s %12s %12s %12s%n", "Операция", "1 КиБ", "1 МиБ", "10 МиБ");
        for (int row = 0; row < names.length; row++) {
            System.out.printf(Locale.ROOT, "%-25s %12.6f %12.6f %12.6f%n",
                    names[row], medians[row][0], medians[row][1], medians[row][2]);
        }
        sink = null;
    }
}
