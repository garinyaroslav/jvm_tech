package app;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import javax.crypto.Mac;
import javax.crypto.SecretKey;

public class JcaMacService implements MacService {
    public static final String ALGORITHM = "HmacSHA256";
    private final ProviderInfoService providers;

    public JcaMacService(ProviderInfoService providers) {
        this.providers = providers;
    }

    @Override
    public byte[] compute(byte[] data, SecretKey key) throws GeneralSecurityException {
        Mac mac = Mac.getInstance(ALGORITHM);
        mac.init(key);
        providers.record(ALGORITHM, mac.getProvider());
        return mac.doFinal(data);
    }

    @Override
    public boolean verify(byte[] data, byte[] tag, SecretKey key) throws GeneralSecurityException {
        return MessageDigest.isEqual(compute(data, key), tag);
    }
}
