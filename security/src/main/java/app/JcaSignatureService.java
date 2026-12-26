package app;

import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;

public class JcaSignatureService implements SignatureService {
    public static final String ALGORITHM = "SHA256withRSA";
    static final String SIGN = ALGORITHM + " sign";
    static final String VERIFY = ALGORITHM + " verify";

    private final ProviderInfoService providers;

    public JcaSignatureService(ProviderInfoService providers) {
        this.providers = providers;
    }

    @Override
    public byte[] sign(byte[] data, PrivateKey key) throws GeneralSecurityException {
        Signature signer = Signature.getInstance(ALGORITHM);
        signer.initSign(key);
        providers.record(SIGN, signer.getProvider());
        signer.update(data);
        return signer.sign();
    }

    @Override
    public boolean verify(byte[] data, byte[] signature, PublicKey key) throws GeneralSecurityException {
        Signature verifier = Signature.getInstance(ALGORITHM);
        verifier.initVerify(key);
        providers.record(VERIFY, verifier.getProvider());
        if (key instanceof RSAPublicKey rsa && signature.length != (rsa.getModulus().bitLength() + 7) / 8) {
            return false;
        }
        verifier.update(data);
        return verifier.verify(signature);
    }
}
