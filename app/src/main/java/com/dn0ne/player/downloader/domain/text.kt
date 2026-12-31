package com.dn0ne.player.downloader.domain

// Same pattern as in Seal's TextUtil (https://github.com/junkfood02/Seal, GPL-3.0)
private val urlRegex =
    "(http|https)://[\\w\\-_]+(\\.[\\w\\-_]+)+([\\w\\-.,@?^=%&:/~+#]*[\\w\\-@?^=%&/~+#])?".toRegex()

fun String.findUrls(): List<String> = urlRegex.findAll(this).map { it.value }.distinct().toList()

/** Splits a command line into arguments, respecting quotes and backslash escapes */
fun String.splitArguments(): List<String> {
    val arguments = mutableListOf<String>()
    val current = StringBuilder()
    var quote: Char? = null
    var isStarted = false
    var index = 0

    while (index < length) {
        val char = this[index]
        when {
            char == '\\' && quote != '\'' && index < lastIndex -> {
                current.append(this[++index])
                isStarted = true
            }

            quote != null -> if (char == quote) quote = null else current.append(char)

            char == '"' || char == '\'' -> {
                quote = char
                isStarted = true
            }

            char.isWhitespace() -> {
                if (isStarted) arguments += current.toString()
                current.clear()
                isStarted = false
            }

            else -> {
                current.append(char)
                isStarted = true
            }
        }
        index++
    }
    if (isStarted) arguments += current.toString()

    return arguments
}
