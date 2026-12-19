package com.adtech.alayeman

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager

class RecepteurAppel : BroadcastReceiver() {

    override fun onReceive(contexte: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

        val etat = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
        val vigile = Vigile(contexte)

        when (etat) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                val numero = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                vigile.appelEntrant(numero)
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> vigile.appelDecroche()
            TelephonyManager.EXTRA_STATE_IDLE -> vigile.appelTermine()
        }
    }
}
