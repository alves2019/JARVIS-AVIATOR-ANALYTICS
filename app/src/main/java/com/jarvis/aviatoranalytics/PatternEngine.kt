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
 * Compares completed historical sequences with the current sequence.
 * Historical frequency is descriptive only; Aviator rounds are independent
 * and this analysis cannot guarantee or reliably predict a future result.
 */
object PatternEngine {
    private fun bucket(v: Double): String = when {
        v < 2.0 -> "B"
        v < 10.0 -> "M"
        else -> "A"
    }

    private fun trend(values: List<Double>): String = when {
        values[0] < values[1] && values[1] < values[2] -> "SUBIDA"
        values[0] > values[1] && values[1] > values[2] -> "QUEDA"
        values[0] == values[1] && values[1] == values[2] -> "REPETICAO"
        (values[0] < values[1] && values[1] > values[2]) ||
            (values[0] > values[1] && values[1] < values[2]) -> "VIRADA"
        else -> "MISTO"
    }

    private fun exactKey(values: List<Double>): String {
        val last = values.takeLast(3)
        if (last.size < 3) return ""
        return "P3:" + last.joinToString("") { bucket(it) } + ":" + trend(last)
    }

    private fun pairKey(values: List<Double>): String {
        val last = values.takeLast(2)
        if (last.size < 2) return ""
        return "P2:" + last.joinToString("") { bucket(it) }
    }

    private fun singleKey(values: List<Double>): String {
        val last = values.lastOrNull() ?: return ""
        return "P1:" + bucket(last)
    }

    private fun label(key: String): String {
        val parts = key.split(":")
        val sequence = parts.getOrNull(1).orEmpty().map {
            when (it) { 'B' -> "baixa"; 'M' -> "média"; else -> "alta" }
        }.joinToString(" → ")
        val kind = when (parts.firstOrNull()) {
            "P3" -> "padrão triplo"
            "P2" -> "padrão duplo"
            "P1" -> "faixa da última rodada"
            else -> "padrão"
        }
        val trendText = when (parts.getOrNull(2)) {
            "SUBIDA" -> "; sequência crescente"
            "QUEDA" -> "; sequência decrescente"
            "REPETICAO" -> "; repetição"
            "VIRADA" -> "; virada"
            "MISTO" -> "; variação mista"
            else -> ""
        }
        return "$kind: $sequence$trendText"
    }

    private data class Stats(val matches: Int, val hitRate: Int)

    private fun historicalStats(values: List<Double>, key: String): Stats {
        val parts = key.split(":")
        val type = parts.firstOrNull()
        val pattern = parts.getOrNull(1).orEmpty()
        val trendName = parts.getOrNull(2)
        val window = when (type) { "P3" -> 3; "P2" -> 2; "P1" -> 1; else -> 0 }
        if (window == 0 || pattern.length != window) return Stats(0, 0)

        val outcomes = mutableListOf<Double>()
        // Exclude the latest three rounds from the comparison sample.
        val lastHistoricalEnd = values.size - 4
        for (end in (window - 1)..lastHistoricalEnd) {
            val sample = values.subList(end - window + 1, end + 1)
            val sameBuckets = sample.joinToString("") { bucket(it) } == pattern
            val sameTrend = type != "P3" || trend(sample) == trendName
            if (sameBuckets && sameTrend) outcomes.add(values[end + 1])
        }
        val hits = outcomes.count { it >= 1.50 }
        val rate = if (outcomes.isEmpty()) 0 else (hits * 100.0 / outcomes.size).roundToInt()
        return Stats(outcomes.size, rate)
    }

    fun analyze(values: List<Double>, requestedKey: String? = null): PatternAnalysis {
        if (values.size < 30) {
            val key = requestedKey ?: exactKey(values)
            return PatternAnalysis(key, label(key), 0, 0, 1.50, false,
                "histórico insuficiente: são necessárias pelo menos 30 rodadas")
        }

        val candidates = if (requestedKey != null) {
            listOf(requestedKey)
        } else {
            listOf(exactKey(values), pairKey(values), singleKey(values)).filter { it.isNotBlank() }
        }

        var bestKey = candidates.lastOrNull().orEmpty()
        var best = Stats(0, 0)
        for (key in candidates) {
            val stats = historicalStats(values, key)
            if (stats.matches > best.matches ||
                (stats.matches == best.matches && stats.hitRate > best.hitRate)) {
                bestKey = key
                best = stats
            }

            val requirements = when (key.substringBefore(":")) {
                "P3" -> 5 to 60
                "P2" -> 8 to 62
                "P1" -> 12 to 65
                else -> Int.MAX_VALUE to 101
            }
            if (stats.matches >= requirements.first && stats.hitRate >= requirements.second) {
                val reason = "${stats.matches} ocorrências históricas; ${stats.hitRate}% dos resultados seguintes atingiram 1,50x+"
                return PatternAnalysis(key, label(key), stats.matches, stats.hitRate, 1.50, true, reason)
            }
        }

        val needed = when (bestKey.substringBefore(":")) {
            "P3" -> "5 ocorrências e 60%"
            "P2" -> "8 ocorrências e 62%"
            else -> "12 ocorrências e 65%"
        }
        val reason = when {
            best.matches == 0 -> "nenhuma ocorrência histórica comparável encontrada"
            else -> "melhor histórico: ${best.matches} casos e ${best.hitRate}% em 1,50x+; critério mínimo: $needed"
        }
        return PatternAnalysis(bestKey, label(bestKey), best.matches, best.hitRate, 1.50, false, reason)
    }
}
