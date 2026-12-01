package com.dps.droidpadmacos.system

import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

class GuardAuthenticationTest {
    @Test fun proofCannotBeReplayedForAnotherSessionOrRole() {
        val key = ByteArray(32) { 1 }
        val server = ByteArray(32) { 2 }
        val client = ByteArray(32) { 3 }
        val proof = GuardAuthentication.proof(key, "client", server, client)
        assertTrue(MessageDigest.isEqual(proof, GuardAuthentication.proof(key, "client", server, client)))
        assertFalse(MessageDigest.isEqual(proof, GuardAuthentication.proof(key, "server", server, client)))
        server[0] = 4
        assertFalse(MessageDigest.isEqual(proof, GuardAuthentication.proof(key, "client", server, client)))
    }

    @Test fun wrongKeyCannotAuthenticate() {
        val nonce = ByteArray(32)
        assertFalse(MessageDigest.isEqual(
            GuardAuthentication.proof(ByteArray(32) { 1 }, "client", nonce, nonce),
            GuardAuthentication.proof(ByteArray(32) { 2 }, "client", nonce, nonce)))
    }
}
