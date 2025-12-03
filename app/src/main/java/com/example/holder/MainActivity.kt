package com.example.holder

import android.os.Bundle
import android.util.Base64
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import com.example.holder.kms.KmsSimulator
import com.example.holder.utils.CryptoUtils
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import java.io.File

class MainActivity : AppCompatActivity() {

    private val TAG = "HolderApp"
    private val kms = KmsSimulator()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Log.d(TAG, "==================== DEMO SECURE HOLDER ====================")

        // ---------------------------
        // 🚀 DÉMARRAGE DE L'APP
        // ---------------------------
        // Au démarrage, on déchiffre les credentials existants
        decryptCredentialsOnStartup()

        // ---------------------------
        // 📥 IMPORT D'UN NOUVEAU CREDENTIAL
        // ---------------------------
        // Simuler l'import d'un nouveau credential
        val newCredentials = "user:password"
        importNewCredential(newCredentials)

        Log.d(TAG, "==================== FIN ====================")
    }

    /**
     * 📥 IMPORT D'UN NOUVEAU CREDENTIAL
     * ═══════════════════════════════════════════════════════════════════════
     * Cette fonction est appelée lors de l'ajout d'un nouveau credential.
     * Elle effectue :
     * 1. Génération d'une DEK locale (Data Encryption Key)
     * 2. Chiffrement du credential avec la DEK
     * 3. Wrap de la DEK par le KMS
     * 4. Stockage au format : base64(iv):base64(encryptedData):keyId:base64(wrappedKey)
     *
     * ⚠️ PROTECTION DE LA CLÉ PRIVÉE mTLS :
     * ─────────────────────────────────────
     * Pour le PoC avec mTLS, la clé privée doit être protégée :
     *
     * Option 1 - Android Keystore (RECOMMANDÉ) :
     *   • Stocker la clé privée dans Android Keystore System
     *   • Utilise le TEE (Trusted Execution Environment) ou Secure Element
     *   • Clé non-exportable, opérations crypto dans le hardware
     *   • KeyStore.getInstance("AndroidKeyStore")
     *   • KeyStore.Entry pour générer/stocker la clé
     *
     * Option 2 - StrongBox Keymaster (Android 9+) :
     *   • Hardware-backed keystore isolé du CPU principal
     *   • setIsStrongBoxBacked(true) lors de la génération de clé
     *   • Protection maximale contre les attaques physiques
     *
     * Option 3 - EncryptedSharedPreferences (fallback) :
     *   • Si pas de hardware support
     *   • androidx.security:security-crypto
     *   • Master key protégée par Android Keystore
     *
     * ⚠️ À ÉVITER pour mTLS :
     *   • Stockage en clair dans filesDir
     *   • SharedPreferences standard
     *   • Assets ou ressources
     */
    private fun importNewCredential(credentials: String) {
        Log.d(TAG, "")
        Log.d(TAG, ">>> 📥 IMPORT D'UN NOUVEAU CREDENTIAL")
        Log.d(TAG, "-----------------------------------------------")

        // ---------------------------
        // 1️⃣ Holder demande un keyId
        // ---------------------------
        val keyInfo = kms.generateKey()
        Log.d(TAG, "1️⃣ KEK générée côté KMS (Android ne la voit pas)")
        Log.d(TAG, "   → keyId: ${keyInfo.keyId}")

        // ---------------------------
        // 2️⃣ Holder génère DEK locale
        // ---------------------------
        val keyGen = KeyGenerator.getInstance("AES")
        keyGen.init(256)
        val dek = keyGen.generateKey()
        Log.d(TAG, "2️⃣ DEK générée (locale, exportable)")
        Log.d(TAG, "   → DEK: ${Base64.encodeToString(dek.encoded, Base64.DEFAULT).trim()}")

        // ---------------------------
        // 3️⃣ Holder chiffre credentials
        // ---------------------------
        val (iv, encryptedData) = CryptoUtils.encryptAES(credentials.toByteArray(), dek)
        Log.d(TAG, "3️⃣ Credentials chiffrés avec DEK")
        Log.d(TAG, "   → IV: ${Base64.encodeToString(iv, Base64.DEFAULT).trim()}")
        Log.d(TAG, "   → Cipher: ${Base64.encodeToString(encryptedData, Base64.DEFAULT).trim()}")

        // ---------------------------
        // 4️⃣ Holder envoie DEK + keyId au KMS → wrap
        // ---------------------------
        val wrappedKey = kms.wrapKey(keyInfo.keyId, dek)
        Log.d(TAG, "4️⃣ KMS a encapsulé la DEK")
        Log.d(TAG, "   → wrappedKey: ${Base64.encodeToString(wrappedKey, Base64.DEFAULT).trim()}")

        // ---------------------------
        // 5️⃣ Holder stocke tout
        // ---------------------------
        // ⚠️ NOUVEAU FORMAT : base64(iv):base64(encryptedData):keyId:base64(wrappedKey)
        // Les IV et encryptedData sont encodés séparément en Base64
        val storedString =
            Base64.encodeToString(iv, Base64.DEFAULT).trim() + ":" +
            Base64.encodeToString(encryptedData, Base64.DEFAULT).trim() + ":" +
            keyInfo.keyId + ":" +
            Base64.encodeToString(wrappedKey, Base64.DEFAULT).trim()

        val file = File(filesDir, "holder_data.enc")
        file.writeText(storedString)
        Log.d(TAG, "5️⃣ Données stockées")
        Log.d(TAG, "   → Fichier: ${file.absolutePath}")
        Log.d(TAG, "   → Format: base64(iv):base64(encryptedData):keyId:base64(wrappedKey)")
        Log.d(TAG, "")
    }

    /**
     * 🚀 DÉCHIFFREMENT AU DÉMARRAGE DE L'APP
     * ═══════════════════════════════════════════════════════════════════════
     * Cette fonction est appelée au démarrage de l'application.
     * Elle effectue :
     * 1. Lecture du fichier stocké
     * 2. Parsing du format : base64(iv):base64(encryptedData):keyId:base64(wrappedKey)
     * 3. Unwrap de la DEK par le KMS
     * 4. Déchiffrement du credential avec la DEK
     */
    private fun decryptCredentialsOnStartup() {
        Log.d(TAG, "")
        Log.d(TAG, ">>> 🚀 DÉMARRAGE DE L'APP - DÉCHIFFREMENT")
        Log.d(TAG, "-----------------------------------------------")

        val file = File(filesDir, "holder_data.enc")

        // Vérifier si le fichier existe
        if (!file.exists()) {
            Log.d(TAG, "⚠️ Aucun credential stocké (première exécution)")
            Log.d(TAG, "")
            return
        }

        // ---------------------------
        // 1️⃣ Lecture du fichier
        // ---------------------------
        Log.d(TAG, "1️⃣ Lecture du fichier stocké")
        Log.d(TAG, "   → Fichier: ${file.absolutePath}")

        // ---------------------------
        // 2️⃣ Parsing du format
        // ---------------------------
        // Format : base64(iv):base64(encryptedData):keyId:base64(wrappedKey)
        val parts = file.readText().split(":")
        if (parts.size != 4) {
            Log.e(TAG, "❌ Format de fichier invalide")
            return
        }

        val ivStored = Base64.decode(parts[0], Base64.DEFAULT)
        val encryptedDataStored = Base64.decode(parts[1], Base64.DEFAULT)
        val keyIdStored = parts[2]
        val wrappedKeyStored = Base64.decode(parts[3], Base64.DEFAULT)

        Log.d(TAG, "2️⃣ Données parsées")
        Log.d(TAG, "   → IV (${ivStored.size} bytes): ${Base64.encodeToString(ivStored, Base64.DEFAULT).trim()}")
        Log.d(TAG, "   → Encrypted (${encryptedDataStored.size} bytes): ${Base64.encodeToString(encryptedDataStored, Base64.DEFAULT).trim()}")
        Log.d(TAG, "   → KeyId: $keyIdStored")
        Log.d(TAG, "   → WrappedKey: ${Base64.encodeToString(wrappedKeyStored, Base64.DEFAULT).trim()}")

        // ---------------------------
        // 3️⃣ KMS UNWRAP (Holder envoie keyId + wrappedKey)
        // ---------------------------
        val dekRecovered = kms.unwrapKey(keyIdStored, wrappedKeyStored)
        Log.d(TAG, "3️⃣ KMS a UNWRAP la DEK")
        Log.d(TAG, "   → DEK récupérée: ${Base64.encodeToString(dekRecovered.encoded, Base64.DEFAULT).trim()}")

        // ---------------------------
        // 4️⃣ Déchiffrement final
        // ---------------------------
        val decrypted = CryptoUtils.decryptAES(encryptedDataStored, dekRecovered, ivStored)
        Log.d(TAG, "4️⃣ Credentials déchiffrés via DEK unwrappée par KMS")
        Log.d(TAG, "   → Credentials: ${String(decrypted)}")
        Log.d(TAG, "")
    }
}
