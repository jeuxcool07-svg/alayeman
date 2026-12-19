package com.adtech.alayeman

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager

class Vigile(private val contexte: Context) {

    companion object {
        private const val FENETRE_MS = 15 * 60 * 1000L
        private const val SEUIL_SONNERIES = 5
        private const val DELAI_RACCROCHAGE_MS = 3 * 60 * 1000L
        private const val CANAL = "vigile"
    }

    private val prefs = contexte.getSharedPreferences("alayeman_vigile", Context.MODE_PRIVATE)
    private val journal = Journal(contexte)

    private fun normaliser(numero: String): String =
        numero.filter { it.isDigit() }.takeLast(8)

    fun numerosDeConfiance(): List<String> =
        (prefs.getString("numeros", "") ?: "").split("\u0001").filter { it.isNotBlank() }

    fun ajouterNumero(numero: String) {
        val n = normaliser(numero)
        if (n.isBlank()) return
        val liste = numerosDeConfiance().toMutableList()
        if (!liste.contains(n)) {
            liste.add(n)
            prefs.edit().putString("numeros", liste.joinToString("\u0001")).apply()
        }
    }

    fun retirerNumero(numero: String) {
        val n = normaliser(numero)
        val liste = numerosDeConfiance().filter { it != n }
        prefs.edit().putString("numeros", liste.joinToString("\u0001")).apply()
    }

    private fun estDeConfiance(numero: String): Boolean =
        numero.isNotBlank() && numerosDeConfiance().contains(normaliser(numero))

    private fun incrementerCompteur(numero: String): Int {
        val maintenant = System.currentTimeMillis()
        val derniere = prefs.getLong("temps_$numero", 0L)
        val precedent = if (maintenant - derniere > FENETRE_MS) 0 else prefs.getInt("compte_$numero", 0)
        val nouveau = precedent + 1
        prefs.edit()
            .putInt("compte_$numero", nouveau)
            .putLong("temps_$numero", maintenant)
            .apply()
        return nouveau
    }

    fun reinitialiserCompteur(numero: String) {
        val n = normaliser(numero)
        prefs.edit().remove("compte_$n").remove("temps_$n").apply()
    }

    fun sonnerieEnCours(): Boolean = prefs.getBoolean("sonnerie_en_cours", false)

    fun appelEntrant(numeroBrut: String?) {
        if (sonnerieEnCours()) return
        prefs.edit().putBoolean("sonnerie_en_cours", true).apply()

        val numero = normaliser(numeroBrut ?: "")
        prefs.edit().putString("dernier_numero", numero).apply()
        if (!estDeConfiance(numero)) return

        val n = incrementerCompteur(numero)
        if (n >= SEUIL_SONNERIES) {
            if (repondre()) {
                reinitialiserCompteur(numero)
                journal.noter("VIGILE", "décroché automatiquement (numéro de confiance)")
                notifier()
                programmerRaccrochage()
            }
        }
    }

    fun appelDecroche() {
        prefs.edit().putBoolean("sonnerie_en_cours", false).apply()
        val numero = prefs.getString("dernier_numero", null)
        if (numero != null) reinitialiserCompteur(numero)
    }

    fun appelTermine() {
        prefs.edit().putBoolean("sonnerie_en_cours", false).apply()
    }

    private fun autorise(): Boolean =
        contexte.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED

    private fun repondre(): Boolean {
        if (Build.VERSION.SDK_INT < 26 || !autorise()) return false
        return try {
            val gestionnaire = contexte.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            gestionnaire.acceptRingingCall()
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun programmerRaccrochage() {
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                if (Build.VERSION.SDK_INT >= 28 && autorise()) {
                    val gestionnaire = contexte.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                    gestionnaire.endCall()
                    journal.noter("VIGILE", "raccroché automatiquement")
                }
            } catch (e: Exception) {
                // la personne raccrochera elle-même si ça échoue
            }
        }, DELAI_RACCROCHAGE_MS)
    }

    private fun notifier() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = contexte.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CANAL) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CANAL, "Vigile", NotificationManager.IMPORTANCE_MIN)
                )
            }
            val notif = Notification.Builder(contexte, CANAL)
                .setContentTitle("Alayeman")
                .setContentText("J'ai décroché un appel de confiance après 5 sonneries.")
                .setSmallIcon(android.R.drawable.ic_lock_silent_mode)
                .build()
            manager.notify(9, notif)
        }
    }
}
