package com.jarvis.aviatoranalytics

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Paper trading only: never clicks a betting website or handles real money. */
object AutoPilotEngine {
    private const val FILE = "jarvis_autopilot"
    private const val START_BALANCE = 100.0
    private const val STAKE = 1.0
    private const val TARGET = 2.00
    private const val DAILY_LOSS_LIMIT = 10.0
    private const val DAILY_PROFIT_LIMIT = 10.0

    @Synchronized
    fun settleRound(context: Context, multiplier: Double): String {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (!prefs.getBoolean("enabled", true)) return "AUTOPILOTO SIMULADO DESLIGADO."
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        if (prefs.getString("day", "") != today) {
            prefs.edit().putString("day", today).putFloat("daily_pnl", 0f).putBoolean("stopped", false).apply()
        }
        if (prefs.getBoolean("stopped", false)) return summary(prefs, "LIMITE DIÁRIO ATINGIDO — simulação pausada.")
        val balance = prefs.getFloat("balance", START_BALANCE.toFloat()).toDouble()
        val daily = prefs.getFloat("daily_pnl", 0f).toDouble()
        if (balance < STAKE) {
            prefs.edit().putBoolean("stopped", true).apply()
            return summary(prefs, "SALDO SIMULADO INSUFICIENTE — pausado.")
        }
        val profit = if (multiplier >= TARGET) STAKE * (TARGET - 1.0) else -STAKE
        val nextBalance = balance + profit
        val nextDaily = daily + profit
        val trades = prefs.getInt("trades", 0) + 1
        val wins = prefs.getInt("wins", 0) + if (profit > 0) 1 else 0
        val losses = prefs.getInt("losses", 0) + if (profit < 0) 1 else 0
        val stop = nextDaily <= -DAILY_LOSS_LIMIT || nextDaily >= DAILY_PROFIT_LIMIT
        prefs.edit().putFloat("balance", nextBalance.toFloat()).putFloat("daily_pnl", nextDaily.toFloat())
            .putInt("trades", trades).putInt("wins", wins).putInt("losses", losses)
            .putBoolean("stopped", stop).apply()
        val outcome = if (profit > 0) "VITÓRIA SIMULADA" else "PERDA SIMULADA"
        val stopText = if (stop) " LIMITE DIÁRIO ATINGIDO; novas simulações pausadas." else ""
        return "$outcome • resultado ${String.format(Locale.US, "%.2f", multiplier)}x; P/L ${money(profit)}. " +
            "Saldo fictício ${money(nextBalance)}; hoje ${money(nextDaily)}; operações $trades (V $wins / D $losses).$stopText"
    }

    private fun summary(prefs: android.content.SharedPreferences, prefix: String): String {
        val balance = prefs.getFloat("balance", START_BALANCE.toFloat()).toDouble()
        val daily = prefs.getFloat("daily_pnl", 0f).toDouble()
        return "$prefix Saldo fictício ${money(balance)}; resultado diário ${money(daily)}."
    }

    private fun money(value: Double) = "R$ " + String.format(Locale("pt", "BR"), "%.2f", value)
}
