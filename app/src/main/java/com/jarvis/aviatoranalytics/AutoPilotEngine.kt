package com.jarvis.aviatoranalytics

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Simulação (paper trading) apenas. Não acessa contas, não clica e não envia apostas reais.
 * Os limites diários interrompem novas rodadas simuladas.
 */
object AutoPilotEngine {
    private const val FILE = "jarvis_autopilot"
    private const val START_BALANCE = 100.0
    private const val STAKE_ONE = 3.0
    private const val TARGET_ONE = 2.00
    private const val STAKE_TWO = 7.0
    private const val TARGET_TWO = 1.30
    private const val MAX_ROUND_EXPOSURE = STAKE_ONE + STAKE_TWO
    private const val DAILY_LOSS_LIMIT = 50.0
    private const val DAILY_PROFIT_TARGET = 200.0

    @Synchronized
    fun settleRound(context: Context, multiplier: Double): String {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (!prefs.getBoolean("enabled", true)) return "SIMULAÇÃO DESLIGADA."
        if (!multiplier.isFinite() || multiplier < 1.0) return "LEITURA INVÁLIDA — rodada ignorada."

        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        if (prefs.getString("day", "") != today) {
            prefs.edit().putString("day", today).putFloat("daily_pnl", 0f)
                .putBoolean("stopped", false).apply()
        }

        val daily = prefs.getFloat("daily_pnl", 0f).toDouble()
        if (prefs.getBoolean("stopped", false)) {
            return summary(prefs, "LIMITE DIÁRIO ATINGIDO — simulação pausada.")
        }
        // Conservador: não inicia outra rodada se a perda máxima possível nela
        // puder ultrapassar o limite diário de R$50.
        if (daily - MAX_ROUND_EXPOSURE <= -DAILY_LOSS_LIMIT) {
            prefs.edit().putBoolean("stopped", true).apply()
            return summary(prefs, "TRAVA DE PERDA ATIVADA — nenhuma nova rodada simulada.")
        }
        if (daily >= DAILY_PROFIT_TARGET) {
            prefs.edit().putBoolean("stopped", true).apply()
            return summary(prefs, "META DIÁRIA DE R$200 ATINGIDA — simulação pausada.")
        }

        val totalStake = MAX_ROUND_EXPOSURE
        val balance = prefs.getFloat("balance", START_BALANCE.toFloat()).toDouble()
        if (balance < totalStake) {
            prefs.edit().putBoolean("stopped", true).apply()
            return summary(prefs, "SALDO FICTÍCIO INSUFICIENTE — simulação pausada.")
        }

        val firstWin = multiplier >= TARGET_ONE
        val secondWin = multiplier >= TARGET_TWO
        val firstPnl = if (firstWin) STAKE_ONE * (TARGET_ONE - 1.0) else -STAKE_ONE
        val secondPnl = if (secondWin) STAKE_TWO * (TARGET_TWO - 1.0) else -STAKE_TWO
        val pnl = firstPnl + secondPnl
        val nextBalance = balance + pnl
        val nextDaily = daily + pnl
        val rounds = prefs.getInt("rounds", 0) + 1
        val wins = prefs.getInt("wins", 0) + (if (firstWin) 1 else 0) + (if (secondWin) 1 else 0)
        val losses = prefs.getInt("losses", 0) + (if (firstWin) 0 else 1) + (if (secondWin) 0 else 1)
        val stop = nextDaily <= -DAILY_LOSS_LIMIT || nextDaily >= DAILY_PROFIT_TARGET || nextBalance < totalStake
        prefs.edit().putFloat("balance", nextBalance.toFloat()).putFloat("daily_pnl", nextDaily.toFloat())
            .putInt("rounds", rounds).putInt("wins", wins).putInt("losses", losses)
            .putBoolean("stopped", stop).apply()

        val firstText = if (firstWin) "R$ 3,00 atingiu 2,00x (+R$ 3,00)" else "R$ 3,00 não atingiu 2,00x (-R$ 3,00)"
        val secondText = if (secondWin) "R$ 7,00 atingiu 1,30x (+R$ 2,10)" else "R$ 7,00 não atingiu 1,30x (-R$ 7,00)"
        val stopText = when {
            nextDaily <= -DAILY_LOSS_LIMIT -> " LIMITE DE PERDA DIÁRIA ATINGIDO; simulação pausada."
            nextDaily >= DAILY_PROFIT_TARGET -> " META DE GANHO DIÁRIA ATINGIDA; simulação pausada."
            nextBalance < totalStake -> " SALDO FICTÍCIO INSUFICIENTE; simulação pausada."
            else -> ""
        }
        return "SIMULAÇÃO • ${String.format(Locale.US, "%.2f", multiplier)}x\n$firstText\n$secondText\n" +
            "P/L da rodada: ${money(pnl)}; saldo fictício: ${money(nextBalance)}; hoje: ${money(nextDaily)}. " +
            "Rodadas $rounds; acertos $wins; perdas $losses.$stopText"
    }

    private fun summary(prefs: android.content.SharedPreferences, prefix: String): String {
        val balance = prefs.getFloat("balance", START_BALANCE.toFloat()).toDouble()
        val daily = prefs.getFloat("daily_pnl", 0f).toDouble()
        return "$prefix Saldo fictício ${money(balance)}; resultado diário ${money(daily)}."
    }

    private fun money(value: Double) = "R$ " + String.format(Locale("pt", "BR"), "%.2f", value)
}
