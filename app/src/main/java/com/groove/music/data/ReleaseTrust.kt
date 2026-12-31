package com.groove.music.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import okhttp3.HttpUrl

private const val MANIFEST_KEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEIv5x/N4/kEmQvcjyePFa84FUsdhlHsNNoF6WCTPTQYTph5mjrMn9/ADUG7jBLVW2Z/3e70LIVjKUlMcEprj66g=="
internal const val LEGACY_SIGNER = "77373b710625afb5beb8b2eed409ebcbecab2b48311539874c5b5fe0d3b7ec79"
internal const val RELEASE_SIGNER = "c778578003430f547c54a099d777fb915166ea2b023c96147aa6d3bf7daab8e2"
private const val PACKAGE = "com.groove.music"

internal fun ReleaseInfo.trusted(): Boolean = runCatching {
    require(versionCode in 1..2100000000 && versionName.length <= 16 &&
        Regex("""\d+\.\d+\.\d+""").matches(versionName))
    require(apk == "/api/app/latest/apk" && sizeBytes in 1L..134217728L)
    require(sha256.matches(Regex("[0-9a-f]{64}")) && releaseSignature.length in 80..128)
    val message = listOf("groove-release-v1", PACKAGE, versionCode, versionName, apk, sha256, sizeBytes)
        .joinToString("\n")
    val decode = Base64.getDecoder()
    val publicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(decode.decode(MANIFEST_KEY)))
    Signature.getInstance("SHA256withECDSA").run {
        initVerify(publicKey)
        update(message.toByteArray())
        verify(decode.decode(releaseSignature))
    }
}.getOrDefault(false)

internal fun updateDestination(url: HttpUrl, downloading: Boolean): Boolean {
    if (!url.isHttps || url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty()) return false
    if (!downloading) return url.host == "groove.raunak.wtf" && url.encodedPath == "/api/app/latest"
    return when (url.host) {
        "groove.raunak.wtf" -> url.encodedPath == "/api/app/latest/apk"
        "github.com" -> url.encodedPath.startsWith("/raunak-wtf/groove/releases/download/")
        "release-assets.githubusercontent.com", "objects.githubusercontent.com" -> true
        else -> false
    }
}

internal fun ReleaseInfo.matchesIdentity(sdk: Int, pkg: String, code: Long, name: String?, signer: String) =
    pkg == PACKAGE && code == versionCode.toLong() && name == versionName &&
        signer == (if (sdk >= 33) RELEASE_SIGNER else LEGACY_SIGNER)

@Suppress("DEPRECATION")
internal fun File.trustedInstaller(context: Context, release: ReleaseInfo): Boolean = runCatching {
    require(release.trusted() && matchesRelease(release))
    val sdk = Build.VERSION.SDK_INT
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val pkg = requireNotNull(context.packageManager.getPackageArchiveInfo(absolutePath, flags))
    val code = if (Build.VERSION.SDK_INT >= 28) pkg.longVersionCode else pkg.versionCode.toLong()
    // Pin the current signer for this OS, never a historical certificate alone.
    val certificates = if (Build.VERSION.SDK_INT >= 28) pkg.signingInfo?.apkContentsSigners else pkg.signatures
    val signer = requireNotNull(certificates?.singleOrNull())
    val fingerprint = MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
        .joinToString("") { "%02x".format(it) }
    release.matchesIdentity(sdk, pkg.packageName, code, pkg.versionName, fingerprint)
}.getOrDefault(false)
