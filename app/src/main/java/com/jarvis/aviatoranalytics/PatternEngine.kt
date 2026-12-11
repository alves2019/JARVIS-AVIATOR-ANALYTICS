package com.jarvis.aviatoranalytics

import kotlin.math.roundToInt

data class PatternAnalysis(
    val key: String,
    val label: String,
    val matches: Int,
    val hitRate: Int,
    val target: Double,
    val ready: Boolean,
    val reason: String
)

/**
 * Describes historical multiplier-sequence patterns. It does not predict or
 * guarantee an independent future game result.
 */
object PatternEngine {
    private fun bucket(v: Double): String = when {
        v < 2.0 -> "B"       // baixa
        v < 10.0 -> "M"      // média
        else -> "A"          // alta
    }

    private fun keyFor(values: List<Double>): String {
        val last = values.takeLast(3)
        if (last.size < 3) return ""
        val buckets = last.joinToString("") { bucket(it) }
        val trend = when {
            last[0] < last[1] && last[1] < last[2] -> "SUBIDA"
            last[0] > last[1] && last[1] > last[2] -> "QUEDA"
            last[0] == last[1] && last[1] == last[2] -> "REPETICAO"
            (last[0] < last[1] && last[1] > last[2]) ||
                (last[0] > last[1] && last[1] < last[2]) -> "VIRADA"
            else -> "MISTO"
        }
        return "$buckets-$trend"
    }

    private fun label(key: String): String {
        val parts = key.split("-")
        val sequence = parts.firstOrNull().orEmpty().map {
            when (it) { 'B' -> "baixa"; 'M' -> "média"; else -> "alta" }
        }.joinToString(" → ")
        val trend = when (parts.getOrNull(1)) {
            "SUBIDA" -> "sequência crescente"
            "QUEDA" -> "sequência decrescente"
            "REPETICAO" -> "repetição"
            "VIRADA" -> "virada"
            else -> "variação mista"
        }
        return "$sequence; $trend"
    }

    fun analyze(values: List<Double>, requestedKey: String? = null): PatternAnalysis {
        val key = requestedKey ?: keyFor(values)
        if (key.isBlank() || values.size < 30) {
            return PatternAnalysis(key, label(key), 0, 0, 1.50, false,
                "histórico insuficiente: são necessárias pelo menos 30 rodadas")
        }

        val outcomes = mutableListOf<Double>()
        // Match only completed historical 3-round sequences and their following result.
        // Exclude the latest 3 rounds to avoid treating the live pattern as history.
        val lastHistoricalEnd = values.size - 4
        for (end in 2..lastHistoricalEnd) {
            val sequence = values.subList(end - 2, end + 1)
            if (keyFor(sequence) == key) outcomes.add(values[end + 1])
        }

        val matches = outcomes.size
        val hitCount = outcomes.count { it >= 1.50 }
        val hitRate = if (matches == 0) 0 else (hitCount * 100.0 / matches).roundToInt()
        val ready = matches >= 8 && hitRate >= 65
        val reason = when {
            matches < 8 -> "poucas ocorrências históricas semelhantes ($matches de 8 necessárias)"
            hitRate < 65 -> "o padrão não atingiu 65% de ocorrências históricas em 1,50x ou mais"
            else -> "padrão semelhante apareceu $matches vezes; $hitRate% dos resultados seguintes chegaram a 1,50x ou mais"
        }
        return PatternAnalysis(key, label(key), matches, hitRate, 1.50, ready, reason)
    }
}
