package com.dps.droidpadmacos.system;

import java.nio.charset.StandardCharsets;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class GuardAuthentication {
    private GuardAuthentication() { }
    public static byte[] proof(byte[] secret, String role, byte[] server, byte[] client) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret, "HmacSHA256"));
        mac.update(("DroidPad guard v2 " + role).getBytes(StandardCharsets.US_ASCII));
        mac.update(server);
        return mac.doFinal(client);
    }
}
