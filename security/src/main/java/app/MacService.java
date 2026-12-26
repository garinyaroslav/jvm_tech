package app;

import java.security.GeneralSecurityException;
import javax.crypto.SecretKey;

public interface MacService {
    byte[] compute(byte[] data, SecretKey key) throws GeneralSecurityException;

    boolean verify(byte[] data, byte[] tag, SecretKey key) throws GeneralSecurityException;
}
