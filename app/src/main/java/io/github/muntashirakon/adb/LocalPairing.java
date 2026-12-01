package io.github.muntashirakon.adb;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import javax.net.ssl.SSLSocket;
import org.conscrypt.Conscrypt;

/** Bounded loopback-only transport for LibADB's pairing primitives (version 3.1.1). */
public final class LocalPairing {
    private LocalPairing() { }

    public static void pair(int port, String code, PrivateKey privateKey, Certificate certificate) throws Exception {
        if (port < 1 || port > 65535 || !code.matches("[0-9]{6}")) throw new IllegalArgumentException();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 3000);
            socket.setSoTimeout(5000);
            socket.setTcpNoDelay(true);
            try (SSLSocket tls = (SSLSocket) SslUtils.getSslContext(new KeyPair(privateKey, certificate))
                    .getSocketFactory().createSocket(socket, "127.0.0.1", port, true)) {
                tls.setSoTimeout(5000);
                tls.startHandshake();
                byte[] material = Conscrypt.exportKeyingMaterial(tls, "adb-label\u0000", null, 64);
                byte[] digits = code.getBytes(StandardCharsets.US_ASCII);
                byte[] password = Arrays.copyOf(digits, digits.length + material.length);
                System.arraycopy(material, 0, password, digits.length, material.length);
                PairingAuthCtx auth = PairingAuthCtx.createAlice(password);
                Arrays.fill(password, (byte) 0);
                Arrays.fill(digits, (byte) 0);
                Arrays.fill(material, (byte) 0);
                if (auth == null) throw new IOException("Pairing initialization failed");
                try {
                    DataInputStream input = new DataInputStream(tls.getInputStream());
                    DataOutputStream output = new DataOutputStream(tls.getOutputStream());
                    send(output, 0, auth.getMsg());
                    if (!auth.initCipher(receive(input, 0))) throw new IOException("Pairing exchange failed");
                    byte[] peer = new byte[8192];
                    byte[] key = AndroidPubkey.encodeWithName((RSAPublicKey) certificate.getPublicKey(), "DroidPad");
                    System.arraycopy(key, 0, peer, 1, key.length);
                    byte[] encrypted = auth.encrypt(peer);
                    if (encrypted == null) throw new IOException("Pairing encryption failed");
                    send(output, 1, encrypted);
                    byte[] reply = auth.decrypt(receive(input, 1));
                    if (reply == null || reply.length != 8192) throw new IOException("Pairing code rejected");
                } finally { auth.destroy(); }
            }
        }
    }

    private static void send(DataOutputStream output, int type, byte[] bytes) throws IOException {
        output.writeByte(1);
        output.writeByte(type);
        output.writeInt(bytes.length);
        output.write(bytes);
        output.flush();
    }

    private static byte[] receive(DataInputStream input, int type) throws IOException {
        if (input.readUnsignedByte() != 1 || input.readUnsignedByte() != type) throw new IOException("Invalid pairing header");
        int count = input.readInt();
        if (count < 1 || count > 16384) throw new IOException("Invalid pairing payload size");
        byte[] bytes = new byte[count];
        input.readFully(bytes);
        return bytes;
    }
}
