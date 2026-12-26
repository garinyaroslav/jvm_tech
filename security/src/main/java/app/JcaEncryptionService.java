package app;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public class JcaEncryptionService implements EncryptionService {
    public static final String ALGORITHM = "AES/GCM/NoPadding";
    static final String ENCRYPT = ALGORITHM + " encrypt";
    static final String DECRYPT = ALGORITHM + " decrypt";

    private final SecureRandom random = new SecureRandom();
    private final ProviderInfoService providers;

    public JcaEncryptionService(ProviderInfoService providers) {
        this.providers = providers;
    }

    @Override
    public EncryptedDocument encrypt(byte[] data, SecretKey key) throws GeneralSecurityException {
        byte[] nonce = new byte[EncryptedDocument.NONCE_BYTES];
        random.nextBytes(nonce);
        Cipher cipher = initializedCipher(Cipher.ENCRYPT_MODE, key, nonce, ENCRYPT);
        return new EncryptedDocument(nonce, cipher.doFinal(data));
    }

    @Override
    public byte[] decrypt(EncryptedDocument document, SecretKey key) throws GeneralSecurityException {
        Cipher cipher = initializedCipher(Cipher.DECRYPT_MODE, key, document.nonce(), DECRYPT);
        return cipher.doFinal(document.ciphertext());
    }

    private Cipher initializedCipher(int mode, SecretKey key, byte[] nonce, String operation)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance(ALGORITHM);
        cipher.init(mode, key, new GCMParameterSpec(8 * EncryptedDocument.TAG_BYTES, nonce));
        providers.record(operation, cipher.getProvider());
        return cipher;
    }
}
