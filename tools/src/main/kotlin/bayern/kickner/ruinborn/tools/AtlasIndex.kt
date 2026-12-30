package bayern.kickner.ruinborn.tools

import java.io.File

/**
 * Writes one list [out] for pages that were packed on their own, with only the pictures that are [wanted] from each of them. A picture is stored once,
 * but several lists can know it. Pages without a wanted picture are left out.
 */
fun mergeAtlases(out: File, parts: List<AtlasPart>) = out.writeText(
    parts.flatMap { part ->
        // A page starts after an empty line with its file name. Pictures follow, every line that belongs to one is indented.
        part.list.readText().split("\n\n").map { it.trim('\n') }.filter { it.isNotEmpty() }.mapNotNull { page ->
            val lines = page.lines()
            val first = lines.drop(1).indexOfFirst { ':' !in it } + 1
            val pictures = lines.drop(first).fold(mutableListOf<MutableList<String>>()) { all, line -> all.apply { if (line.startsWith(" ")) last() += line else add(mutableListOf(line)) } }
            pictures.filter { part.wanted(it.first()) }.takeIf { it.isNotEmpty() }?.let { (lines.take(first) + it.flatten()).joinToString("\n") }
        }
    }.joinToString("\n\n", prefix = "\n", postfix = "\n"),
)

/** A list of the packer and what is needed from it. */
class AtlasPart(val list: File, val wanted: (String) -> Boolean = { true })
