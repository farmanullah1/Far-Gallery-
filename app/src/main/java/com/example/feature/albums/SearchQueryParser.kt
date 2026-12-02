package com.example.feature.albums

import com.example.core.media.MediaOrientation
import java.time.LocalDate

/**
 * Pure offline natural-language query parser for Far Gallery search.
 * Turns queries like "receipts last month >5mb portrait #tax" or "videos larger than 25 mb edited"
 * into structured filters + remaining literal terms to match against filename, tags, and OCR text.
 */
data class ParsedSearchQuery(
    val textTerms: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val inferredScope: SearchScope? = null,
    val inferredDateRange: DateRangeFilter? = null,
    val inferredSizeFilter: SizeFilter? = null,
    val inferredOrientation: MediaOrientation? = null,
    val yearFilter: Int? = null,
    val editedOnly: Boolean = false,
    val farCapturedOnly: Boolean = false,
) {
    val hasStructuredFilters: Boolean
        get() = tags.isNotEmpty() ||
            inferredScope != null ||
            inferredDateRange != null ||
            inferredSizeFilter != null ||
            inferredOrientation != null ||
            yearFilter != null ||
            editedOnly ||
            farCapturedOnly

    val effectiveTextQuery: String
        get() = textTerms.joinToString(" ").trim()
}

object SearchQueryParser {

    private enum class TokenRole {
        Text,
        Tag,
        Scope,
        Date,
        Year,
        Size,
        Orientation,
        Edited,
        Camera,
    }

    private data class Token(val raw: String, val value: String, val quoted: Boolean)

    private data class AnnotatedToken(
        val token: Token,
        val role: TokenRole,
        val normalizedTag: String? = null,
    )

    fun parse(raw: String, currentYear: Int = LocalDate.now().year): ParsedSearchQuery {
        val (parsed, _) = parseInternal(raw, currentYear)
        return parsed
    }

    fun removeScopeTokens(raw: String, currentYear: Int = LocalDate.now().year): String =
        rebuildWithout(raw, currentYear) { it.role == TokenRole.Scope }

    fun removeDateTokens(raw: String, currentYear: Int = LocalDate.now().year): String =
        rebuildWithout(raw, currentYear) { it.role == TokenRole.Date }

    fun removeYearTokens(raw: String, currentYear: Int = LocalDate.now().year): String =
        rebuildWithout(raw, currentYear) { it.role == TokenRole.Year }

    fun removeSizeTokens(raw: String, currentYear: Int = LocalDate.now().year): String =
        rebuildWithout(raw, currentYear) { it.role == TokenRole.Size }

    fun removeOrientationTokens(raw: String, currentYear: Int = LocalDate.now().year): String =
        rebuildWithout(raw, currentYear) { it.role == TokenRole.Orientation }

    fun removeEditedTokens(raw: String, currentYear: Int = LocalDate.now().year): String =
        rebuildWithout(raw, currentYear) { it.role == TokenRole.Edited }

    fun removeCameraTokens(raw: String, currentYear: Int = LocalDate.now().year): String =
        rebuildWithout(raw, currentYear) { it.role == TokenRole.Camera }

    fun removeTag(raw: String, tag: String, currentYear: Int = LocalDate.now().year): String {
        val target = tag.removePrefix("#").lowercase()
        return rebuildWithout(raw, currentYear) { it.role == TokenRole.Tag && it.normalizedTag == target }
    }

    private fun rebuildWithout(
        raw: String,
        currentYear: Int,
        predicate: (AnnotatedToken) -> Boolean,
    ): String {
        val (_, annotated) = parseInternal(raw, currentYear)
        return annotated.filterNot(predicate).joinToString(" ") { it.token.raw }.trim()
    }

    private fun parseInternal(raw: String, currentYear: Int): Pair<ParsedSearchQuery, List<AnnotatedToken>> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ParsedSearchQuery() to emptyList()

        val tokens = tokenize(trimmed)
        val textTerms = ArrayList<String>()
        val tags = ArrayList<String>()
        val annotated = ArrayList<AnnotatedToken>(tokens.size)
        var scope: SearchScope? = null
        var dateRange: DateRangeFilter? = null
        var sizeFilter: SizeFilter? = null
        var orientation: MediaOrientation? = null
        var yearFilter: Int? = null
        var editedOnly = false
        var farCapturedOnly = false

        var i = 0
        while (i < tokens.size) {
            val token = tokens[i]
            if (token.quoted) {
                if (token.value.isNotBlank()) textTerms += token.value
                annotated += AnnotatedToken(token, TokenRole.Text)
                i++
                continue
            }

            val lower = token.value.lowercase()
            val t1 = tokens.getOrNull(i + 1)?.takeIf { !it.quoted }?.value?.lowercase()
            val t2 = tokens.getOrNull(i + 2)?.takeIf { !it.quoted }?.value?.lowercase()
            val t3 = tokens.getOrNull(i + 3)?.takeIf { !it.quoted }?.value?.lowercase()

            // 0. Three/four-word natural size phrases ("larger than 5mb", "larger than 5 mb", "over 25 mb")
            val threeWordSize = parseMultiWordSize(lower, t1, t2, t3)
            if (threeWordSize != null) {
                val (parsedSize, consumed) = threeWordSize
                if (sizeFilter == null) sizeFilter = parsedSize
                repeat(consumed) { k -> annotated += AnnotatedToken(tokens[i + k], TokenRole.Size) }
                i += consumed
                continue
            }

            // 1. Two-word natural phrases
            val twoWord = if (t1 != null) "$lower $t1" else null
            when (twoWord) {
                "last week", "past week", "this week", "7 days" -> {
                    if (dateRange == null) dateRange = DateRangeFilter.Last7Days
                    annotated += AnnotatedToken(tokens[i], TokenRole.Date)
                    annotated += AnnotatedToken(tokens[i + 1], TokenRole.Date)
                    i += 2
                    continue
                }
                "last month", "past month", "this month", "30 days" -> {
                    if (dateRange == null) dateRange = DateRangeFilter.Last30Days
                    annotated += AnnotatedToken(tokens[i], TokenRole.Date)
                    annotated += AnnotatedToken(tokens[i + 1], TokenRole.Date)
                    i += 2
                    continue
                }
                "this year" -> {
                    if (dateRange == null) dateRange = DateRangeFilter.ThisYear
                    annotated += AnnotatedToken(tokens[i], TokenRole.Date)
                    annotated += AnnotatedToken(tokens[i + 1], TokenRole.Date)
                    i += 2
                    continue
                }
                "last year" -> {
                    if (yearFilter == null) yearFilter = currentYear - 1
                    annotated += AnnotatedToken(tokens[i], TokenRole.Year)
                    annotated += AnnotatedToken(tokens[i + 1], TokenRole.Year)
                    i += 2
                    continue
                }
                "> 5mb", ">5 mb", "over 5mb", "5 mb+" -> {
                    if (sizeFilter == null) sizeFilter = SizeFilter.Over5Mb
                    annotated += AnnotatedToken(tokens[i], TokenRole.Size)
                    annotated += AnnotatedToken(tokens[i + 1], TokenRole.Size)
                    i += 2
                    continue
                }
                "> 25mb", ">25 mb", "over 25mb", "25 mb+" -> {
                    if (sizeFilter == null) sizeFilter = SizeFilter.Over25Mb
                    annotated += AnnotatedToken(tokens[i], TokenRole.Size)
                    annotated += AnnotatedToken(tokens[i + 1], TokenRole.Size)
                    i += 2
                    continue
                }
                "> 100mb", ">100 mb", "over 100mb", "100 mb+" -> {
                    if (sizeFilter == null) sizeFilter = SizeFilter.Over100Mb
                    annotated += AnnotatedToken(tokens[i], TokenRole.Size)
                    annotated += AnnotatedToken(tokens[i + 1], TokenRole.Size)
                    i += 2
                    continue
                }
            }

            // 2. #tag syntax
            if (lower.startsWith("#") && lower.length > 1) {
                val tagName = lower.removePrefix("#").trim { !it.isLetterOrDigit() && it != '_' && it != '-' }
                if (tagName.isNotEmpty()) {
                    if (tagName !in tags) tags += tagName
                    annotated += AnnotatedToken(token, TokenRole.Tag, normalizedTag = tagName)
                } else {
                    annotated += AnnotatedToken(token, TokenRole.Text)
                }
                i++
                continue
            }

            // 3. Explicit year (e.g. 2024)
            val yr = lower.toIntOrNull()
            if (yr != null && yr in 1995..currentYear) {
                if (yr == currentYear && dateRange == null) {
                    dateRange = DateRangeFilter.ThisYear
                    annotated += AnnotatedToken(token, TokenRole.Date)
                } else {
                    if (yearFilter == null) yearFilter = yr
                    annotated += AnnotatedToken(token, TokenRole.Year)
                }
                i++
                continue
            }

            // 4. Single-token scope / date / size / orientation / provenance keywords
            when (lower) {
                "video", "videos", "clip", "clips", "movie", "movies" -> {
                    if (scope == null) scope = SearchScope.Videos
                    annotated += AnnotatedToken(token, TokenRole.Scope)
                    i++
                }
                "photo", "photos", "picture", "pictures", "image", "images" -> {
                    if (scope == null) scope = SearchScope.Photos
                    annotated += AnnotatedToken(token, TokenRole.Scope)
                    i++
                }
                "screenshot", "screenshots" -> {
                    if (scope == null) scope = SearchScope.Screenshots
                    annotated += AnnotatedToken(token, TokenRole.Scope)
                    i++
                }
                "favorite", "favorites", "favourite", "favourites", "fav", "favs", "starred" -> {
                    if (scope == null) scope = SearchScope.Favorites
                    annotated += AnnotatedToken(token, TokenRole.Scope)
                    i++
                }
                "7d", "recent" -> {
                    if (dateRange == null) dateRange = DateRangeFilter.Last7Days
                    annotated += AnnotatedToken(token, TokenRole.Date)
                    i++
                }
                "30d" -> {
                    if (dateRange == null) dateRange = DateRangeFilter.Last30Days
                    annotated += AnnotatedToken(token, TokenRole.Date)
                    i++
                }
                "older", "old", "archive" -> {
                    if (dateRange == null) dateRange = DateRangeFilter.Older
                    annotated += AnnotatedToken(token, TokenRole.Date)
                    i++
                }
                "large", "big", "heavy", ">5mb", "5mb+" -> {
                    if (sizeFilter == null) sizeFilter = SizeFilter.Over5Mb
                    annotated += AnnotatedToken(token, TokenRole.Size)
                    i++
                }
                "huge", ">25mb", "25mb+" -> {
                    if (sizeFilter == null) sizeFilter = SizeFilter.Over25Mb
                    annotated += AnnotatedToken(token, TokenRole.Size)
                    i++
                }
                ">100mb", "100mb+" -> {
                    if (sizeFilter == null) sizeFilter = SizeFilter.Over100Mb
                    annotated += AnnotatedToken(token, TokenRole.Size)
                    i++
                }
                "portrait", "vertical", "tall" -> {
                    if (orientation == null) orientation = MediaOrientation.Portrait
                    annotated += AnnotatedToken(token, TokenRole.Orientation)
                    i++
                }
                "landscape", "horizontal", "wide" -> {
                    if (orientation == null) orientation = MediaOrientation.Landscape
                    annotated += AnnotatedToken(token, TokenRole.Orientation)
                    i++
                }
                "square" -> {
                    if (orientation == null) orientation = MediaOrientation.Square
                    annotated += AnnotatedToken(token, TokenRole.Orientation)
                    i++
                }
                "edited", "edits" -> {
                    editedOnly = true
                    annotated += AnnotatedToken(token, TokenRole.Edited)
                    i++
                }
                "camera", "captured" -> {
                    farCapturedOnly = true
                    annotated += AnnotatedToken(token, TokenRole.Camera)
                    i++
                }
                else -> {
                    textTerms += token.value
                    annotated += AnnotatedToken(token, TokenRole.Text)
                    i++
                }
            }
        }

        return ParsedSearchQuery(
            textTerms = textTerms,
            tags = tags,
            inferredScope = scope,
            inferredDateRange = dateRange,
            inferredSizeFilter = sizeFilter,
            inferredOrientation = orientation,
            yearFilter = yearFilter,
            editedOnly = editedOnly,
            farCapturedOnly = farCapturedOnly,
        ) to annotated
    }

    private fun parseMultiWordSize(
        t0: String,
        t1: String?,
        t2: String?,
        t3: String?,
    ): Pair<SizeFilter, Int>? {
        val startOffset = when {
            t0 in setOf("larger", "bigger", "greater", "more") && t1 == "than" -> 2
            t0 == "over" || t0 == "above" -> 1
            else -> return null
        }
        val numToken = if (startOffset == 2) t2 else t1 ?: return null
        val unitToken = if (startOffset == 2) t3 else t2
        val combined = if (numToken != null && unitToken != null && (unitToken == "mb" || unitToken == "megabytes")) {
            "${numToken}mb" to (startOffset + 2)
        } else if (numToken != null && numToken.endsWith("mb")) {
            numToken to (startOffset + 1)
        } else {
            return null
        }
        val mb = combined.first.removeSuffix("mb").toIntOrNull() ?: return null
        val filter = when {
            mb >= 100 -> SizeFilter.Over100Mb
            mb >= 25 -> SizeFilter.Over25Mb
            mb >= 5 -> SizeFilter.Over5Mb
            else -> return null
        }
        return filter to combined.second
    }

    private fun tokenize(input: String): List<Token> {
        val out = ArrayList<Token>()
        val cur = StringBuilder()
        val rawCur = StringBuilder()
        var inQuotes = false
        for (ch in input) {
            when {
                ch == '"' -> {
                    rawCur.append(ch)
                    if (inQuotes) {
                        out += Token(rawCur.toString(), cur.toString(), quoted = true)
                        cur.setLength(0)
                        rawCur.setLength(0)
                        inQuotes = false
                    } else {
                        if (cur.isNotEmpty()) {
                            // Flush any unquoted prefix cleanly
                            val prefix = cur.toString()
                            out += Token(prefix, prefix, quoted = false)
                            cur.setLength(0)
                            rawCur.setLength(0)
                            rawCur.append(ch)
                        }
                        inQuotes = true
                    }
                }
                ch.isWhitespace() && !inQuotes -> {
                    if (cur.isNotEmpty()) {
                        out += Token(rawCur.toString(), cur.toString(), quoted = false)
                        cur.setLength(0)
                        rawCur.setLength(0)
                    }
                }
                else -> {
                    cur.append(ch)
                    rawCur.append(ch)
                }
            }
        }
        if (cur.isNotEmpty() || rawCur.isNotEmpty()) {
            out += Token(rawCur.toString(), cur.toString(), quoted = inQuotes)
        }
        return out
    }
}

