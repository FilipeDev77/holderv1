package com.example.holder

import android.os.Bundle
import android.util.Base64
import android.util.Log
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.holder.kms.KmsSimulator
import com.example.holder.utils.ClientCertManager
import com.example.holder.utils.CryptoUtils
import javax.crypto.KeyGenerator
import java.io.File

class MainActivity : AppCompatActivity() {

    private val TAG = "HolderApp"
    private lateinit var tvLogs: TextView
    
    // Utilisation de 'lazy' pour éviter un crash à l'initialisation de la classe si KmsSimulator pose problème
    private val kms by lazy { KmsSimulator() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        try {
            // 1. Chargement de la vue
            setContentView(R.layout.activity_main)

            // 2. Récupération des éléments UI
            tvLogs = findViewById(R.id.tv_logs)
            val btnMtls = findViewById<Button>(R.id.btn_mtls)
            val btnImport = findViewById<Button>(R.id.btn_import)
            val btnLoad = findViewById<Button>(R.id.btn_load)
            val btnClear = findViewById<Button>(R.id.btn_clear_logs)

            // 3. Configuration des listeners
            btnMtls.setOnClickListener { setupMtls() }
            btnImport.setOnClickListener { importAndEncrypt() }
            btnLoad.setOnClickListener { loadAndDecrypt() }
            btnClear.setOnClickListener { tvLogs.text = "" }

            log("Application Démarrée avec succès.")
            log("Prête pour le test mTLS et KMS.")

        } catch (e: Exception) {
            // En cas de crash au démarrage, on loggue l'erreur
            Log.e(TAG, "CRASH à l'initialisation", e)
            Toast.makeText(this, "Erreur init: ${e.message}", Toast.LENGTH_LONG).show()
            // On essaie d'afficher l'erreur dans la vue si possible, sinon tant pis
            try {
                tvLogs.text = "ERREUR FATALE:\n${e.stackTraceToString()}"
            } catch (ignored: Exception) {}
        }
    }

    private fun log(message: String) {
        Log.d(TAG, message)
        try {
            runOnUiThread {
                if (::tvLogs.isInitialized) {
                    tvLogs.append("\n$message")
                    // Scroll automatique (optionnel, simple implémentation)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Erreur de log UI", e)
        }
    }

    private fun setupMtls() {
        log("--- Initialisation mTLS ---")
        try {
            ClientCertManager.generateKeyPairIfNeeded()
            val privateKey = ClientCertManager.getPrivateKey()
            val certificate = ClientCertManager.getCertificate()

            if (privateKey != null) {
                log("✅ Clé privée trouvée dans Keystore")
                log("   Algo: ${privateKey.algorithm}")
                log("   Format: ${privateKey.format ?: "Non-exportable (Sécurisé)"}")
            } else {
                log("❌ Erreur: Clé privée non trouvée")
            }

            if (certificate != null) {
                log("✅ Certificat trouvé")
                log("   Type: ${certificate.type}")
            }
        } catch (e: Exception) {
            log("❌ Erreur mTLS: ${e.message}")
            Log.e(TAG, "Erreur mTLS", e)
        }
    }

    private fun importAndEncrypt() {
        log("--- Import & Chiffrement ---")
        try {
            // 1. Génération KEK (Simulé KMS)
            val keyInfo = kms.generateKey()
            log("KEK générée (KMS) - KeyID: ${keyInfo.keyId.take(8)}...")

            // 2. Génération DEK locale
            val keyGen = KeyGenerator.getInstance("AES")
            keyGen.init(256)
            val dek = keyGen.generateKey()
            log("DEK générée localement")

            // 3. Chiffrement Données
            val credentials = "user:password_secret_123"
            val (iv, encryptedData) = CryptoUtils.encryptAES(credentials.toByteArray(), dek)
            log("Données chiffrées (AES-GCM)")

            // 4. Wrapping DEK
            val wrappedKey = kms.wrapKey(keyInfo.keyId, dek)
            log("DEK encapsulée par KMS")

            // 5. Stockage
            val storedString =
                Base64.encodeToString(iv + encryptedData, Base64.DEFAULT) + ":" +
                        keyInfo.keyId + ":" +
                        Base64.encodeToString(wrappedKey, Base64.DEFAULT)

            val file = File(filesDir, "holder_data.enc")
            file.writeText(storedString)
            log("✅ Données sauvegardées dans: holder_data.enc")

        } catch (e: Exception) {
            log("❌ Erreur Import: ${e.message}")
            Log.e(TAG, "Erreur Import", e)
        }
    }

    private fun loadAndDecrypt() {
        log("--- Chargement & Déchiffrement ---")
        val file = File(filesDir, "holder_data.enc")
        if (!file.exists()) {
            log("⚠️ Aucun fichier trouvé. Veuillez importer d'abord.")
            return
        }

        try {
            val parts = file.readText().split(":")
            if (parts.size != 3) {
                log("❌ Format fichier invalide")
                return
            }

            val combined = Base64.decode(parts[0], Base64.DEFAULT)
            val keyIdStored = parts[1]
            val wrappedStored = Base64.decode(parts[2], Base64.DEFAULT)

            // Extraction IV et Cipher
            if (combined.size < CryptoUtils.IV_LENGTH) {
                log("❌ Données trop courtes pour contenir un IV")
                return
            }
            val ivStored = combined.copyOfRange(0, CryptoUtils.IV_LENGTH)
            val cipherStored = combined.copyOfRange(CryptoUtils.IV_LENGTH, combined.size)

            try {
                val dekRecovered = kms.unwrapKey(keyIdStored, wrappedStored)
                val decrypted = CryptoUtils.decryptAES(cipherStored, dekRecovered, ivStored)
                log("✅ Déchiffrement réussi !")
                log("   Données: ${String(decrypted)}")
            } catch (e: IllegalArgumentException) {
                log("❌ Erreur KMS: ${e.message}")
                log("   (Redémarrez l'import si l'app a été fermée)")
            }

        } catch (e: Exception) {
            log("❌ Erreur Déchiffrement: ${e.message}")
            Log.e(TAG, "Erreur Déchiffrement", e)
        }
    }
}
