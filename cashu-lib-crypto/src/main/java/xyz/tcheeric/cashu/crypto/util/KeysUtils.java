package xyz.tcheeric.cashu.crypto.util;

import net.jcip.annotations.ThreadSafe;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECPrivateKeyParameters;
import org.bouncycastle.jce.ECNamedCurveTable;
import org.bouncycastle.jce.spec.ECNamedCurveParameterSpec;
import org.bouncycastle.math.ec.ECPoint;

import java.math.BigInteger;
import java.security.SecureRandom;

/**
 * Key generation and derivation utilities for secp256k1.
 *
 * <p>This class is thread-safe. {@link SecureRandom} is safe for concurrent use.
 */
@ThreadSafe
public class KeysUtils {

    private static final BigInteger CURVE_ORDER = ECNamedCurveTable.getParameterSpec("secp256k1").getN();
    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * Generate a random private key that can be used with Secp256k1.
     *
     * @return
     */
    public static byte[] generatePrivateKey() {
        // A uniform scalar in [1, n-1] by rejection sampling. The previous version built a new
        // BouncyCastleProvider and a strong (possibly blocking) SecureRandom on every call, which
        // dominated voucher-output construction under load.
        byte[] candidate = new byte[32];
        while (true) {
            RANDOM.nextBytes(candidate);
            BigInteger d = new BigInteger(1, candidate);
            if (d.signum() > 0 && d.compareTo(CURVE_ORDER) < 0) {
                return candidate;
            }
        }
    }

    public static byte[] derivePublicKey(byte[] secKey) {
        ECNamedCurveParameterSpec spec = ECNamedCurveTable.getParameterSpec("secp256k1");
        ECDomainParameters domain = new ECDomainParameters(spec.getCurve(), spec.getG(), spec.getN());
        ECPrivateKeyParameters privateKeyParameters = new ECPrivateKeyParameters(Utils.bigIntFromBytes(secKey), domain);
        ECPoint Q = domain.getG().multiply(privateKeyParameters.getD());
        return Q.getEncoded(true);
    }
}
