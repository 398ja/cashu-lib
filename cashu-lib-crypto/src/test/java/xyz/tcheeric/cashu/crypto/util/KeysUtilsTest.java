package xyz.tcheeric.cashu.crypto.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.bouncycastle.jce.ECNamedCurveTable;

import java.math.BigInteger;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * generatePrivateKey runs once per voucher output. It used to construct a new
 * BouncyCastleProvider on every call, which reloads every algorithm the provider knows; on a
 * 300-customer staging market day the gateway's thread dumps showed voucher issuance busy inside
 * that constructor, and building one voucher's outputs took ~500 ms at the median.
 */
class KeysUtilsTest {

    private static final BigInteger N = ECNamedCurveTable.getParameterSpec("secp256k1").getN();

    @Test
    @DisplayName("generated keys are distinct 32-byte scalars in [1, n-1]")
    void keysAreValidScalars() {
        Set<BigInteger> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            byte[] key = KeysUtils.generatePrivateKey();
            assertThat(key).hasSize(32);
            BigInteger d = new BigInteger(1, key);
            assertThat(d.signum()).isPositive();
            assertThat(d).isLessThan(N);
            assertThat(seen.add(d)).as("keys repeat").isTrue();
        }
    }

    @Test
    @DisplayName("generating a key is cheap: no provider is built per call")
    void generatingAKeyIsCheap() {
        for (int i = 0; i < 20; i++) {
            KeysUtils.generatePrivateKey();
        }
        long start = System.nanoTime();
        int calls = 500;
        for (int i = 0; i < calls; i++) {
            KeysUtils.generatePrivateKey();
        }
        double perCallMicros = (System.nanoTime() - start) / 1_000.0 / calls;
        // Building a BouncyCastleProvider per call measured in the milliseconds; a scalar draw from
        // a shared SecureRandom is microseconds. 500 us leaves headroom for a slow CI machine.
        assertThat(perCallMicros).isLessThan(500.0);
    }
}
