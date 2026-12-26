package app;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;

public class JcaHashService implements HashService {
    public static final String ALGORITHM = "SHA-256";
    private final ProviderInfoService providers;

    public JcaHashService(ProviderInfoService providers) {
        this.providers = providers;
    }

    @Override
    public byte[] hash(byte[] data) throws GeneralSecurityException {
        return newDigest().digest(data);
    }

    @Override
    public byte[] hash(Path file) throws IOException, GeneralSecurityException {
        MessageDigest digest = newDigest();
        try (var input = Files.newInputStream(file)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                digest.update(buffer, 0, count);
            }
        }
        return digest.digest();
    }

    private MessageDigest newDigest() throws GeneralSecurityException {
        MessageDigest digest = MessageDigest.getInstance(ALGORITHM);
        providers.record(ALGORITHM, digest.getProvider());
        return digest;
    }
}
