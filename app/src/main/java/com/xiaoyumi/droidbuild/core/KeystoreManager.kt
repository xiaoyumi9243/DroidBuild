package com.xiaoyumi.droidbuild.core

import com.xiaoyumi.droidbuild.I18n
import com.xiaoyumi.droidbuild.R

import com.xiaoyumi.droidbuild.data.EnvConfig
import com.xiaoyumi.droidbuild.data.KeystoreInfo
import java.io.File

/**
 * Generates and uses JKS signing keys.
 *
 * Both keytool and apksigner are invoked as `java -classpath/-jar` rather than through their
 * wrapper scripts: Termux/Google build-tools scripts carry a hardcoded shebang
 * (#!/data/data/com.termux/files/usr/bin/... or #!/bin/bash), which the kernel cannot resolve
 * inside our private sandbox. Calling the jars directly avoids the whole shebang problem.
 */
class KeystoreManager(private val env: EnvManager) {

    val dir: File = File(env.root, "keystores").apply { mkdirs() }

    /** Result of a long-running keytool/apksigner invocation. */
    data class Output(val code: Int, val log: String) {
        val ok get() = code == 0
    }

    /** Which signing schemes are present and whether each one verifies. */
    data class SignatureReport(
        val signed: Boolean,
        val verified: Boolean,
        val v1: Boolean,
        val v2: Boolean,
        val v3: Boolean,
        val v31: Boolean,
        val v4: Boolean,
        val signer: String,
        val log: String,
    ) {
        /** Human-readable scheme list, e.g. ["V1","V2","V3"]. */
        val schemes: List<String>
            get() = buildList {
                if (v1) add("V1")
                if (v2) add("V2")
                if (v3) add("V3")
                if (v31) add("V3.1")
                if (v4) add("V4")
            }
    }

    /** The set of schemes requested for signing (V4 is intentionally not offered). */
    data class SignSchemes(val v1: Boolean, val v2: Boolean, val v3: Boolean) {
        val label: String
            get() = listOfNotNull(
                "V1".takeIf { v1 }, "V2".takeIf { v2 }, "V3".takeIf { v3 },
            ).joinToString("+")
    }

    // ---------------------------------------------------------------- key generation

    /**
     * Creates a JKS keystore with a single RSA key pair.
     *
     * @param name          display / file name (a ".jks" file is created under [dir])
     * @param storePassword keystore password
     * @param alias         key alias
     * @param keyPassword   password for the key itself (JKS supports a different one)
     * @param validityYears certificate validity in years
     * @param cn/ou/o/l/st/c distinguished-name components
     */
    fun create(
        cfg: EnvConfig,
        name: String,
        storePassword: String,
        alias: String,
        keyPassword: String,
        validityYears: Int,
        cn: String,
        ou: String,
        o: String,
        l: String,
        st: String,
        c: String,
    ): Result<KeystoreInfo> = runCatching {
        val target = fileFor(name)
        if (target.exists()) target.delete()
        val dname = "CN=$cn, OU=$ou, O=$o, L=$l, ST=$st, C=$c"
        val cmd = buildString {
            append(java(cfg))
            append(" -Djava.io.tmpdir=").append(quote(env.tmp.absolutePath))
            append(" sun.security.tools.keytool.Main -genkeypair")
            append(" -keystore ").append(quote(target.absolutePath))
            append(" -storetype JKS")
            append(" -storepass ").append(quote(storePassword))
            append(" -alias ").append(quote(alias))
            append(" -keypass ").append(quote(keyPassword))
            append(" -keyalg RSA -keysize 2048")
            append(" -validity ").append(validityYears * 365)
            append(" -dname ").append(quote(dname))
        }
        val out = exec(cfg, cmd)
        if (!out.ok || !target.exists()) {
            throw IllegalStateException(I18n.s(R.string.ks_create_failed, tail(out.log)))
        }
        KeystoreInfo(
            name = name,
            path = target.absolutePath,
            alias = alias,
            storePassword = storePassword,
            keyPassword = keyPassword,
            dname = dname,
            // Newly generated keys start un-imported on purpose: the user must reopen the key
            // and re-enter its credentials, so a mistyped password cannot be silently forgotten.
            imported = false,
        )
    }

    /**
     * Verifies the supplied credentials against an existing keystore file. Used by the
     * "import" dialog: a keystore only becomes usable once its password/alias/password check out.
     */
    fun verify(
        cfg: EnvConfig,
        info: KeystoreInfo,
        storePassword: String,
        alias: String,
        keyPassword: String,
    ): Result<KeystoreInfo> = runCatching {
        val file = File(info.path)
        if (!file.exists()) throw IllegalStateException(I18n.s(R.string.ks_file_missing, info.path))
        val listCmd = buildString {
            append(java(cfg))
            append(" -Djava.io.tmpdir=").append(quote(env.tmp.absolutePath))
            append(" sun.security.tools.keytool.Main -list")
            append(" -keystore ").append(quote(file.absolutePath))
            append(" -storetype JKS")
            append(" -storepass ").append(quote(storePassword))
            append(" -alias ").append(quote(alias))
        }
        val listOut = exec(cfg, listCmd)
        if (!listOut.ok) {
            throw IllegalStateException(I18n.s(R.string.ks_wrong_credentials))
        }
        // `-list` only checks the store password; a wrong key password would pass here and only
        // fail later inside apksigner. `-keypasswd` setting the same password actually unlocks
        // the private key, so the key password is validated now.
        val keyCheckCmd = buildString {
            append(java(cfg))
            append(" -Djava.io.tmpdir=").append(quote(env.tmp.absolutePath))
            append(" sun.security.tools.keytool.Main -keypasswd")
            append(" -keystore ").append(quote(file.absolutePath))
            append(" -storetype JKS")
            append(" -storepass ").append(quote(storePassword))
            append(" -alias ").append(quote(alias))
            append(" -keypass ").append(quote(keyPassword))
            append(" -new ").append(quote(keyPassword))
        }
        val keyCheckOut = exec(cfg, keyCheckCmd)
        if (!keyCheckOut.ok) {
            throw IllegalStateException(I18n.s(R.string.ks_wrong_key_password))
        }
        info.copy(
            alias = alias,
            storePassword = storePassword,
            keyPassword = keyPassword,
            imported = true,
        )
    }

    /** Lists every alias contained in a keystore file (used to pre-fill the alias field). */
    fun aliases(cfg: EnvConfig, path: String, storePassword: String): List<String> {
        val cmd = buildString {
            append(java(cfg))
            append(" -Djava.io.tmpdir=").append(quote(env.tmp.absolutePath))
            append(" sun.security.tools.keytool.Main -list")
            append(" -keystore ").append(quote(path))
            append(" -storetype JKS")
            append(" -storepass ").append(quote(storePassword))
        }
        val out = exec(cfg, cmd)
        return Regex("(?m)^([^,\\n]+),").findAll(out.log).map { it.groupValues[1].trim() }.toList()
    }

    // ---------------------------------------------------------------- signing

    /**
     * Aligns and signs [input], writing the signed APK to [output].
     * Uses zipalign (native binary) followed by apksigner's jar.
     */
    fun sign(cfg: EnvConfig, input: File, output: File, info: KeystoreInfo): Result<Unit> =
        sign(cfg, input, output, info, SignSchemes(v1 = true, v2 = true, v3 = true))

    /** Signs with an explicit V1/V2/V3 scheme selection. */
    fun sign(
        cfg: EnvConfig,
        input: File,
        output: File,
        info: KeystoreInfo,
        schemes: SignSchemes,
    ): Result<Unit> =
        runCatching {
            val bt = env.buildToolsDirFor(cfg.sdkApi)
            val aligned = File(env.tmp, "${input.nameWithoutExtension}-aligned.apk")
            aligned.delete()

            // 1. zipalign. Google's Linux build-tools ship x86 binaries that cannot execute on a
            // phone, so prefer a Termux-built zipalign from PATH; if none works, sign the
            // unaligned APK (apksigner accepts it, only alignment optimisation is lost).
            val btZipalign = File(bt, "zipalign")
            val alignCmd = buildString {
                append("(command -v zipalign >/dev/null 2>&1 && zipalign -f -p 4 ")
                append(quote(input.absolutePath)).append(' ').append(quote(aligned.absolutePath))
                append(") || (")
                append(quote(btZipalign.absolutePath))
                append(" -f -p 4 ").append(quote(input.absolutePath))
                append(' ').append(quote(aligned.absolutePath)).append(") || true")
            }
            exec(cfg, alignCmd)
            val toSign = if (aligned.exists() && aligned.length() > 0) aligned else input

            // 2. apksigner sign --ks ... --out ... (jar invoked directly: its wrapper script's
            // shebang points at a path that does not exist in our sandbox).
            val jar = File(bt, "lib/apksigner.jar")
            if (!jar.exists()) throw IllegalStateException(I18n.s(R.string.ks_apksigner_missing, jar.absolutePath))
            output.delete()
            val signCmd = buildString {
                append(java(cfg))
                append(" -Djava.io.tmpdir=").append(quote(env.tmp.absolutePath))
                append(" -jar ").append(quote(jar.absolutePath))
                append(" sign")
                append(" --ks ").append(quote(info.path))
                append(" --ks-type JKS")
                append(" --ks-key-alias ").append(quote(info.alias))
                append(" --ks-pass pass:").append(quote(info.storePassword))
                append(" --key-pass pass:").append(quote(info.keyPassword))
                append(" --v1-signing-enabled ").append(schemes.v1.toString())
                append(" --v2-signing-enabled ").append(schemes.v2.toString())
                append(" --v3-signing-enabled ").append(schemes.v3.toString())
                append(" --v4-signing-enabled false")
                append(" --out ").append(quote(output.absolutePath))
                append(' ').append(quote(toSign.absolutePath))
            }
            val signOut = exec(cfg, signCmd)
            if (!signOut.ok || !output.exists()) {
                throw IllegalStateException(I18n.s(R.string.ks_sign_failed, tail(signOut.log)))
            }
            if (toSign == aligned) aligned.delete()
        }

    // ---------------------------------------------------------------- inspection

    /**
     * Reads the signing schemes of an APK and checks them with apksigner verify.
     *
     * The APK Signing Block (v2/v3/v3.1) is located by its magic bytes rather than by running
     * apksigner, so an APK whose signatures are corrupt is still reported as "signed but
     * invalid" instead of "unsigned".
     */
    fun inspectSignature(cfg: EnvConfig, apk: File): Result<SignatureReport> = runCatching {
        val bt = env.buildToolsDirFor(cfg.sdkApi)
        val jar = File(bt, "lib/apksigner.jar")
        if (!jar.exists()) throw IllegalStateException(I18n.s(R.string.ks_apksigner_missing, jar.absolutePath))
        if (!apk.exists()) throw IllegalStateException(I18n.s(R.string.ks_apk_missing, apk.absolutePath))

        val cmd = buildString {
            append(java(cfg))
            append(" -Djava.io.tmpdir=").append(quote(env.tmp.absolutePath))
            append(" -jar ").append(quote(jar.absolutePath))
            append(" verify --verbose --print-certs")
            append(' ').append(quote(apk.absolutePath))
        }
        val out = exec(cfg, cmd)
        val log = out.log

        fun scheme(name: String): Boolean =
            Regex("Verified using " + name + " scheme[^:]*: (true|false)")
                .find(log)?.groupValues?.get(1)?.toBoolean() ?: false

        val v1 = scheme("v1")
        val v2 = scheme("v2")
        val v3 = scheme("v3")
        val v31 = scheme("v3\\.1")
        val v4 = scheme("v4")
        val signer = Regex("Signer #1 certificate DN: (.+)").find(log)
            ?.groupValues?.get(1)?.trim().orEmpty()
        val hasBlock = hasApkSigningBlock(apk)
        val hasJarSig = hasJarSignature(apk)
        val signed = hasBlock || hasJarSig || v1 || v2 || v3 || v31
        SignatureReport(
            signed = signed,
            verified = out.ok,
            v1 = v1, v2 = v2, v3 = v3, v31 = v31, v4 = v4,
            signer = signer,
            log = log,
        )
    }

    /** v1 signatures live in the META-INF signing files (SF plus RSA/DSA/EC). */
    private fun hasJarSignature(apk: File): Boolean = runCatching {
        java.util.zip.ZipFile(apk).use { zip ->
            zip.entries().asSequence().any { e ->
                val n = e.name.uppercase()
                n.startsWith("META-INF/") && (
                    n.endsWith(".SF") || n.endsWith(".RSA") ||
                        n.endsWith(".DSA") || n.endsWith(".EC")
                    )
            }
        }
    }.getOrDefault(false)

    /** The v2+ block ends with the 16-byte magic "APK Sig Block 42" just before the CD. */
    private fun hasApkSigningBlock(apk: File): Boolean = runCatching {
        java.io.RandomAccessFile(apk, "r").use { raf ->
            val len = raf.length()
            val tail = 22 + 65_535
            val start = (len - tail).coerceAtLeast(0)
            val size = (len - start).toInt()
            val buf = ByteArray(size)
            raf.seek(start); raf.readFully(buf)
            var eocd = -1
            var i = size - 22
            while (i >= 0) {
                if (buf[i].toInt() == 0x50 && buf[i + 1].toInt() == 0x4b &&
                    buf[i + 2].toInt() == 0x05 && buf[i + 3].toInt() == 0x06
                ) { eocd = i; break }
                i--
            }
            if (eocd < 0) return@use false
            val cdOffset = readLe32(buf, eocd + 16).toLong()
            if (cdOffset < 16 || cdOffset > len) return@use false
            val magicAt = start + cdOffset - 16
            if (magicAt < 0) return@use false
            raf.seek(magicAt)
            val magic = ByteArray(16)
            raf.readFully(magic)
            magic.contentEquals("APK Sig Block 42".toByteArray(Charsets.US_ASCII))
        }
    }.getOrDefault(false)

    private fun readLe32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)

    // ---------------------------------------------------------------- helpers

    fun fileFor(name: String): File {
        val safe = name.replace(Regex("[^A-Za-z0-9_\\-\\u4e00-\\u9fa5]"), "_")
        return File(dir, "$safe.jks")
    }

    /** Copies an external JKS file into the managed directory, returning the stored file. */
    fun storeCopy(name: String, source: java.io.InputStream): File {
        val target = fileFor(name)
        source.use { input -> target.outputStream().use { input.copyTo(it) } }
        return target
    }

    /** Picks a non-colliding display name based on [base] (e.g. "mykey" -> "mykey_1"). */
    fun uniqueName(base: String): String {
        var candidate = base
        var i = 1
        while (fileFor(candidate).exists()) {
            candidate = "${base}_$i"
            i++
        }
        return candidate
    }

    private fun java(cfg: EnvConfig): String =
        quote(File(env.jdkHomeFor(cfg.jdkVersion), "bin/java").absolutePath)

    private fun exec(cfg: EnvConfig, command: String): Output {
        val log = StringBuilder()
        val code = ShellExecutor(env).exec(command, cfg, env.root) { line ->
            log.append(line).append('\n')
        }
        return Output(code, log.toString())
    }

    /** POSIX single-quote escaping: safe for passwords containing spaces or punctuation. */
    private fun quote(value: String): String =
        "'" + value.replace("'", "'\\''") + "'"

    private fun tail(log: String, lines: Int = 6): String =
        log.lines().filter { it.isNotBlank() }.takeLast(lines).joinToString(" ")
}
