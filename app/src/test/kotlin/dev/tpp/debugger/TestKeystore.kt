package dev.tpp.debugger

import android.security.keystore.KeyGenParameterSpec
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/** Stands for the Android Keystore, which this computer does not have. It keeps its keys in memory. */
object TestKeystore {
    /** The keys by their alias; clear it to lose them, as a phone does after a reset of its credentials. */
    val keys: MutableMap<String, SecretKey> = HashMap()

    /** Puts it in the place where the app looks for the Android Keystore. */
    fun install() {
        keys.clear()
        Security.removeProvider("AndroidKeyStore")
        Security.addProvider(TestProvider())
    }
}

private class TestProvider : Provider("AndroidKeyStore", 1.0, "A keystore in memory, for tests") {
    init {
        put("KeyStore.AndroidKeyStore", TestStore::class.java.name)
        put("KeyGenerator.AES", TestGenerator::class.java.name)
    }
}

/** Makes AES keys and keeps them. */
class TestGenerator : KeyGeneratorSpi() {
    private lateinit var spec: KeyGenParameterSpec

    override fun engineInit(random: SecureRandom?) = error("give the parameters")

    override fun engineInit(
        params: AlgorithmParameterSpec,
        random: SecureRandom?,
    ) {
        spec = params as KeyGenParameterSpec
    }

    override fun engineInit(
        size: Int,
        random: SecureRandom?,
    ) = error("give the parameters")

    override fun engineGenerateKey(): SecretKey {
        check(spec.isRandomizedEncryptionRequired && spec.blockModes.single() == "GCM")
        val key = SecretKeySpec(ByteArray(spec.keySize / 8).also(SecureRandom()::nextBytes), "AES")
        TestKeystore.keys[spec.keystoreAlias] = key
        return key
    }
}

/** Gives the kept keys. */
class TestStore : KeyStoreSpi() {
    override fun engineGetKey(
        alias: String,
        password: CharArray?,
    ): Key? = TestKeystore.keys[alias]

    override fun engineLoad(
        stream: InputStream?,
        password: CharArray?,
    ) = Unit

    override fun engineAliases(): Enumeration<String> = Collections.enumeration(TestKeystore.keys.keys)

    override fun engineContainsAlias(alias: String): Boolean = alias in TestKeystore.keys

    override fun engineSize(): Int = TestKeystore.keys.size

    override fun engineIsKeyEntry(alias: String): Boolean = alias in TestKeystore.keys

    override fun engineIsCertificateEntry(alias: String): Boolean = false

    override fun engineDeleteEntry(alias: String) {
        TestKeystore.keys.remove(alias)
    }

    override fun engineGetCertificate(alias: String): Certificate? = null

    override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null

    override fun engineGetCertificateAlias(certificate: Certificate): String? = null

    override fun engineGetCreationDate(alias: String): Date? = null

    override fun engineSetKeyEntry(
        alias: String,
        key: Key,
        password: CharArray?,
        chain: Array<Certificate>?,
    ) = error("the app stores no key itself")

    override fun engineSetKeyEntry(
        alias: String,
        key: ByteArray,
        chain: Array<Certificate>?,
    ) = error("the app stores no key itself")

    override fun engineSetCertificateEntry(
        alias: String,
        certificate: Certificate,
    ) = error("the app stores no certificate")

    override fun engineStore(
        stream: OutputStream?,
        password: CharArray?,
    ) = Unit
}
