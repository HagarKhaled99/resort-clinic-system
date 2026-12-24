package com.resortclinic.backend.push;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Web Push with the JDK only (no extra library): the message is encrypted for the browser (RFC 8291, aes128gcm) and the
 * request is signed with the clinic's VAPID key (RFC 8292). Keys are base64url, as `npx web-push generate-vapid-keys`
 * prints them: public = 65-byte uncompressed P-256 point, private = 32-byte number.
 */
final class WebPush {

    private static final Base64.Decoder B64 = Base64.getUrlDecoder();
    private static final Base64.Encoder B64_OUT = Base64.getUrlEncoder().withoutPadding();
    private static final SecureRandom RANDOM = new SecureRandom();
    static final int RECORD_SIZE = 4096;

    private WebPush() {
    }

    static byte[] decode(String base64url) {
        return B64.decode(base64url.trim().replace('+', '-').replace('/', '_').replace("=", ""));
    }

    static String encode(byte[] bytes) {
        return B64_OUT.encodeToString(bytes);
    }

    static ECParameterSpec p256() throws GeneralSecurityException {
        AlgorithmParameters params = AlgorithmParameters.getInstance("EC");
        params.init(new ECGenParameterSpec("secp256r1"));
        return params.getParameterSpec(ECParameterSpec.class);
    }

    static ECPublicKey publicKey(byte[] uncompressed) throws GeneralSecurityException {
        if (uncompressed.length != 65 || uncompressed[0] != 4) throw new GeneralSecurityException("Not a P-256 public key");
        ECPoint point = new ECPoint(new BigInteger(1, Arrays.copyOfRange(uncompressed, 1, 33)),
                new BigInteger(1, Arrays.copyOfRange(uncompressed, 33, 65)));
        return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(point, p256()));
    }

    static java.security.PrivateKey privateKey(byte[] d) throws GeneralSecurityException {
        return KeyFactory.getInstance("EC").generatePrivate(new ECPrivateKeySpec(new BigInteger(1, d), p256()));
    }

    static byte[] uncompressed(ECPublicKey key) {
        byte[] out = new byte[65];
        out[0] = 4;
        copy32(key.getW().getAffineX(), out, 1);
        copy32(key.getW().getAffineY(), out, 33);
        return out;
    }

    private static void copy32(BigInteger n, byte[] out, int at) {
        byte[] b = n.toByteArray();
        int len = Math.min(b.length, 32);
        System.arraycopy(b, b.length - len, out, at + 32 - len, len);
    }

    static byte[] hmac(byte[] key, byte[]... parts) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        for (byte[] p : parts) mac.update(p);
        return mac.doFinal();
    }

    static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] p : parts) out.writeBytes(p);
        return out.toByteArray();
    }

    /** RFC 8291 key derivation; returns {contentKey(16), nonce(12)}. */
    static byte[][] keys(byte[] ecdhSecret, byte[] authSecret, byte[] uaPublic, byte[] asPublic, byte[] salt)
            throws GeneralSecurityException {
        byte[] prkKey = hmac(authSecret, ecdhSecret);
        byte[] ikm = hmac(prkKey, "WebPush: info".getBytes(StandardCharsets.US_ASCII), new byte[] {0}, uaPublic, asPublic,
                new byte[] {1});
        byte[] prk = hmac(salt, ikm);
        byte[] cek = Arrays.copyOf(hmac(prk, "Content-Encoding: aes128gcm".getBytes(StandardCharsets.US_ASCII),
                new byte[] {0, 1}), 16);
        byte[] nonce = Arrays.copyOf(hmac(prk, "Content-Encoding: nonce".getBytes(StandardCharsets.US_ASCII),
                new byte[] {0, 1}), 12);
        return new byte[][] {cek, nonce};
    }

    /** The encrypted body for one browser (p256dh / auth = the browser's keys from the subscription). */
    static byte[] encrypt(byte[] payload, String p256dh, String auth) throws GeneralSecurityException {
        byte[] uaPublic = decode(p256dh);
        KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
        gen.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair as = gen.generateKeyPair();
        byte[] asPublic = uncompressed((ECPublicKey) as.getPublic());
        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(as.getPrivate());
        agreement.doPhase(publicKey(uaPublic), true);
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        byte[][] k = keys(agreement.generateSecret(), decode(auth), uaPublic, asPublic, salt);
        Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(k[0], "AES"), new GCMParameterSpec(128, k[1]));
        byte[] cipher = aes.doFinal(concat(payload, new byte[] {2})); // 0x02 = last (and only) record
        byte[] header = ByteBuffer.allocate(16 + 4 + 1).put(salt).putInt(RECORD_SIZE).put((byte) 65).array();
        return concat(header, asPublic, cipher);
    }

    /** "vapid t=<signed JWT>, k=<public key>" for the push service of this endpoint. */
    static String vapidHeader(String endpoint, String publicKey, String privateKey, String subject, long nowSeconds)
            throws GeneralSecurityException {
        URI uri = URI.create(endpoint);
        String audience = uri.getScheme() + "://" + uri.getHost() + (uri.getPort() > 0 ? ":" + uri.getPort() : "");
        String head = encode("{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8));
        String claims = encode(("{\"aud\":\"%s\",\"exp\":%d,\"sub\":\"%s\"}"
                .formatted(audience, nowSeconds + 12 * 3600, subject)).getBytes(StandardCharsets.UTF_8));
        Signature es256 = Signature.getInstance("SHA256withECDSAinP1363Format");
        es256.initSign(privateKey(decode(privateKey)));
        es256.update((head + "." + claims).getBytes(StandardCharsets.US_ASCII));
        return "vapid t=" + head + "." + claims + "." + encode(es256.sign()) + ", k=" + publicKey.trim();
    }
}
