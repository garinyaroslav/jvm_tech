package app;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.util.Arrays;
import java.util.HexFormat;
import javax.crypto.AEADBadTagException;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

public class Main {
    private static final HexFormat HEX = HexFormat.of();
    private static final int RSA_BITS = 3072;
    private static final int SECRET_BITS = 256;

    private final Path dir = Path.of("work");
    private final ProviderInfoService providers = new ProviderInfoService();
    private final HashService hash = new JcaHashService(providers);
    private final EncryptionService encryption = new JcaEncryptionService(providers);
    private final SignatureService signature = new JcaSignatureService(providers);
    private final MacService mac = new JcaMacService(providers);

    public static void main(String[] args) throws Exception {
        try {
            new Main().run();
        } catch (IOException e) {
            System.err.println("Ошибка чтения или записи: " + e.getMessage());
            System.exit(1);
        } catch (GeneralSecurityException e) {
            System.err.println("Ошибка настройки или выполнения криптографической операции: " + e.getMessage());
            System.exit(1);
        }
    }

    private void run() throws Exception {
        Path source = dir.resolve("document.txt");
        byte[] data = Files.readAllBytes(source);
        if (data.length == 0) {
            throw new IOException("work/document.txt должен быть непустым файлом UTF-8");
        }

        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();

        System.out.printf("JDK %s, s%n", Runtime.version(), System.getProperty("java.vendor"));
        providers.printProviders(dir.resolve("providers.txt"));

        SecretKey aesKey = generateSecret("AES");
        SecretKey macKey = generateSecret(JcaMacService.ALGORITHM);
        KeyPairGenerator rsa = KeyPairGenerator.getInstance("RSA");
        rsa.initialize(RSA_BITS);
        KeyPair pair = rsa.generateKeyPair();
        PublicKey trustedKey = pair.getPublic();

        System.out.println("\nПередача документа");
        send(source, data, aesKey, macKey, pair);
        Path encrypted = dir.resolve("document.enc");
        Path restored = dir.resolve("restored.txt");
        check(restore(encrypted, restored, aesKey, macKey, trustedKey), "Корректный документ отклонён");
        long mismatch = Files.mismatch(source, restored);
        System.out.println("Files.mismatch(document.txt, restored.txt) = " + mismatch);
        check(mismatch == -1, "Восстановленные байты отличаются");
        printSizes(data.length);
        printUsedProviders();

        Path copies = Files.createTempDirectory(dir, "experiments-");
        System.out.println("\nКопии для опытов: " + copies);
        byte[] changed = changeDocument(copies, text, data, macKey);
        compareEncryptions(copies, data, aesKey);
        checkDamagedFile(copies, encrypted, aesKey, macKey, trustedKey);
        checkSignatures(data, changed, trustedKey, rsa.generateKeyPair().getPublic());
        check(Arrays.equals(data, Files.readAllBytes(source)), "Исходный файл изменился");

        providers.stopRecording();
        new PerformanceExperiment().run(hash, encryption, signature, mac, aesKey, macKey, pair);
        System.out.println("\nВсе проверки пройдены.");
    }

    private void send(Path source, byte[] data, SecretKey aesKey, SecretKey macKey, KeyPair pair)
            throws IOException, GeneralSecurityException {
        byte[] digest = hash.hash(source);
        boolean equal = MessageDigest.isEqual(digest, hash.hash(data));
        print(JcaHashService.ALGORITHM, JcaHashService.ALGORITHM, "файл и память совпали: " + equal);
        check(equal, "Хэши файла и массива не совпали");

        String hex = HEX.formatHex(digest);
        check(MessageDigest.isEqual(digest, HEX.parseHex(hex)), "Ошибка преобразования хэша");
        Files.writeString(dir.resolve("document.sha256"), hex);
        print("SHA-256 в hex", JcaHashService.ALGORITHM, hex);

        byte[] signed = signature.sign(data, pair.getPrivate());
        Files.write(dir.resolve("document.sig"), signed);
        print("Подпись " + JcaSignatureService.ALGORITHM, JcaSignatureService.SIGN, signed.length + " байт");

        byte[] tag = mac.compute(data, macKey);
        Files.write(dir.resolve("document.mac"), tag);
        print("Тег " + JcaMacService.ALGORITHM, JcaMacService.ALGORITHM, tag.length + " байт");

        EncryptedDocument document = encryption.encrypt(data, aesKey);
        writeEncrypted(dir.resolve("document.enc"), document);
        print("Шифрование " + JcaEncryptionService.ALGORITHM, JcaEncryptionService.ENCRYPT,
                "nonce " + document.nonce().length + " байт, ciphertext + tag " + document.ciphertext().length
                        + " байт");
    }

    private boolean restore(Path input, Path output, SecretKey aesKey, SecretKey macKey,
            PublicKey trustedKey) throws IOException, GeneralSecurityException {
        EncryptedDocument document = readEncrypted(input);
        byte[] data;
        try {
            data = encryption.decrypt(document, aesKey);
            print("Расшифрование " + JcaEncryptionService.ALGORITHM, JcaEncryptionService.DECRYPT,
                    input.getFileName() + " | тег принят");
        } catch (AEADBadTagException e) {
            print("Расшифрование " + JcaEncryptionService.ALGORITHM, JcaEncryptionService.DECRYPT,
                    input.getFileName() + " | отказ (AEADBadTagException)");
            return false;
        }

        boolean hashOk = MessageDigest.isEqual(hash.hash(data), readDigest());
        boolean signatureOk = signature.verify(data, Files.readAllBytes(dir.resolve("document.sig")),
                trustedKey);
        boolean macOk = mac.verify(data, Files.readAllBytes(dir.resolve("document.mac")), macKey);

        print("Проверка SHA-256", JcaHashService.ALGORITHM, Boolean.toString(hashOk));
        print("Проверка подписи", JcaSignatureService.VERIFY, Boolean.toString(signatureOk));
        print("Проверка HMAC", JcaMacService.ALGORITHM, Boolean.toString(macOk));
        if (!hashOk || !signatureOk || !macOk) {
            System.out.println("Документ отклонён: проверка целостности или происхождения не пройдена.");
            return false;
        }
        Files.write(output, data);
        return true;
    }

    private byte[] changeDocument(Path copies, String text, byte[] original, SecretKey macKey)
            throws IOException, GeneralSecurityException {
        System.out.println("\nОпыт 1. Замена одной буквы");
        int firstLetter = 0;
        while (firstLetter < text.length() && !Character.isLetter(text.codePointAt(firstLetter))) {
            firstLetter += Character.charCount(text.codePointAt(firstLetter));
        }
        if (firstLetter == text.length()) {
            throw new IOException("Для опыта с изменением символа в документе нужна хотя бы одна буква");
        }
        int letter = text.codePointAt(firstLetter);
        String replacement = switch (Character.UnicodeScript.of(letter)) {
            case CYRILLIC -> letter == 'Б' ? "В" : "Б";
            default -> letter == 'A' ? "B" : "A";
        };
        String altered = text.substring(0, firstLetter) + replacement
                + text.substring(firstLetter + Character.charCount(letter));
        Path changedFile = copies.resolve("changed.txt");
        Files.writeString(changedFile, altered, StandardCharsets.UTF_8);
        byte[] changed = Files.readAllBytes(changedFile);
        byte[] originalHash = hash.hash(dir.resolve("document.txt"));
        byte[] changedHash = hash.hash(changedFile);
        byte[] tag = Files.readAllBytes(dir.resolve("document.mac"));
        boolean originalMac = mac.verify(original, tag, macKey);
        boolean changedMac = mac.verify(changed, tag, macKey);

        System.out.printf("Замена буквы: %s → %s%n", Character.toString(letter), replacement);
        print("Исходный SHA-256", JcaHashService.ALGORITHM,
                HEX.formatHex(originalHash).substring(0, 12) + " | " + originalHash.length + " байт");
        print("Изменённый SHA-256", JcaHashService.ALGORITHM,
                HEX.formatHex(changedHash).substring(0, 12) + " | " + changedHash.length + " байт");
        print("HMAC исходного", JcaMacService.ALGORITHM, Boolean.toString(originalMac));
        print("HMAC изменённого", JcaMacService.ALGORITHM, Boolean.toString(changedMac));
        check(!MessageDigest.isEqual(originalHash, changedHash) && originalMac && !changedMac,
                "Опыт с изменённым файлом дал неожиданный результат");
        return changed;
    }

    private void compareEncryptions(Path copies, byte[] data, SecretKey aesKey)
            throws IOException, GeneralSecurityException {
        System.out.println("\nОпыт 2. Повторное шифрование");
        Path firstFile = copies.resolve("repeat-a.enc");
        Path secondFile = copies.resolve("repeat-b.enc");
        writeEncrypted(firstFile, encryption.encrypt(data, aesKey));
        writeEncrypted(secondFile, encryption.encrypt(data, aesKey));
        print("Шифрование A и B", JcaEncryptionService.ENCRYPT, "записаны две копии");

        EncryptedDocument first = readEncrypted(firstFile);
        EncryptedDocument second = readEncrypted(secondFile);
        boolean equalNonce = Arrays.equals(first.nonce(), second.nonce());
        boolean equalCiphertexts = Arrays.equals(first.ciphertext(), second.ciphertext());
        boolean firstOk = Arrays.equals(data, encryption.decrypt(first, aesKey));
        boolean secondOk = Arrays.equals(data, encryption.decrypt(second, aesKey));
        System.out.println("Nonce совпали: " + equalNonce);
        System.out.println("Шифротексты с тегами совпали: " + equalCiphertexts);
        print("Расшифрование A", JcaEncryptionService.DECRYPT, "совпало с исходным: " + firstOk);
        print("Расшифрование B", JcaEncryptionService.DECRYPT, "совпало с исходным: " + secondOk);
        check(!equalNonce && !equalCiphertexts && firstOk && secondOk,
                "Повторное шифрование дало неожиданный результат");
    }

    private void checkDamagedFile(Path copies, Path encrypted, SecretKey aesKey, SecretKey macKey,
            PublicKey trustedKey) throws IOException, GeneralSecurityException {
        System.out.println("\nОпыт 3. Повреждение файла");
        byte[] copy = Files.readAllBytes(encrypted);

        copy[EncryptedDocument.NONCE_BYTES] ^= 1;
        Path damaged = copies.resolve("damaged.enc");
        Files.write(damaged, copy);
        Path output = copies.resolve("damaged-restored.txt");
        boolean accepted = restore(damaged, output, aesKey, macKey, trustedKey);
        boolean exists = Files.exists(output);
        System.out.println("damaged-restored.txt существует: " + exists);
        check(!accepted && !exists, "Повреждённый файл не должен быть принят");
    }

    private void checkSignatures(byte[] data, byte[] changed, PublicKey trustedKey, PublicKey otherKey)
            throws IOException, GeneralSecurityException {
        System.out.println("\nОпыт 4. Проверка подписи");
        byte[] signed = Files.readAllBytes(dir.resolve("document.sig"));
        boolean originalOk = signature.verify(data, signed, trustedKey);
        boolean changedOk = signature.verify(changed, signed, trustedKey);
        boolean otherOk = signature.verify(data, signed, otherKey);
        print("Исходный документ, первая пара", JcaSignatureService.VERIFY, Boolean.toString(originalOk));
        print("Изменённый документ, первая пара", JcaSignatureService.VERIFY, Boolean.toString(changedOk));
        print("Исходный документ, вторая пара", JcaSignatureService.VERIFY, Boolean.toString(otherOk));
        check(originalOk && !changedOk && !otherOk, "Проверка подписи дала неожиданный результат");
    }

    private void printSizes(int sourceSize) throws IOException {
        System.out.println("\nРазмеры файлов");
        String[] files = { "document.txt", "document.sha256", "document.enc", "document.sig",
                "document.mac", "restored.txt" };
        long[] sizes = { sourceSize, 64, sourceSize + 28L, RSA_BITS / 8, 32, sourceSize };
        for (int i = 0; i < files.length; i++) {
            long length = Files.size(dir.resolve(files[i]));
            System.out.printf("%s; %d байт%n", files[i], length);
            check(length == sizes[i], "Неожиданный размер " + files[i]);
        }
    }

    private void printUsedProviders() {
        System.out.println("\nИспользованные реализации");
        print("MessageDigest", JcaHashService.ALGORITHM, JcaHashService.ALGORITHM);
        print("Cipher", JcaEncryptionService.ENCRYPT, JcaEncryptionService.ALGORITHM);
        print("Signature", JcaSignatureService.SIGN, JcaSignatureService.ALGORITHM);
        print("Mac", JcaMacService.ALGORITHM, JcaMacService.ALGORITHM);
    }

    private void print(String operation, String providerKey, String result) {
        System.out.printf("%s; %s; %s%n", operation, providers.label(providerKey), result);
    }

    private byte[] readDigest() throws IOException {
        String encoded = Files.readString(dir.resolve("document.sha256"));
        if (encoded.length() != 64) {
            throw new IOException("Файл document.sha256 должен содержать 64 шестнадцатеричные цифры");
        }
        try {
            return HEX.parseHex(encoded);
        } catch (IllegalArgumentException e) {
            throw new IOException("Некорректный шестнадцатеричный хэш", e);
        }
    }

    private static EncryptedDocument readEncrypted(Path path) throws IOException {
        byte[] raw = Files.readAllBytes(path);
        int nonceBytes = EncryptedDocument.NONCE_BYTES;
        if (raw.length < nonceBytes + EncryptedDocument.TAG_BYTES) {
            throw new IOException(path.getFileName() + " слишком короткий");
        }
        return new EncryptedDocument(Arrays.copyOfRange(raw, 0, nonceBytes),
                Arrays.copyOfRange(raw, nonceBytes, raw.length));
    }

    private static void writeEncrypted(Path file, EncryptedDocument document) throws IOException {
        try (var output = Files.newOutputStream(file)) {
            output.write(document.nonce());
            output.write(document.ciphertext());
        }
    }

    private static SecretKey generateSecret(String algorithm) throws GeneralSecurityException {
        KeyGenerator generator = KeyGenerator.getInstance(algorithm);
        generator.init(SECRET_BITS);
        return generator.generateKey();
    }

    private static void check(boolean condition, String message) {
        if (!condition)
            throw new IllegalStateException(message);
    }
}
