package com.rossgoodwin.glass.core.fares

import java.security.MessageDigest

/*
 * The code Google Play's reviewers open Glass with. Google asks for a way past the fares that can be used again and
 * again and never runs out, and Play's own promo codes work once each. So this one is checked here, on the device:
 * typed under "Have a code?" on the fare screen, it opens everything a Forever pass opens, on that device alone, with
 * nothing bought and nothing asked of Google Play.
 *
 * Only the code's SHA-256 is in the source. The code is sixteen letters and figures picked at random, too many to try,
 * so the digest gives nothing away. The code itself is in no repository.
 *
 * To change it: make a new code, put its digest here, and give the new code to the Play Console with the build. What a
 * device keeps is the digest it was opened with, so a device opened with the old code shuts at that update.
 */
object ReviewCode {
    const val DIGEST = "c93defb4950b4fc5ad22a13facd1dc6e7b7dbb6d6929673fde664844b23a544b"

    /** As typed, without the spaces and dashes that only help the eye, in capitals. */
    fun plain(typed: String): String = typed.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }.uppercase()

    fun digest(typed: String): String =
        MessageDigest.getInstance("SHA-256").digest(plain(typed).toByteArray()).joinToString("") { "%02x".format(it) }

    /** Whether what was typed is the code. */
    fun opens(typed: String, digest: String = DIGEST): Boolean = digest(typed) == digest
}
