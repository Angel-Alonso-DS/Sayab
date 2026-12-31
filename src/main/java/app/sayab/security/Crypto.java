package app.sayab.security;

import java.nio.CharBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KDF;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.HKDFParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** The primitives, all from the JDK. */
final class Crypto {

    static final int KEY_LENGTH = 32;

    private static final SecureRandom RANDOM = new SecureRandom();

    private Crypto() {
    }

    static byte[] random(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    static int randomIndex(int bound) {
        return RANDOM.nextInt(bound);
    }

    /** HKDF-SHA256 (RFC 5869). An empty salt is the default one of the RFC. */
    static byte[] hkdf(byte[] input, byte[] salt, byte[] info, int length) {
        try {
            HKDFParameterSpec.Builder spec = HKDFParameterSpec.ofExtract().addIKM(input);
            if (salt.length > 0) {
                spec.addSalt(salt);
            }
            return KDF.getInstance("HKDF-SHA256").deriveData(spec.thenExpand(info, length));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The key that wraps the data key. The password is taken in Unicode form NFC. */
    static byte[] pbkdf2(char[] secret, byte[] salt, int iterations) {
        char[] normalized = nfc(secret);
        PBEKeySpec spec = new PBEKeySpec(normalized, salt, iterations, KEY_LENGTH * 8);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
                    .getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        } finally {
            spec.clearPassword();
            Arrays.fill(normalized, '\0');
        }
    }

    /** A copy in form NFC. Only text that was not already so passes through a String. */
    static char[] nfc(char[] text) {
        CharBuffer buffer = CharBuffer.wrap(text);
        return Normalizer.isNormalized(buffer, Normalizer.Form.NFC) ? text.clone()
                : Normalizer.normalize(buffer, Normalizer.Form.NFC).toCharArray();
    }

    static byte[] seal(byte[] key, byte[] nonce, byte[] aad, byte[] plaintext) {
        try {
            return gcm(Cipher.ENCRYPT_MODE, key, nonce, aad).doFinal(plaintext);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The plaintext, or null if the key is wrong or something was altered. */
    static byte[] unseal(byte[] key, byte[] nonce, byte[] aad, byte[] sealed) {
        try {
            return gcm(Cipher.DECRYPT_MODE, key, nonce, aad).doFinal(sealed);
        } catch (GeneralSecurityException e) {
            return null;
        }
    }

    private static Cipher gcm(int mode, byte[] key, byte[] nonce, byte[] aad)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(aad);
        return cipher;
    }

    static byte[] hmac(byte[] key, byte[] content) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(content);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
