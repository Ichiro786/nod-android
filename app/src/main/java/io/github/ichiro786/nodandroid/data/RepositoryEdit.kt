package io.github.ichiro786.nodandroid.data

/**
 * The only edits the phone can approve without tool details: pin, unpin, star or unstar named GitHub repositories.
 * The whole sentence must fit the grammar below. A word it doesn't know keeps the request on the computer, so there is
 * no list of dangerous words to keep complete.
 */
internal data class RepositoryEdit(val verb: String, val targets: Set<String>, val namesObject: Boolean)

private const val noun = """(?:repositories|repository|repos|repo)\b"""
private const val slug = """(?:(?:(?:https://)?github\.com/)?[a-z\d](?:[a-z\d-]{0,38})/)?(?:[a-z\d_.][a-z\d_.-]{0,98})?[a-z\d_]"""
// Parts of a repository, or things beside it, that an unquoted word after "repository" would more likely mean.
private const val parts = """settings?|preferences?|polic(?:y|ies)|rules?|approvals?|webhooks?|hooks?|keys?|access|roles?|admins?|owners?|""" +
    """members?|collaborators?|users?|people|teams?|visibility|protections?|domains?|servers?|databases?|production|releases?|workflows?|""" +
    """actions?|scripts?|commands?|code|secrets?|apps?|messages?|comments?|posts?|issues?|branch(?:es)?|topics?|labels?|tags?|files?|""" +
    """discussions?|forks?|lists?|bots?|models?|limits?|nod"""
// Words that point at a repository without naming it, or that belong to the sentence.
private const val vague = """(?:it|its|this|that|these|those|them|one|ones|two|three|four|five|six|\d{1,2}|a|an|the|any|all|every|everything|""" +
    """something|anything|some|each|both|other|others|another|same|more|my|your|our|their|his|her|new|old|current|selected|chosen|requested|""" +
    """following|above|below|first|last|next|latest|recent|top|best|most|least|favorite|favourite|private|public|on|to|from|in|at|of|for|with|""" +
    """using|by|as|and|or|then|now|please|here|there|again|today|later|ok|okay|approve|proceed|named|called|github|profile|page|account|""" +
    """repositories|repository|repos|repo|pin|unpin|star|unstar|$parts)"""
private const val bare = """(?<![\w/.-])(?!(?:$vague)(?![\w/-]|\.\w))(?!(?:top|most|least|best|last|newly|recently|highly|all)-)$slug(?![\w/-])"""
private const val target = """(?:`$slug`|"$slug"|'$slug'|“$slug”|‘$slug’|\*\*$slug\*\*|$bare)"""
private const val targets = """($target(?:(?:\s*,\s*(?:and\s+)?|\s+and\s+|\s*&\s*)$target){0,5})"""
private const val intro = """(?:(?:(?:can|may|should|shall|could)\s+(?:nod|i)|""" +
    """(?:nod|i)\s+(?:wants?|would\s+like|needs?|is\s+about|am\s+about|is\s+ready|am\s+ready|is\s+going|am\s+going)\s+to|""" +
    """(?:nod|i)\s+(?:will|can)|i['’]ll|i['’]d\s+like\s+to|(?:do\s+you\s+want|would\s+you\s+like|allow|(?:ok|okay|ready)\s+for)\s+(?:nod|me)\s+to|""" +
    """(?:ok|okay|ready)\s+to|please)\s+)?"""
private const val lead = """(?:(?:the|your|my|a|this|these|public|github|following|one|two|three|four|five|six|\d{1,2})\s+){0,4}"""
private const val place = """(?:\s+(?:on|to|from|in|with|using)\s+(?:the\s+top\s+of\s+)?(?:(?:your|my|the)\s+)?""" +
    """(?:github(?:\s+(?:profile(?:\s+page)?|account))?|(?:public\s+)?profile(?:\s+page)?)\b)"""
private const val closing = """(?:,?\s+(?:now|please))?\s*[.?!]?(?:\s+(?:ok|okay|approve|proceed|is\s+that\s+ok(?:ay)?|(?:shall|should)\s+i\s+proceed)\s*[?.]?)?\s*"""
private const val verb = """(pin|unpin|star|unstar)"""
private const val naming = """(?:$noun(?:$place{1,2}:|\s+named|\s+called|:)?\s+)?"""

private val named = Regex("""\s*$intro$verb\s+$lead$naming$targets(?:\s+$noun)?$place{0,2}$closing""", RegexOption.IGNORE_CASE)
private val unnamed = Regex("""\s*$intro$verb\s+$lead$noun$place{0,2}$closing""", RegexOption.IGNORE_CASE)
private val eachTarget = Regex(target, RegexOption.IGNORE_CASE)
private val anyNoun = Regex("""\b$noun""", RegexOption.IGNORE_CASE)
private val manyNoun = Regex("""\b(?:repositories|repos)\b""", RegexOption.IGNORE_CASE)
private val github = Regex("""\bgithub\b""", RegexOption.IGNORE_CASE)
private val count = Regex("""(?<![\w/.`"'“‘-])(\d{1,2}|two|three|four|five|six)(?=\s)""", RegexOption.IGNORE_CASE)
private val numbers = listOf("two", "three", "four", "five", "six")
private val quotes = charArrayOf('`', '"', '\'', '“', '”', '‘', '’', '*')

/** The edit these words describe, with no targets when they name none. Null when they say anything else as well. */
internal fun repositoryEdit(words: String): RepositoryEdit? {
    if (words.length > 600) return null
    val match = named.matchEntire(words)
    if (match == null) return unnamed.matchEntire(words)?.let { RepositoryEdit(it.groupValues[1].lowercase(), emptySet(), true) }
    val list = match.groups[2]!!
    val items = eachTarget.findAll(list.value).map { it.value }.toList()
    val around = words.removeRange(list.range)
    // In a list, "a and b" could be a second instruction. Every item must read as a repository.
    if (items.size > 1 && items.any { item -> item.first() !in quotes && '/' !in item &&
            !(manyNoun.containsMatchIn(around) && item.any { it in "-_." || it.isDigit() }) }) return null
    val names = items.map { it.trim(*quotes).lowercase().removePrefix("https://").removePrefix("github.com/") }
    val stated = count.find(around)?.value?.lowercase()?.let { it.toIntOrNull() ?: (numbers.indexOf(it) + 2) }
    // "Pin 3 repositories: one" leaves two unnamed, so nothing counts as named.
    val complete = names.toSet().size == names.size && (stated == null || stated == names.size)
    return RepositoryEdit(match.groupValues[1].lowercase(), if (complete) names.toSet() else emptySet(),
        anyNoun.containsMatchIn(around) || github.containsMatchIn(around) || names.all { '/' in it })
}
