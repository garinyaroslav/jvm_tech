package app;

import java.security.GeneralSecurityException;
import javax.crypto.SecretKey;

public interface EncryptionService {
    EncryptedDocument encrypt(byte[] data, SecretKey key) throws GeneralSecurityException;

    byte[] decrypt(EncryptedDocument document, SecretKey key) throws GeneralSecurityException;
}
