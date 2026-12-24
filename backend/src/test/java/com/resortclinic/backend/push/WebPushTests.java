package com.resortclinic.backend.push;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;

/** Web Push without a library: what the clinic encrypts, a browser can decrypt (RFC 8291), and the VAPID JWT verifies. */
class WebPushTests {

    private static KeyPair p256() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
        gen.initialize(new ECGenParameterSpec("secp256r1"));
        return gen.generateKeyPair();
    }

    private static byte[] d(ECPrivateKey key) {
        byte[] b = key.getS().toByteArray();
        byte[] out = new byte[32];
        int len = Math.min(b.length, 32);
        System.arraycopy(b, b.length - len, out, 32 - len, len);
        return out;
    }

    @Test
    void theBrowserCanDecryptTheMessage() throws Exception {
        KeyPair browser = p256();
        byte[] uaPublic = WebPush.uncompressed((ECPublicKey) browser.getPublic());
        byte[] authSecret = new byte[16];
        new java.security.SecureRandom().nextBytes(authSecret);

        byte[] body = WebPush.encrypt("{\"title\":\"Emergency\"}".getBytes(StandardCharsets.UTF_8),
                WebPush.encode(uaPublic), WebPush.encode(authSecret));

        // what the browser does: read the header, agree on the secret, derive the same keys, decrypt
        ByteBuffer in = ByteBuffer.wrap(body);
        byte[] salt = new byte[16];
        in.get(salt);
        assertThat(in.getInt()).isEqualTo(WebPush.RECORD_SIZE);
        byte[] asPublic = new byte[in.get()];
        in.get(asPublic);
        byte[] cipherText = Arrays.copyOfRange(body, in.position(), body.length);
        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(browser.getPrivate());
        agreement.doPhase(WebPush.publicKey(asPublic), true);
        byte[][] k = WebPush.keys(agreement.generateSecret(), authSecret, uaPublic, asPublic, salt);
        Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(Cipher.DECRYPT_MODE, new SecretKeySpec(k[0], "AES"), new GCMParameterSpec(128, k[1]));
        byte[] plain = aes.doFinal(cipherText);

        assertThat(plain[plain.length - 1]).isEqualTo((byte) 2); // last-record delimiter
        assertThat(new String(plain, 0, plain.length - 1, StandardCharsets.UTF_8)).isEqualTo("{\"title\":\"Emergency\"}");
    }

    @Test
    void theVapidSignatureVerifiesWithThePublicKey() throws Exception {
        KeyPair clinic = p256();
        String publicKey = WebPush.encode(WebPush.uncompressed((ECPublicKey) clinic.getPublic()));
        String privateKey = WebPush.encode(d((ECPrivateKey) clinic.getPrivate()));

        String header = WebPush.vapidHeader("https://fcm.googleapis.com/fcm/send/abc", publicKey, privateKey,
                "mailto:clinic@example.com", 1_700_000_000L);

        assertThat(header).startsWith("vapid t=").endsWith(", k=" + publicKey);
        String[] jwt = header.substring(8, header.indexOf(',')).split("\\.");
        String claims = new String(WebPush.decode(jwt[1]), StandardCharsets.UTF_8);
        assertThat(claims).contains("\"aud\":\"https://fcm.googleapis.com\"", "\"sub\":\"mailto:clinic@example.com\"");
        Signature es256 = Signature.getInstance("SHA256withECDSAinP1363Format");
        es256.initVerify(clinic.getPublic());
        es256.update((jwt[0] + "." + jwt[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(es256.verify(WebPush.decode(jwt[2]))).isTrue();
        assertThat(new BigInteger(1, WebPush.decode(privateKey))).isEqualTo(((ECPrivateKey) clinic.getPrivate()).getS());
    }

    @Test
    void textIsEscapedInTheJson() {
        assertThat(PushService.quote("Room \"214\"\n")).isEqualTo("\"Room \\\"214\\\"\\u000a\"");
    }
}
