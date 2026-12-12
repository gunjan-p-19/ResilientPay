package com.resilientpay.security;

import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Hybrid encryption (RSA-2048-OAEP + AES-256-GCM) for untrusted intermediate relays
 * combined with Ed25519 sender signatures for non-repudiation.
 */
@Service
public class CryptoEnvelopeService {

    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_BITS = 128;

    private final KeyPair serverRsaKeyPair;
    private final KeyPair demoSenderEd25519KeyPair;
    private final SecureRandom secureRandom = new SecureRandom();

    public CryptoEnvelopeService() throws GeneralSecurityException {
        KeyPairGenerator rsaGen = KeyPairGenerator.getInstance("RSA");
        rsaGen.initialize(2048, secureRandom);
        this.serverRsaKeyPair = rsaGen.generateKeyPair();

        KeyPairGenerator edGen = KeyPairGenerator.getInstance("Ed25519");
        this.demoSenderEd25519KeyPair = edGen.generateKeyPair();
    }

    public record EncryptedEnvelope(String ciphertextBase64, String signatureBase64, String ciphertextHashHex) {}

    public EncryptedEnvelope encryptAndSign(String plaintextJson) throws GeneralSecurityException {
        // 1. Fresh ephemeral AES-256 key + 96-bit IV
        KeyGenerator aesGen = KeyGenerator.getInstance("AES");
        aesGen.init(256, secureRandom);
        SecretKey aesKey = aesGen.generateKey();

        byte[] iv = new byte[GCM_IV_LENGTH];
        secureRandom.nextBytes(iv);

        // 2. AES-256-GCM authenticated encryption
        Cipher aesCipher = Cipher.getInstance("AES/GCM/NoPadding");
        aesCipher.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] aesCiphertext = aesCipher.doFinal(plaintextJson.getBytes(StandardCharsets.UTF_8));

        // 3. Wrap AES key with server RSA-OAEP public key
        Cipher rsaCipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        rsaCipher.init(Cipher.ENCRYPT_MODE, serverRsaKeyPair.getPublic());
        byte[] wrappedKey = rsaCipher.doFinal(aesKey.getEncoded());

        // 4. Pack [4B wrappedKeyLen][wrappedKey][12B IV][AES ciphertext + 16B GCM tag]
        ByteBuffer buf = ByteBuffer.allocate(4 + wrappedKey.length + iv.length + aesCiphertext.length);
        buf.putInt(wrappedKey.length);
        buf.put(wrappedKey);
        buf.put(iv);
        buf.put(aesCiphertext);
        byte[] packed = buf.array();

        // 5. Sign packed ciphertext with sender Ed25519 private key
        Signature sig = Signature.getInstance("Ed25519");
        sig.initSign(demoSenderEd25519KeyPair.getPrivate());
        sig.update(packed);
        byte[] signature = sig.sign();

        return new EncryptedEnvelope(
            Base64.getEncoder().encodeToString(packed),
            Base64.getEncoder().encodeToString(signature),
            sha256Hex(packed)
        );
    }

    public String verifyAndDecrypt(String ciphertextBase64, String signatureBase64) throws GeneralSecurityException {
        byte[] packed = Base64.getDecoder().decode(ciphertextBase64);
        byte[] signature = Base64.getDecoder().decode(signatureBase64);

        // 1. Verify Ed25519 sender signature before touching RSA private key
        Signature sig = Signature.getInstance("Ed25519");
        sig.initVerify(demoSenderEd25519KeyPair.getPublic());
        sig.update(packed);
        if (!sig.verify(signature)) {
            throw new SecurityException("Ed25519 sender signature verification failed");
        }

        // 2. Unpack envelope
        ByteBuffer buf = ByteBuffer.wrap(packed);
        int wrappedKeyLen = buf.getInt();
        byte[] wrappedKey = new byte[wrappedKeyLen];
        buf.get(wrappedKey);
        byte[] iv = new byte[GCM_IV_LENGTH];
        buf.get(iv);
        byte[] aesCiphertext = new byte[buf.remaining()];
        buf.get(aesCiphertext);

        // 3. Unwrap AES key via RSA-OAEP private key
        Cipher rsaCipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        rsaCipher.init(Cipher.DECRYPT_MODE, serverRsaKeyPair.getPrivate());
        byte[] rawAesKey = rsaCipher.doFinal(wrappedKey);

        // 4. Decrypt and verify AES-GCM auth tag (throws AEADBadTagException on 1-bit tamper)
        Cipher aesCipher = Cipher.getInstance("AES/GCM/NoPadding");
        aesCipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(rawAesKey, "AES"), new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] plaintext = aesCipher.doFinal(aesCiphertext);
        return new String(plaintext, StandardCharsets.UTF_8);
    }

    public String sha256Hex(byte[] input) throws NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return HexFormat.of().formatHex(digest.digest(input));
    }

    public String sha256Hex(String base64Ciphertext) throws NoSuchAlgorithmException {
        return sha256Hex(Base64.getDecoder().decode(base64Ciphertext));
    }
}
