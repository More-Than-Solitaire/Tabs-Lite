package com.gbros.tabslite.audio

import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import kotlin.system.exitProcess

/** How [main] is run */
private const val USAGE = "Usage: replayChordFollowing --args=\"<folder of .tlcf files> [--save results.json] [--compare results.json]\""

/** Reads and writes saved results */
private val json = Json { prettyPrint = true }

/**
 * Replays every recording in a folder and prints how well each was followed. `--save` keeps the results, and
 * `--compare` shows earlier ones beside them, to see what a change to chord following did.
 */
fun main(args: Array<String>) {
    var folder: File? = null
    var save: File? = null
    var compare: File? = null
    val left = ArrayDeque(args.toList())
    while (left.isNotEmpty()) {
        when (val arg = left.removeFirst()) {
            "--save" -> save = File(left.removeFirstOrNull() ?: fail(USAGE))
            "--compare" -> compare = File(left.removeFirstOrNull() ?: fail(USAGE))
            else -> if (folder == null && !arg.startsWith("--")) folder = File(arg) else fail(USAGE)
        }
    }
    val files = (folder ?: fail(USAGE)).listFiles { file -> file.extension == ChordFollowRecording.FILE_EXTENSION }.orEmpty().sortedBy { it.name }
    if (files.isEmpty()) fail("No .${ChordFollowRecording.FILE_EXTENSION} files in $folder")
    val before = compare?.let { json.decodeFromString<List<ChordFollowReplay.Result>>(it.readText()) }

    val results = files.parallelStream()
        .map { ChordFollowReplay.replay(it.nameWithoutExtension, ChordFollowRecording.fromFile(it.readBytes())) }
        .toList()
    print(replayReport(results, before))
    save?.writeText(json.encodeToString(results))
}

/** Prints [message] and exits as failed */
private fun fail(message: String): Nothing {
    System.err.println(message)
    exitProcess(1)
}

/** [results] as text, each number followed by `(was …)` where it differs from the same recording's in [before] */
internal fun replayReport(results: List<ChordFollowReplay.Result>, before: List<ChordFollowReplay.Result>? = null): String = buildString {
    val old = before?.associateBy { it.name }
    fun shown(now: String, was: String?) = if (was == null || was == now) now else "$now (was $was)"

    val calibrations = results.filter { it.calibration != null }
    appendLine("Calibrations (the player said where they were throughout)")
    for (result in calibrations) {
        val score = result.calibration!!
        val was = old?.get(result.name)?.calibration
        appendLine(
            "  ${label(result)}  on the right chord ${shown(share(score.accuracy), was?.let { share(it.accuracy) })}" +
                ", missed changes ${shown(share(score.missedChanges), was?.let { share(it.missedChanges) })}" +
                ", landed after ${shown(seconds(score.landingSeconds), was?.let { seconds(it.landingSeconds) })}",
        )
    }
    appendLine("Sessions (the player's place is only known when they tapped a chord. They mostly tap once it's far off, and often later, in a")
    appendLine("break, so few taps or none don't mean it was right, and the share of taps where it was wrong isn't how often it is)")
    val sessions = results.filter { it.session != null }
    for (result in sessions) {
        val score = result.session!!
        val was = old?.get(result.name)?.session
        appendLine(
            "  ${label(result)}  ${shown(wrongTaps(score), was?.let(::wrongTaps))}" +
                ", following ${shown(percent(score.followingPercent), was?.let { percent(it.followingPercent) })}" +
                ", lost ${shown(percent(score.lostPercent), was?.let { percent(it.lostPercent) })}" +
                ", key ${shown(key(score), was?.let(::key))}" +
                ", where the phone was ${shown(percent(score.samePlacePercent), was?.let { percent(it.samePlacePercent) })}",
        )
    }

    // only recordings in both, or adding recordings would look like a change
    val shared = old?.let { results.filter { result -> result.name in it } }
    val now = totals(shared ?: results)
    val was = shared?.let { totals(it.map { result -> old.getValue(result.name) }) }
    appendLine(if (shared != null && shared.size < results.size) "Totals (the ${shared.size} recordings in both)" else "Totals")
    now.forEach { (name, value) -> appendLine("  $name: ${shown(value, was?.get(name))}") }
}

/** The totals over [results], by what they're called */
private fun totals(results: List<ChordFollowReplay.Result>): Map<String, String> {
    val calibrations = results.mapNotNull { it.calibration }
    val sessions = results.mapNotNull { it.session }
    val taps = sessions.flatMap { it.moves }.filter { it.isTap }
    val scrolls = sessions.flatMap { it.moves }.filterNot { it.isTap }
    fun ratio(count: Int, total: Int) = "$count of $total"
    return linkedMapOf(
        "calibrations, on the right chord on average" to share(calibrations.map { it.accuracy }.average()),
        "calibrations, missed changes on average" to share(calibrations.map { it.missedChanges }.average()),
        "taps where it was ahead of the player" to ratio(taps.count { ChordFollowReplay.isWrong(it.ahead) && it.ahead > 0 }, taps.size),
        "taps where it was behind the player" to ratio(taps.count { ChordFollowReplay.isWrong(it.ahead) && it.ahead < 0 }, taps.size),
        "sessions without a tap, so not known to be right" to ratio(sessions.count { score -> score.moves.none { it.isTap } }, sessions.size),
        "taps where the phone was wrong" to ratio(taps.count { ChordFollowReplay.isWrong(it.phoneAhead) }, taps.size),
        "scrolls that moved it back, which may be the player starting again" to ratio(scrolls.count { it.ahead > 0 }, scrolls.size),
        "sessions, lost on average" to percent(sessions.map { it.lostPercent }.average()),
        "sessions ending in an unexpected key" to ratio(sessions.count { it.unexpectedKey }, sessions.size),
        "sessions, where the phone was on average" to percent(sessions.map { it.samePlacePercent }.average()),
    )
}

/** Which recording [result] is, short enough for a line */
private fun label(result: ChordFollowReplay.Result) = "${result.name.take(8)} ${result.tabId.padEnd(13)} capo ${result.capo}"

/** How many of the taps in [score] following was wrong at; "no taps" says nothing about how well it was followed */
private fun wrongTaps(score: ChordFollowReplay.SessionScore): String {
    val taps = score.moves.filter { it.isTap }
    if (taps.isEmpty()) return "no taps"
    return "wrong at ${taps.count { ChordFollowReplay.isWrong(it.ahead) }}/${taps.size} taps"
}

/** The key offset in [score], marked if it's an unexpected one */
private fun key(score: ChordFollowReplay.SessionScore) = "${score.keyOffset ?: "none"}${if (score.unexpectedKey) "?" else ""}"

/** [value] (0..1) as a percentage; "none" when there was nothing to average */
private fun share(value: Double) = percent(value * 100)

/** [value] (0..100) as a percentage; "none" when there was nothing to average */
private fun percent(value: Double) = if (value.isNaN()) "none" else String.format(Locale.ROOT, "%.0f%%", value)

/** [value] in seconds */
private fun seconds(value: Double) = String.format(Locale.ROOT, "%.1fs", value)
