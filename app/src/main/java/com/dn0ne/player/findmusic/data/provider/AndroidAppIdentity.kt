package com.dn0ne.player.findmusic.data.provider

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * What Google compares with the apps that an API key is restricted to.
 *
 * @property certificateSha1 the signing certificate's fingerprint, as upper case hex without colons
 */
data class AndroidAppIdentity(
    val packageName: String,
    val certificateSha1: String
)

/** @return null if the signing certificate can't be read */
@SuppressLint("PackageManagerGetSignatures")
@Suppress("DEPRECATION")
fun Context.androidAppIdentity(): AndroidAppIdentity? {
    val certificate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        packageManager
            .getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            .signingInfo?.apkContentsSigners?.firstOrNull()
    } else {
        packageManager
            .getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            .signatures?.firstOrNull()
    } ?: return null

    val sha1 = MessageDigest.getInstance("SHA-1").digest(certificate.toByteArray())
    return AndroidAppIdentity(
        packageName = packageName,
        certificateSha1 = sha1.joinToString("") { "%02X".format(it) }
    )
}
